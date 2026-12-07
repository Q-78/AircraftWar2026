# AircraftWar 独立 Java 服务端

Java 17+，仅依赖 JDK 的 java.net 与 jdk.httpserver，不依赖 Android 或 Gradle。

在仓库根目录运行 `./scripts/run-server.sh`；本机监听 TCP 8888 / HTTP 8080。
局域网使用 `./scripts/run-server.sh 0.0.0.0`。保持该终端运行，Ctrl+C 停止。

也可独立构建运行：

```sh
javac --release 17 --add-modules jdk.httpserver AircraftServer.java
java --add-modules jdk.httpserver AircraftServer 127.0.0.1 8888 8080 /path/to/ranks.properties
```

参数依次为监听地址、TCP 端口、HTTP 端口、成绩数据文件。此教学服务不含登录鉴权或 TLS，不用于直接向公网提供生产服务。

完整协议与验收：[实验五实现与验收](../docs/实验五实现与验收.md)。
