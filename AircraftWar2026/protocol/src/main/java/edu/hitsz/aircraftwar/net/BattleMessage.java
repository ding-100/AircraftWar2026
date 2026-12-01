package edu.hitsz.aircraftwar.net;

public record BattleMessage(Type type, int score, int opponentScore, boolean opponentFinished,
                            Outcome outcome) {
    public enum Type {
        WAITING, START, SCORE, DEAD, OPPONENT, RESULT, OPPONENT_LEFT
    }

    public enum Outcome {
        WIN, LOSS, DRAW
    }

    public static BattleMessage signal(Type type) {
        return new BattleMessage(type, 0, 0, false, null);
    }

    public static BattleMessage report(int score, boolean isFinished) {
        return new BattleMessage(isFinished ? Type.DEAD : Type.SCORE, score, 0, false, null);
    }

    public static BattleMessage opponent(int score, boolean isFinished) {
        return new BattleMessage(Type.OPPONENT, 0, score, isFinished, null);
    }

    public static BattleMessage result(int score, int opponentScore) {
        Outcome outcome = score == opponentScore ? Outcome.DRAW
                : score > opponentScore ? Outcome.WIN : Outcome.LOSS;
        return new BattleMessage(Type.RESULT, score, opponentScore, true, outcome);
    }
}
