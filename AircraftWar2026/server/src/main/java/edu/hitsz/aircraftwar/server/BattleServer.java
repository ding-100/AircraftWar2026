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

final class BattleServer implements AutoCloseable {
    private final ServerSocket listener;
    private final ExecutorService clients = Executors.newCachedThreadPool();
    private final Set<Socket> connections = ConcurrentHashMap.newKeySet();
    private Peer waiting;

    BattleServer(int port) throws IOException {
        listener = new ServerSocket(port);
    }

    int port() {
        return listener.getLocalPort();
    }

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

    @Override
    public void close() throws IOException {
        listener.close();
        clients.shutdownNow();
        connections.forEach(BattleServer::closeSocket);
    }

    private static void closeSocket(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
            // The connection is already unusable.
        }
    }

    static final class Peer {
        private final Socket socket;
        private final BufferedWriter output;
        private volatile BattleRoom room;

        Peer(Socket socket) throws IOException {
            this.socket = socket;
            output = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(),
                    StandardCharsets.UTF_8));
        }

        void enter(BattleRoom room) {
            this.room = room;
        }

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
