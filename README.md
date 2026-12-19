# AircraftWar2026 · 软件构造实践实验五

从 [Q-78/AircraftWar](https://github.com/Q-78/AircraftWar) Windows/Swing 工程迁移的 Android Java 飞机大战。保留实验二本地历史，沿用 SurfaceView、触屏操作、原图和实验三的难度／音频功能，新增实验四排行榜及 SQLite 存储。

## 实验五当前状态（2026-12-07）

新增 TCP 双人同难度配对、分数实时同步、双方死亡后的服务端结算，以及 HTTP 网络排行榜（选择本地成绩上传、查询）。附独立 Java 服务端，原单机和本地 SQLite 排行榜保留。

当前 APK 为 **5.0 / code 5**。编译、签名、38 项游戏模型、13 项成绩模型、17 项本机网络集成检查、9 项生产 BattleClient 传输检查通过。**本轮没有安装或运行模拟器，双 Android 页面验收仍待完成。** 下文实验四验收只针对历史 4.0。

```sh
./scripts/build-debug.sh
./scripts/test-network.sh
./scripts/run-server.sh
```

保持服务端终端运行。模拟器进入首页“联机对战 / 网络排行榜”，服务器地址填 `10.0.2.2`，端口默认 8888 / 8080。两名玩家选择相同难度。局域网真机、协议与存储差异、完整测试证据见 [实验五实现与验收](docs/实验五实现与验收.md)；独立服务端见 [server](server/README.md)。需要部署服务器后才能使用网络功能，不是已有的公网服务。

## 功能与当前状态

- XML 难度选择页：简单、普通、困难；按钮通过显式 Intent 传递难度和音乐设置到 GameActivity。
- 三档真实规则与原背景：敌机上限、生成／射击周期、敌机概率、时间递进、Boss 阈值及血量均按原工程实现。简单无 Boss，普通每 120 分、困难每 100 分触发。
- 音乐与音效开关，返回菜单后保留设置；MediaPlayer 播放普通／Boss BGM，Boss 消失恢复普通 BGM；SoundPool 播放双方子弹命中、补给、炸弹和一次性结束音效。
- 补齐音效所需的高级精英、Boss、五类掉落道具；线程间事件传递、异步加载、音频焦点、前后台暂停与返回释放。

- 实验四：XML 排行榜页、按难度筛选、分数降序、首名高亮、添加记录、删除确认；游戏结束后可录入本局成绩。
- 实验四：统一 ScoreRecordDao 接口，保留文件版用于对照，正式页面使用 SQLite；后台读写、参数化删除及同记录防重复保存。

**2026-12-01：4.0 已安装，用户确认已完成人工验收，并授权推送 GitHub。** AI 已核对安装版本和首页排行榜入口；38 项游戏模型和 13 项成绩模型检查通过。人工验收结论来自用户反馈，未附逐项测试日志；此前自动设备脚本在删除确认按钮定位处失败，脚本修改后仍未复跑，不将人工确认写成自动测试通过。

本次不包含联网、原桌面主动技能与存档续局；不需要后台 Service、数据库服务器或 Docker。细节见 [实验四实现与验收](docs/实验四实现与验收.md)，历史见 [实验三实现与验收](docs/实验三实现与验收.md)，平台对应关系见 [迁移对照](docs/迁移对照.md)。

## 构建和运行

工程已包含 Gradle Wrapper，可直接用 Android Studio 打开项目并同步，然后通过工具栏构建或运行 `app`。Gradle 使用 Android Gradle Plugin 9.1.1、Gradle 9.6.0，编译 SDK 为本机已安装的 `platforms/android-37.0`，以 Java 17 为编译目标。2026-12-09 已在 Android Studio 完成同步和 `:app:assembleDebug` 构建，产物为 `app/build/outputs/apk/debug/app-debug.apk`。

命令行使用 Android Studio 自带 JDK 构建：

```sh
JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home" ./gradlew :app:assembleDebug
```

同时保留现有 SDK 手工构建路线及模型检查：

```sh
./scripts/build-debug.sh
./scripts/test-model.sh
./scripts/test-rank.sh --build-only
```

手工构建默认 SDK build-tools 36.0.0、platforms/android-37.0，最低 API 30、目标 API 36。可通过 `ANDROID_SDK_ROOT` 和 `AW_JAVA_HOME` 调整手工构建路径。手工构建的调试密钥生成于被忽略的 `build/debug.keystore`，请保留以便后续覆盖安装，不提交密钥。

历史实验四包为 4.0（code 4）；同路径 [`apk/AircraftWar2026-debug.apk`](apk/AircraftWar2026-debug.apk) 现在已更新为实验五 **5.0（code 5）**。首页“困难”下面、“音乐”上面是“排行榜”；游戏结束后显示“保存成绩 / 排行榜”。只有确认保存才产生记录。菜单选择难度后拖动飞机，自动射击；系统返回键或“返回菜单”结束当前局。HOME 暂停，切回原任务继续。

上面的三个命令均不安装或启动模拟器。`test-rank.sh` 不带参数也只编译；只有显式 `--run` 才执行设备验收。需要更新游戏时，结束当前局后再执行：

```sh
~/Library/Android/sdk/platform-tools/adb install -r apk/AircraftWar2026-debug.apk
```

2026-11-30 检查时模拟器还是 3.0，因此当时没有排行榜入口。2026-12-01 已在 AircraftWar_Test_API_37 覆盖安装 4.0，安装返回 Success，首页排行榜按钮显示正常；没有清空应用数据。自动设备检查命令及影响见实验四文档。

**实验三历史验收（3.0 包）**：本机 API 37 模拟器通过 38 项模型断言、34 项设备断言及音频日志检查；当时已实际安装、启动、拖动和返回。这些设备结果不能作为新 4.0 包的验收结果。Boss／道具使用独立测试包设置确定场景触发真实规则，测试代码不打入游戏包。截图、构建记录和校验值见 [验收文档](docs/实验三实现与验收.md)。扬声器实际听感、其他系统版本及长时间自然游玩仍需人工补验。

2026-11-24 开发阶段通过 GitHub 插件只读核对：本地实验二与远端导入历史不同，基线 31 个文件一致、旧 APK 不同。2026-11-30 按用户授权同步，以合并提交 `ce1b0a6` 衔接两边历史，保留已验收的源码与新 APK；同步使用普通推送，不做 force push。详情见验收文档。
