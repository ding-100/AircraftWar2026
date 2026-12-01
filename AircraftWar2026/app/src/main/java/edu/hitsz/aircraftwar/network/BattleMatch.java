package edu.hitsz.aircraftwar.network;

import edu.hitsz.aircraftwar.net.BattleMessage;

import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** All match state is observed and changed on the Activity's main thread. */
public final class BattleMatch implements AutoCloseable {
    public enum Phase {
        CONNECTING, WAITING, PLAYING, LOCAL_FINISHED, FINISHED, OPPONENT_LEFT, DISCONNECTED;

        public boolean isTerminal() {
            return this == FINISHED || this == OPPONENT_LEFT || this == DISCONNECTED;
        }
    }

    public record State(Phase phase, int score, int opponentScore, boolean isOpponentFinished,
                        BattleMessage.Outcome outcome) {
    }

    private final BattleClient client;
    private final Consumer<State> onChange;
    private State state = new State(Phase.CONNECTING, 0, 0, false, null);
    private boolean isClosed;

    public BattleMatch(Executor mainThread, Consumer<State> onChange) {
        this.onChange = onChange;
        client = new BattleClient(
                message -> mainThread.execute(() -> receive(message)),
                () -> mainThread.execute(() -> end(Phase.DISCONNECTED)));
    }

    public void connect(String host) {
        onChange.accept(state);
        client.connect(host);
    }

    public State state() {
        return state;
    }

    public void reportScore(int score, boolean isDead) {
        if (state.phase() != Phase.PLAYING || (!isDead && state.score() == score)) {
            return;
        }
        client.send(BattleMessage.report(score, isDead));
        state = new State(isDead ? Phase.LOCAL_FINISHED : Phase.PLAYING, score,
                state.opponentScore(), state.isOpponentFinished(), null);
        if (isDead) {
            onChange.accept(state);
        }
    }

    private void receive(BattleMessage message) {
        if (isClosed || state.phase().isTerminal()) {
            return;
        }
        switch (message.type()) {
            case WAITING -> publish(Phase.WAITING, 0, 0, false);
            case START -> publish(Phase.PLAYING, 0, 0, false);
            case OPPONENT -> publish(state.phase(), state.score(), message.opponentScore(),
                    message.opponentFinished());
            case RESULT -> {
                client.close();
                state = new State(Phase.FINISHED, message.score(), message.opponentScore(), true, message.outcome());
                onChange.accept(state);
            }
            case OPPONENT_LEFT -> end(Phase.OPPONENT_LEFT);
            default -> end(Phase.DISCONNECTED);
        }
    }

    private void end(Phase phase) {
        if (!isClosed && !state.phase().isTerminal()) {
            client.close();
            publish(phase, state.score(), state.opponentScore(), state.isOpponentFinished());
        }
    }

    private void publish(Phase phase, int score, int opponentScore, boolean isOpponentFinished) {
        state = new State(phase, score, opponentScore, isOpponentFinished, null);
        onChange.accept(state);
    }

    @Override
    public void close() {
        isClosed = true;
        client.close();
    }
}
