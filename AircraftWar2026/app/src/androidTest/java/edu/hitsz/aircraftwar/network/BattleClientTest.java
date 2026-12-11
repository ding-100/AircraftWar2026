package edu.hitsz.aircraftwar.network;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import edu.hitsz.aircraftwar.net.BattleMessage;
import edu.hitsz.aircraftwar.net.Json;
import edu.hitsz.aircraftwar.net.NetworkConfig;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class BattleClientTest {
    private final BlockingQueue<BattleMessage> messages = new LinkedBlockingQueue<>();
    private final CountDownLatch disconnected = new CountDownLatch(1);
    private final AtomicInteger disconnectCount = new AtomicInteger();
    private ServerSocket server;
    private Socket peer;
    private BufferedReader input;
    private BufferedWriter output;
    private BattleClient client;

    @Before
    public void connectLocalPeer() throws Exception {
        server = new ServerSocket();
        server.setReuseAddress(true);
        server.bind(new InetSocketAddress("127.0.0.1", NetworkConfig.BATTLE_PORT));
        server.setSoTimeout(5000);
        client = new BattleClient(messages::add, () -> {
            disconnectCount.incrementAndGet();
            disconnected.countDown();
        });
        client.connect("127.0.0.1");
        peer = server.accept();
        peer.setSoTimeout(5000);
        input = new BufferedReader(new InputStreamReader(peer.getInputStream(), StandardCharsets.UTF_8));
        output = new BufferedWriter(new OutputStreamWriter(peer.getOutputStream(), StandardCharsets.UTF_8));
    }

    @After
    public void closeConnections() throws Exception {
        if (client != null) {
            client.close();
        }
        if (peer != null) {
            peer.close();
        }
        if (server != null) {
            server.close();
        }
    }

    @Test
    public void validMessagesAndOutgoingReportsKeepTheirLineBoundaries() throws Exception {
        BattleMessage start = BattleMessage.signal(BattleMessage.Type.START);
        BattleMessage result = BattleMessage.result(70, 50);
        send(Json.encode(start));
        send(Json.encode(result));
        assertEquals(start, messages.poll(5, TimeUnit.SECONDS));
        assertEquals(result, messages.poll(5, TimeUnit.SECONDS));

        client.send(BattleMessage.report(70, false));
        assertEquals(BattleMessage.report(70, false), Json.decode(input.readLine(), BattleMessage.class));
        client.close();
        assertNull(input.readLine());
        assertEquals(0, disconnectCount.get());
        // 正常关闭不应上报异常断线，之后的发送任务也应安全忽略。
        client.send(BattleMessage.report(80, true));
        assertEquals(0, disconnectCount.get());
    }

    @Test
    public void invalidJsonDisconnectsWithoutDeliveringAMessage() throws Exception {
        assertRejected("{");
    }

    @Test
    public void missingMessageTypeDisconnectsWithoutDeliveringAMessage() throws Exception {
        assertRejected("{}");
    }

    @Test
    public void resultWithoutOutcomeDisconnectsWithoutDeliveringAMessage() throws Exception {
        assertRejected("{\"type\":\"RESULT\",\"score\":70,\"opponentScore\":50}");
    }

    @Test
    public void endOfInputClosesTheSocketAndNotifiesOnlyOnce() throws Exception {
        peer.shutdownOutput();
        assertTrue(disconnected.await(5, TimeUnit.SECONDS));
        assertNull(input.readLine());
        client.close();
        assertEquals(1, disconnectCount.get());
        assertTrue(messages.isEmpty());
    }

    private void assertRejected(String line) throws Exception {
        send(line);
        assertTrue(disconnected.await(5, TimeUnit.SECONDS));
        assertTrue(messages.isEmpty());
        assertNull(input.readLine());
        client.close();
        assertEquals(1, disconnectCount.get());
    }

    private void send(String line) throws Exception {
        output.write(line);
        output.newLine();
        output.flush();
    }
}
