package edu.hitsz.aircraftwar.server;

import edu.hitsz.aircraftwar.net.NetworkConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

public final class GameServer {
    private GameServer() {
    }

    public static void main(String[] args) throws Exception {
        int battlePort = args.length > 0 ? Integer.parseInt(args[0]) : NetworkConfig.BATTLE_PORT;
        int rankPort = args.length > 1 ? Integer.parseInt(args[1]) : NetworkConfig.RANK_PORT;
        Path data = Path.of(args.length > 2 ? args[2] : "server-data");
        Files.createDirectories(data);
        CloudRanks ranks = new CloudRanks(data.resolve("cloud-rank.db"));
        try (BattleServer battle = new BattleServer(battlePort);
             RankHttpServer http = new RankHttpServer(rankPort, ranks)) {
            Thread shutdown = new Thread(() -> stop(battle, http), "AircraftWar-Stop");
            Runtime.getRuntime().addShutdownHook(shutdown);
            http.start();
            System.out.printf("Battle TCP port %d, ranking HTTP port %d%n", battle.port(), http.port());
            battle.serve();
        }
    }

    private static void stop(BattleServer battle, RankHttpServer http) {
        http.close();
        try {
            battle.close();
        } catch (IOException exception) {
            System.getLogger(GameServer.class.getName()).log(System.Logger.Level.WARNING,
                    "Could not close battle listener", exception);
        }
    }
}
