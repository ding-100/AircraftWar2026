package edu.hitsz.aircraftwar.network;

import android.util.Log;

import edu.hitsz.aircraftwar.net.BattleMessage;
import edu.hitsz.aircraftwar.net.Json;
import edu.hitsz.aircraftwar.net.NetworkConfig;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * 用独立的读写队列收发换行分隔的 TCP 消息，避免阻塞页面线程。
 * 收消息和断线回调由后台线程调用，交给 {@link BattleMatch} 排回页面线程。
 */
final class BattleClient implements AutoCloseable {
    private static final String TAG = "AircraftWarBattle";
    private final Socket socket = new Socket();
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private final AtomicBoolean isClosed = new AtomicBoolean();
    private final Consumer<BattleMessage> onMessage;
    private final Runnable onDisconnected;
    private volatile BufferedWriter output;

    /**
     * 创建一条连接及其读写队列，保存消息与异常断开的回调。
     *
     * @param onMessage 收到有效消息时在读线程执行的回调
     * @param onDisconnected 异常或输入结束时仅执行一次的断线回调
     */
    BattleClient(Consumer<BattleMessage> onMessage, Runnable onDisconnected) {
        this.onMessage = onMessage;
        this.onDisconnected = onDisconnected;
    }

    /**
     * 把连接和接收循环交给读线程。
     *
     * @param host 服务端的主机名或 IP 地址
     */
    void connect(String host) {
        reader.execute(() -> readMessages(host));
    }

    /**
     * 在后台建连、逐行接收消息；正常读完或发生异常都经过同一断开清理路径。
     *
     * @param host 要连接的服务端地址
     */
    private void readMessages(String host) {
        try {
            socket.connect(new InetSocketAddress(host, NetworkConfig.BATTLE_PORT), 5000);
            socket.setTcpNoDelay(true);
            Log.d(TAG, "Connected to battle server");
            output = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(),
                    StandardCharsets.UTF_8));
            try (BufferedReader input = new BufferedReader(new InputStreamReader(
                    socket.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = input.readLine()) != null) {
                    onMessage.accept(parseMessage(line));
                }
            }
        } catch (IOException | IllegalArgumentException exception) {
            if (!isClosed.get()) {
                Log.w(TAG, "Battle connection or read failed", exception);
            }
        } finally {
            disconnect();
        }
    }

    /**
     * 解析一行 JSON 并检查现有协议要求的消息类型与结算结果。
     *
     * @param line 一条不含换行分隔符的消息
     * @return 通过校验的对战消息
     * @throws IOException 缺少消息类型，或结算消息缺少胜负结果
     * @throws IllegalArgumentException JSON 无效或没有消息对象
     */
    private static BattleMessage parseMessage(String line) throws IOException {
        BattleMessage message = Json.decode(line, BattleMessage.class);
        if (message.type() == null
                || (message.type() == BattleMessage.Type.RESULT && message.outcome() == null)) {
            throw new IOException("Invalid battle message");
        }
        return message;
    }

    /**
     * 将开局后的报分任务交给写线程，连接已关闭时忽略迟到的任务。
     *
     * @param message 本机得分或阵亡消息
     */
    void send(BattleMessage message) {
        try {
            writer.execute(() -> writeMessage(message));
        } catch (RejectedExecutionException ignored) {
            // 页面或读线程已关闭连接，写队列不再接收任务。
        }
    }

    /**
     * 在写线程发送一整行消息并刷新缓冲，发送失败时走断开清理。
     *
     * @param message 待编码并发送的消息
     */
    private void writeMessage(BattleMessage message) {
        try {
            output.write(Json.encode(message));
            output.newLine();
            output.flush();
        } catch (IOException exception) {
            if (!isClosed.get()) {
                Log.w(TAG, "Could not send battle score", exception);
            }
            disconnect();
        }
    }

    /** 在读写结束或异常时清理连接，仅首次完成清理的调用方通知断线。 */
    private void disconnect() {
        if (stop()) {
            onDisconnected.run();
        }
    }

    /**
     * 以原子标记保证只清理一次，并关闭连接及两个后台队列。
     *
     * @return 当前调用方首次开始清理时为 {@code true}
     */
    private boolean stop() {
        if (!isClosed.compareAndSet(false, true)) {
            return false;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
            // 即使连接关闭报错，仍需在 finally 中停止读写队列。
        } finally {
            reader.shutdownNow();
            writer.shutdownNow();
        }
        return true;
    }

    /** 由页面退出或正常结算主动关闭连接，不触发异常断线回调。 */
    @Override
    public void close() {
        stop();
    }
}
