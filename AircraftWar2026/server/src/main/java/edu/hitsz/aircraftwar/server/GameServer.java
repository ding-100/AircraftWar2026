package edu.hitsz.aircraftwar.server;

import edu.hitsz.aircraftwar.net.NetworkConfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 实验五服务端的启动入口。负责准备云榜数据库、启动对战和云榜服务，并在程序退出时关闭它们。
 */
public final class GameServer {
    /** 由 Java 直接调用 {@code main()} 启动服务，构造方法仅供类内部使用。 */
    private GameServer() {
    }

    /**
     * 启动云榜 HTTP 服务，再进入对战服务的连接接待循环。
     *
     * @param args 可选参数，依次为对战端口、云榜端口、数据目录，省略时使用默认值
     * @throws Exception 无法解析启动参数、准备数据库、启动服务或正常接收连接时抛出
     */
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

    /**
     * 在程序退出时关闭云榜和对战服务，并记录关闭对战监听时的错误。
     *
     * @param battle 负责接待联机玩家的对战服务
     * @param http 负责接收云榜请求的 HTTP 服务
     */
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
