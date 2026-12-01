package edu.hitsz.aircraftwar.server;

import edu.hitsz.aircraftwar.net.BattleMessage;
import edu.hitsz.aircraftwar.server.BattleServer.Peer;

import java.io.IOException;

final class BattleRoom {
    private final Player first;
    private final Player second;
    private boolean isFinished;

    BattleRoom(Peer first, Peer second) {
        this.first = new Player(first);
        this.second = new Player(second);
    }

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

    synchronized void leave(Peer sender) {
        if (!isFinished) {
            isFinished = true;
            Peer opponent = sender == first.peer ? second.peer : first.peer;
            opponent.send(BattleMessage.signal(BattleMessage.Type.OPPONENT_LEFT));
        }
    }

    private static final class Player {
        private final Peer peer;
        private int score;
        private boolean isDead;

        Player(Peer peer) {
            this.peer = peer;
        }
    }
}
