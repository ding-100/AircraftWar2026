package edu.hitsz.aircraftwar.server;

import edu.hitsz.aircraftwar.net.BattleMessage;
import edu.hitsz.aircraftwar.net.Json;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * 在 TCP 端口等待玩家接入，每凑齐两人就创建一个 {@link BattleRoom}。
 * 接待线程持续接收新连接，每个连接交给后台任务单独读消息。
 */
final class BattleServer implements AutoCloseable {
    private final ServerSocket listener;
    private final ExecutorService clients = Executors.newCachedThreadPool();
    private final Set<Socket> connections = ConcurrentHashMap.newKeySet();
    private Peer waiting;

    /**
     * 在指定端口创建对战监听。
     *
     * @param port 监听端口，传入 {@code 0} 由系统分配可用端口
     * @throws IOException 无法创建监听时抛出，例如端口已被占用
     */
    BattleServer(int port) throws IOException {
        listener = new ServerSocket(port);
    }

    /**
     * 读取操作系统为监听对象绑定的端口。
     *
     * @return 对战服务实际使用的端口
     */
    int port() {
        return listener.getLocalPort();
    }

    /**
     * 持续等待新玩家连接，并把每条连接交给线程池处理。监听关闭后退出循环。
     *
     * @throws IOException 监听仍开启时接收连接失败
     */
    void serve() throws IOException {
        while (!listener.isClosed()) {
            try {
                Socket socket = listener.accept();
                connections.add(socket);
                try {
                    clients.execute(() -> handle(socket));
                } catch (RejectedExecutionException exception) {
                    connections.remove(socket);
                    closeSocket(socket);
                }
            } catch (SocketException exception) {
                if (!listener.isClosed()) {
                    throw exception;
                }
            }
        }
    }

    /**
     * 在后台安排一名玩家排队或配对，随后逐行接收消息并交给房间，读完后清理连接。
     *
     * @param socket 监听已经接受的客户端连接
     */
    private void handle(Socket socket) {
        try (socket;
             BufferedReader input = new BufferedReader(new InputStreamReader(
                     socket.getInputStream(), StandardCharsets.UTF_8))) {
            socket.setTcpNoDelay(true);
            Peer peer = new Peer(socket);
            join(peer);
            try {
                String line;
                while ((line = input.readLine()) != null) {
                    BattleRoom room = peer.room;
                    if (room == null) {
                        throw new IOException("Score received before pairing");
                    }
                    room.receive(peer, Json.decode(line, BattleMessage.class));
                }
            } finally {
                leave(peer);
            }
        } catch (IOException | IllegalArgumentException exception) {
            closeSocket(socket);
        } finally {
            connections.remove(socket);
        }
    }

    /**
     * 将第一位玩家记为等待者，第二位到达时取出等待者并开局。
     * 此方法持有服务端对象的锁，使两条接入线程轮流修改等待位置。
     *
     * @param peer 刚接入的玩家连接包装对象
     */
    private synchronized void join(Peer peer) {
        if (waiting == null) {
            if (peer.send(BattleMessage.signal(BattleMessage.Type.WAITING))) {
                waiting = peer;
            }
            return;
        }
        BattleRoom room = new BattleRoom(waiting, peer);
        waiting = null;
        room.start();
    }

    /**
     * 清空离开者的等待位置，并在释放配对锁后通知其所属房间。
     *
     * @param peer 已离开的玩家
     */
    private void leave(Peer peer) {
        BattleRoom room;
        synchronized (this) {
            if (waiting == peer) {
                waiting = null;
            }
            room = peer.room;
        }
        if (room != null) {
            room.leave(peer);
        }
    }

    /**
     * 关闭对战监听，停止接收后台任务，并关闭已接受的连接。
     *
     * @throws IOException 关闭对战监听失败
     */
    @Override
    public void close() throws IOException {
        listener.close();
        clients.shutdownNow();
        connections.forEach(BattleServer::closeSocket);
    }

    /**
     * 尝试关闭一条连接。关闭出错时允许调用方继续清理其他连接。
     *
     * @param socket 需要关掉的客户端连接
     */
    private static void closeSocket(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
            // The connection is already unusable.
        }
    }

    /** 保存一名玩家的连接、消息写入对象和所属房间。 */
    static final class Peer {
        private final Socket socket;
        private final BufferedWriter output;
        private volatile BattleRoom room;

        /**
         * 为这条已建立的连接准备 UTF-8 文本写入对象。
         *
         * @param socket 玩家与服务端之间的连接
         * @throws IOException 无法取得连接的输出流
         */
        Peer(Socket socket) throws IOException {
            this.socket = socket;
            output = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(),
                    StandardCharsets.UTF_8));
        }

        /**
         * 在发送开局消息前记录房间，之后收到分数时可找到处理它的房间。
         *
         * @param room 为这位玩家配对的房间
         */
        void enter(BattleRoom room) {
            this.room = room;
        }

        /**
         * 每次持有玩家对象的锁写完一条带换行的 JSON 消息，避免并发发送时内容交错。
         *
         * @param message 要发给这位玩家的对战消息
         * @return 消息成功写入并刷新时为 {@code true}，发送失败并关闭连接时为 {@code false}
         */
        synchronized boolean send(BattleMessage message) {
            try {
                output.write(Json.encode(message));
                output.newLine();
                output.flush();
                return true;
            } catch (IOException exception) {
                closeSocket(socket);
                return false;
            }
        }
    }
}
