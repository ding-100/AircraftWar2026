package edu.hitsz.aircraftwar.server;

import edu.hitsz.aircraftwar.net.BattleMessage;
import edu.hitsz.aircraftwar.net.BattleMessage.Outcome;
import edu.hitsz.aircraftwar.net.BattleMessage.Type;
import edu.hitsz.aircraftwar.net.Json;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class BattleServerTest {
    private BattleServer server;
    private ExecutorService listener;
    private Future<?> running;

    @Before
    public void startServer() throws IOException {
        server = new BattleServer(0);
        listener = Executors.newSingleThreadExecutor();
        running = listener.submit(() -> {
            server.serve();
            return null;
        });
    }

    @After
    public void stopServer() throws Exception {
        try {
            server.close();
            running.get(3, TimeUnit.SECONDS);
        } finally {
            listener.shutdownNow();
        }
    }

    @Test
    public void onlyFinishesAfterBothPlayersDieAndReportsBothPerspectives() throws IOException {
        try (Player first = new Player(server.port())) {
            assertEquals(Type.WAITING, first.receive().type());
            try (Player second = new Player(server.port())) {
                assertEquals(Type.START, first.receive().type());
                assertEquals(Type.START, second.receive().type());

                first.send(30, false);
                BattleMessage score = second.receive();
                assertEquals(Type.OPPONENT, score.type());
                assertEquals(30, score.opponentScore());
                assertFalse(score.opponentFinished());

                first.send(45, true);
                BattleMessage death = second.receive();
                assertEquals(Type.OPPONENT, death.type());
                assertEquals(45, death.opponentScore());
                assertTrue(death.opponentFinished());

                second.send(20, false);
                assertEquals(BattleMessage.opponent(20, false), first.receive());
                first.send(90, false); // A late score from the finished player must not replace 45.
                second.send(35, true);

                assertResult(first.receive(), 45, 35, Outcome.WIN);
                assertResult(second.receive(), 35, 45, Outcome.LOSS);
            }
        }
    }

    @Test
    public void roomsStayIndependentAndAnEarlyDisconnectIsReportedToItsOpponent() throws IOException {
        try (Player first = new Player(server.port())) {
            assertEquals(Type.WAITING, first.receive().type());
            try (Player second = new Player(server.port())) {
                assertEquals(Type.START, first.receive().type());
                assertEquals(Type.START, second.receive().type());
                try (Player third = new Player(server.port())) {
                    assertEquals(Type.WAITING, third.receive().type());
                    try (Player fourth = new Player(server.port())) {
                        verifyOtherRoom(first, second, third, fourth);
                    }
                }
            }
        }
    }

    private void verifyOtherRoom(Player first, Player second, Player third, Player fourth)
            throws IOException {
        assertEquals(Type.START, third.receive().type());
        assertEquals(Type.START, fourth.receive().type());

        first.close();
        assertEquals(Type.OPPONENT_LEFT, second.receive().type());
        third.send(0, true);
        assertEquals(BattleMessage.opponent(0, true), fourth.receive());
        fourth.send(0, true);
        assertResult(third.receive(), 0, 0, Outcome.DRAW);
        assertResult(fourth.receive(), 0, 0, Outcome.DRAW);
    }

    private void assertResult(BattleMessage message, int score, int opponent, Outcome outcome) {
        assertEquals(Type.RESULT, message.type());
        assertEquals(score, message.score());
        assertEquals(opponent, message.opponentScore());
        assertEquals(outcome, message.outcome());
    }

    private static final class Player implements AutoCloseable {
        private final Socket socket;
        private final BufferedReader input;
        private final BufferedWriter output;

        Player(int port) throws IOException {
            socket = new Socket("127.0.0.1", port);
            socket.setSoTimeout(3000);
            input = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            output = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        }

        void send(int score, boolean isDead) throws IOException {
            output.write(Json.encode(BattleMessage.report(score, isDead)));
            output.newLine();
            output.flush();
        }

        BattleMessage receive() throws IOException {
            return Json.decode(input.readLine(), BattleMessage.class);
        }

        @Override
        public void close() throws IOException {
            socket.close();
        }
    }
}
