package edu.hitsz.aircraftwar.network;

import edu.hitsz.aircraftwar.net.BattleMessage;

import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * 管理手机端的联机阶段与双方分数，所有状态都由页面主线程读写。
 * 网络回调先排回主线程，再统一更新状态，并按需通知页面。
 */
public final class BattleMatch implements AutoCloseable {
    /** 手机端看到的联机阶段。 */
    public enum Phase {
        /** 正在连接服务端。 */
        CONNECTING,
        /** 已连接，等待另一名玩家。 */
        WAITING,
        /** 本机对局正在进行。 */
        PLAYING,
        /** 本机已阵亡，继续等待对手得分与最终结果。 */
        LOCAL_FINISHED,
        /** 双方均已结束，已收到最终结果。 */
        FINISHED,
        /** 对手提前离开，对局中止。 */
        OPPONENT_LEFT,
        /** 连接失败或通信中断。 */
        DISCONNECTED;

        /**
         * 判断该阶段是否已结束对局。
         *
         * @return 最终结算、对手离开或断线时为 {@code true}
         */
        public boolean isTerminal() {
            return this == FINISHED || this == OPPONENT_LEFT || this == DISCONNECTED;
        }
    }

    /**
     * 保存一份不可变的对局状态，供页面读取。
     *
     * @param phase 当前联机阶段
     * @param score 本机累计得分
     * @param opponentScore 对手累计得分
     * @param isOpponentFinished 对手是否已阵亡
     * @param outcome 服务端返回的胜负结果，未结算时为 {@code null}
     */
    public record State(Phase phase, int score, int opponentScore, boolean isOpponentFinished,
                        BattleMessage.Outcome outcome) {
    }

    private final BattleClient client;
    private final Consumer<State> onChange;
    private State state = new State(Phase.CONNECTING, 0, 0, false, null);
    private boolean isClosed;

    /**
     * 创建网络客户端，并把收消息和断线回调交给页面线程处理。
     *
     * @param mainThread 将任务排入页面主线程的执行器
     * @param onChange 需要刷新页面时接收最新状态的回调
     */
    public BattleMatch(Executor mainThread, Consumer<State> onChange) {
        this.onChange = onChange;
        client = new BattleClient(
                message -> mainThread.execute(() -> receive(message)),
                () -> mainThread.execute(() -> end(Phase.DISCONNECTED)));
    }

    /**
     * 向页面发布当前连接状态，再发起后台连接。
     *
     * @param host 服务端主机名或 IP 地址
     */
    public void connect(String host) {
        updateState(state, true);
        client.connect(host);
    }

    /**
     * 供页面在主线程查询当前状态，包括未触发页面回调的本机分数变化。
     *
     * @return 最新的对局状态
     */
    public State state() {
        return state;
    }

    /**
     * 上报变化的分数或阵亡消息；普通报分只更新记录，阵亡时同时通知页面。
     *
     * @param score 本机累计得分
     * @param isDead 本机英雄机是否已阵亡
     */
    public void reportScore(int score, boolean isDead) {
        if (state.phase() != Phase.PLAYING || (!isDead && state.score() == score)) {
            return;
        }
        client.send(BattleMessage.report(score, isDead));
        updateState(new State(isDead ? Phase.LOCAL_FINISHED : Phase.PLAYING, score,
                state.opponentScore(), state.isOpponentFinished(), null), isDead);
    }

    /**
     * 在页面线程处理网络消息，已关闭或已终止的对局忽略迟到回调。
     *
     * @param message 网络客户端解析后的服务端消息
     */
    private void receive(BattleMessage message) {
        if (isClosed || state.phase().isTerminal()) {
            return;
        }
        switch (message.type()) {
            case WAITING -> updateState(new State(Phase.WAITING, 0, 0, false, null), true);
            case START -> updateState(new State(Phase.PLAYING, 0, 0, false, null), true);
            case OPPONENT -> updateState(new State(state.phase(), state.score(), message.opponentScore(),
                    message.opponentFinished(), null), true);
            case RESULT -> {
                client.close();
                updateState(new State(Phase.FINISHED, message.score(), message.opponentScore(),
                        true, message.outcome()), true);
            }
            case OPPONENT_LEFT -> end(Phase.OPPONENT_LEFT);
            default -> end(Phase.DISCONNECTED);
        }
    }

    /**
     * 在断线或对手离开时关闭连接，保留双方已知分数并通知页面。
     *
     * @param phase 中止原因对应的终止阶段
     */
    private void end(Phase phase) {
        if (isClosed || state.phase().isTerminal()) {
            return;
        }
        client.close();
        updateState(new State(phase, state.score(), state.opponentScore(),
                state.isOpponentFinished(), null), true);
    }

    /**
     * 统一保存新状态，仅在需要时调用页面回调；普通报分不触发页面刷新。
     *
     * @param nextState 要保存的完整状态
     * @param shouldNotify 是否需要通知页面刷新
     */
    private void updateState(State nextState, boolean shouldNotify) {
        state = nextState;
        if (shouldNotify) {
            onChange.accept(state);
        }
    }

    /** 由页面销毁流程主动关闭连接，不再处理已排队的网络回调。 */
    @Override
    public void close() {
        isClosed = true;
        client.close();
    }
}
