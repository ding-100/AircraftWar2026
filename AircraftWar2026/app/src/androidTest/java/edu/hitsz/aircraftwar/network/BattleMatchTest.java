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
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public final class BattleMatchTest {
    private final BlockingQueue<Runnable> mainTasks = new LinkedBlockingQueue<>();
    private final BlockingQueue<BattleMatch.State> updates = new LinkedBlockingQueue<>();
    private ServerSocket server;
    private Socket peer;
    private BufferedReader input;
    private BufferedWriter output;
    private BattleMatch match;

    @Before
    public void connectToLocalPeer() throws Exception {
        server = new ServerSocket();
        server.setReuseAddress(true);
        server.bind(new InetSocketAddress("127.0.0.1", NetworkConfig.BATTLE_PORT));
        server.setSoTimeout(5000);
        Thread owner = Thread.currentThread();
        // 将网络回调排队，再由同一测试线程依次执行，模拟页面线程的串行处理。
        match = new BattleMatch(mainTasks::add, state -> {
            assertSame(owner, Thread.currentThread());
            updates.add(state);
        });
        match.connect("127.0.0.1");
        expectPhase(BattleMatch.Phase.CONNECTING);
        peer = server.accept();
        peer.setSoTimeout(5000);
        input = new BufferedReader(new InputStreamReader(peer.getInputStream(), StandardCharsets.UTF_8));
        output = new BufferedWriter(new OutputStreamWriter(peer.getOutputStream(), StandardCharsets.UTF_8));
    }

    @After
    public void closeConnections() throws Exception {
        if (match != null) {
            match.close();
        }
        if (peer != null) {
            peer.close();
        }
        if (server != null) {
            server.close();
        }
    }

    @Test
    public void scoreChangesStaySilentButDeathNotifiesThePage() throws Exception {
        send(BattleMessage.signal(BattleMessage.Type.WAITING));
        dispatchNext();
        expectPhase(BattleMatch.Phase.WAITING);
        match.reportScore(99, false);
        startPlaying();

        match.reportScore(0, false);
        match.reportScore(70, false);
        assertEquals(BattleMessage.report(70, false), readMessage());
        assertEquals(70, match.state().score());
        assertTrue(updates.isEmpty());

        match.reportScore(70, false);
        match.reportScore(70, true);
        assertEquals(BattleMessage.report(70, true), readMessage());
        expectPhase(BattleMatch.Phase.LOCAL_FINISHED);
        assertEquals(70, match.state().score());
        match.reportScore(80, true);
        assertEquals(70, match.state().score());
        assertTrue(updates.isEmpty());
    }

    @Test
    public void finalResultPreservesScoresAndIgnoresQueuedOpponentUpdates() throws Exception {
        startPlaying();
        match.reportScore(70, true);
        assertEquals(BattleMessage.report(70, true), readMessage());
        expectPhase(BattleMatch.Phase.LOCAL_FINISHED);
        send(BattleMessage.opponent(50, false));
        dispatchNext();
        expectPhase(BattleMatch.Phase.LOCAL_FINISHED);
        assertEquals(70, match.state().score());
        assertEquals(50, match.state().opponentScore());

        send(BattleMessage.result(70, 50), BattleMessage.opponent(999, false));
        // 先收到两个回调再执行，复现终局时网络消息已在页面线程排队的情况。
        Runnable result = nextTask();
        Runnable lateUpdate = nextTask();
        result.run();
        BattleMatch.State finished = expectPhase(BattleMatch.Phase.FINISHED);
        lateUpdate.run();
        match.reportScore(80, true);
        assertSame(finished, match.state());
        assertEquals(70, finished.score());
        assertEquals(50, finished.opponentScore());
        assertTrue(finished.isOpponentFinished());
        assertEquals(BattleMessage.Outcome.WIN, finished.outcome());
        assertTrue(updates.isEmpty());
        assertNull(input.readLine());
    }

    @Test
    public void opponentLeavingKeepsKnownScoresAndEndsTheConnection() throws Exception {
        exchangeScores();
        send(BattleMessage.signal(BattleMessage.Type.OPPONENT_LEFT));
        dispatchNext();
        expectPhase(BattleMatch.Phase.OPPONENT_LEFT);
        assertKnownScores();
        assertNull(input.readLine());
    }

    @Test
    public void disconnectionKeepsKnownScoresAndNotifiesOnce() throws Exception {
        exchangeScores();
        peer.close();
        dispatchNext();
        expectPhase(BattleMatch.Phase.DISCONNECTED);
        assertKnownScores();
        match.close();
        assertTrue(updates.isEmpty());
    }

    @Test
    public void closingThePageIgnoresAnAlreadyQueuedStart() throws Exception {
        send(BattleMessage.signal(BattleMessage.Type.START));
        Runnable lateStart = nextTask();
        BattleMatch.State beforeClose = match.state();
        match.close();
        lateStart.run();
        assertSame(beforeClose, match.state());
        assertTrue(updates.isEmpty());
        assertNull(input.readLine());
    }

    private void startPlaying() throws Exception {
        send(BattleMessage.signal(BattleMessage.Type.START));
        dispatchNext();
        expectPhase(BattleMatch.Phase.PLAYING);
    }

    private void exchangeScores() throws Exception {
        startPlaying();
        match.reportScore(70, false);
        assertEquals(BattleMessage.report(70, false), readMessage());
        send(BattleMessage.opponent(50, false));
        dispatchNext();
        expectPhase(BattleMatch.Phase.PLAYING);
    }

    private void assertKnownScores() {
        assertEquals(70, match.state().score());
        assertEquals(50, match.state().opponentScore());
        assertNull(match.state().outcome());
    }

    private BattleMatch.State expectPhase(BattleMatch.Phase phase) {
        BattleMatch.State state = updates.remove();
        assertEquals(phase, state.phase());
        assertSame(state, match.state());
        assertTrue(updates.isEmpty());
        return state;
    }

    private void send(BattleMessage... messages) throws Exception {
        for (BattleMessage message : messages) {
            output.write(Json.encode(message));
            output.newLine();
        }
        output.flush();
    }

    private BattleMessage readMessage() throws Exception {
        String line = input.readLine();
        assertNotNull("Expected a score or death report", line);
        return Json.decode(line, BattleMessage.class);
    }

    private void dispatchNext() throws Exception {
        nextTask().run();
    }

    private Runnable nextTask() throws Exception {
        Runnable task = mainTasks.poll(5, TimeUnit.SECONDS);
        assertNotNull("Expected a queued network callback", task);
        return task;
    }
}
