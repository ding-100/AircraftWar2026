package edu.hitsz.aircraftwar.net;

/**
 * 定义 Android 客户端和 Java 服务端共用的默认端口与云榜路径。
 * 服务端用这些值监听连接和登记请求路径，客户端用它们连接服务端。
 */
public final class NetworkConfig {
    /** 双人对战使用的默认 TCP 端口。 */
    public static final int BATTLE_PORT = 8888;

    /** 云排行榜使用的默认 HTTP 端口。 */
    public static final int RANK_PORT = 8080;

    /** 云榜查询和上传共用的 HTTP 路径，由请求方法区分两种操作。 */
    public static final String RANK_PATH = "/api/ranks";

    /** 通过类名读取配置常量，构造方法仅供类内部使用。 */
    private NetworkConfig() {
    }
}
