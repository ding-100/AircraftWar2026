package edu.hitsz.aircraftwar.server;

import edu.hitsz.aircraftwar.net.BattleMessage;
import edu.hitsz.aircraftwar.server.BattleServer.Peer;

import java.io.IOException;

/**
 * 保存一局对战的两名玩家、各自的总分和阵亡状态。
 * 房间依次处理开局、分数更新和离开消息，等双方都阵亡才发送最终结果。
 */
final class BattleRoom {
    private final Player first;
    private final Player second;
    private boolean isFinished;

    /**
     * 为两个已经配对的连接创建一局独立的对战状态。
     *
     * @param first 先进入等待状态的玩家
     * @param second 与等待者配对的玩家
     */
    BattleRoom(Peer first, Peer second) {
        this.first = new Player(first);
        this.second = new Player(second);
    }

    /** 将两位玩家登记到当前房间并发送开局消息。发送失败时按相应玩家离开处理。 */
    synchronized void start() {
        first.peer.enter(this);
        second.peer.enter(this);
        BattleMessage start = BattleMessage.signal(BattleMessage.Type.START);
        boolean firstStarted = first.peer.send(start);
        boolean secondStarted = second.peer.send(start);
        if (!firstStarted) {
            leave(first.peer);
        } else if (!secondStarted) {
            leave(second.peer);
        }
    }

    /**
     * 更新发送者的总分和阵亡状态，再向对手转发，或在双方阵亡时结算。
     *
     * @param sender 房间内发来消息的玩家
     * @param message 携带当前总分的得分或阵亡消息
     * @throws IOException 收到的消息类型不符合要求，或上报总分低于已记录的分数
     */
    synchronized void receive(Peer sender, BattleMessage message) throws IOException {
        if (isFinished) {
            return;
        }
        Player player = sender == first.peer ? first : second;
        Player opponent = sender == first.peer ? second : first;
        if (player.isDead) {
            return;
        }
        boolean isDeath = message.type() == BattleMessage.Type.DEAD;
        if ((!isDeath && message.type() != BattleMessage.Type.SCORE) || message.score() < player.score) {
            throw new IOException("Invalid battle update");
        }
        player.score = message.score();
        player.isDead = isDeath;
        if (first.isDead && second.isDead) {
            isFinished = true;
            first.peer.send(BattleMessage.result(first.score, second.score));
            second.peer.send(BattleMessage.result(second.score, first.score));
        } else {
            opponent.peer.send(BattleMessage.opponent(player.score, player.isDead));
        }
    }

    /**
     * 一位玩家在结算前断开时结束房间，并通知对手对战中止。
     *
     * @param sender 离开房间的玩家
     */
    synchronized void leave(Peer sender) {
        if (!isFinished) {
            isFinished = true;
            Peer opponent = sender == first.peer ? second.peer : first.peer;
            opponent.send(BattleMessage.signal(BattleMessage.Type.OPPONENT_LEFT));
        }
    }

    /** 房间对一名玩家的记录，包含连接、当前总分和阵亡状态。 */
    private static final class Player {
        private final Peer peer;
        private int score;
        private boolean isDead;

        /**
         * 关联玩家连接，总分和阵亡状态使用字段的初始值。
         *
         * @param peer 这名玩家的连接包装对象
         */
        Player(Peer peer) {
            this.peer = peer;
        }
    }
}
