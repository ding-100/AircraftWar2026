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

final class BattleClient implements AutoCloseable {
    private static final String TAG = "AircraftWarBattle";
    private final Socket socket = new Socket();
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private final ExecutorService writer = Executors.newSingleThreadExecutor();
    private final AtomicBoolean isClosed = new AtomicBoolean();
    private final Consumer<BattleMessage> onMessage;
    private final Runnable onDisconnected;
    private volatile BufferedWriter output;

    BattleClient(Consumer<BattleMessage> onMessage, Runnable onDisconnected) {
        this.onMessage = onMessage;
        this.onDisconnected = onDisconnected;
    }

    void connect(String host) {
        reader.execute(() -> readMessages(host));
    }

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
                    BattleMessage message = Json.decode(line, BattleMessage.class);
                    if (message.type() == null
                            || (message.type() == BattleMessage.Type.RESULT && message.outcome() == null)) {
                        throw new IOException("Invalid battle message");
                    }
                    onMessage.accept(message);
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

    void send(BattleMessage message) {
        try {
            writer.execute(() -> writeMessage(message));
        } catch (RejectedExecutionException ignored) {
            // The Activity or read thread has already closed the connection.
        }
    }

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

    private void disconnect() {
        if (stop()) {
            onDisconnected.run();
        }
    }

    private boolean stop() {
        if (!isClosed.compareAndSet(false, true)) {
            return false;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
            // Closing the connection is best effort.
        } finally {
            reader.shutdownNow();
            writer.shutdownNow();
        }
        return true;
    }

    @Override
    public void close() {
        stop();
    }
}
