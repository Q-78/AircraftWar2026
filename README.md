# AircraftWar2026 · 软件构造实践实验三

从 [Q-78/AircraftWar](https://github.com/Q-78/AircraftWar) Windows/Swing 工程迁移的 Android Java 飞机大战。保留实验二本地历史，在其 SurfaceView、触屏操作、原图和基础碰撞规则上完成实验三四项任务。

## 已完成

- XML 难度选择页：简单、普通、困难；按钮通过显式 Intent 传递难度和音乐设置到 GameActivity。
- 三档真实规则与原背景：敌机上限、生成／射击周期、敌机概率、时间递进、Boss 阈值及血量均按原工程实现。简单无 Boss，普通每 120 分、困难每 100 分触发。
- 音乐与音效开关，返回菜单后保留设置；MediaPlayer 播放普通／Boss BGM，Boss 消失恢复普通 BGM；SoundPool 播放双方子弹命中、补给、炸弹和一次性结束音效。
- 补齐音效所需的高级精英、Boss、五类掉落道具；线程间事件传递、异步加载、音频焦点、前后台暂停与返回释放。

本次不包含排行榜、联网、原桌面主动技能与存档续局；不需要后台 Service。细节与限制见 [实验三实现与验收](docs/实验三实现与验收.md)，平台对应关系见 [迁移对照](docs/迁移对照.md)。

## 构建和运行

工程没有 Gradle Wrapper，保留现有 SDK 手工构建路线。默认使用本机 Android SDK、Android Studio 自带 JDK，以 Java 17 为编译目标：

```sh
./scripts/build-debug.sh
./scripts/test-model.sh
~/Library/Android/sdk/platform-tools/adb install -r apk/AircraftWar2026-debug.apk
./scripts/test-device.sh
```

默认 SDK build-tools 36.0.0、platforms/android-37.0，最低 API 30、目标 API 36。可通过 `ANDROID_SDK_ROOT` 和 `AW_JAVA_HOME` 调整路径。调试密钥生成于被忽略的 `build/debug.keystore`，请保留以便后续覆盖安装，不提交密钥。没有声称 Gradle 构建已通过。

新包为 [`apk/AircraftWar2026-debug.apk`](apk/AircraftWar2026-debug.apk)，版本 3.0（code 3）。菜单选择难度，拖动飞机，自动射击；系统返回键或“返回菜单”结束当前局。HOME 暂停，切回原任务继续。

本机 API 37 模拟器通过 38 项模型断言、34 项设备断言及音频日志检查；已实际安装、启动、拖动和返回。Boss／道具使用独立测试包设置确定场景触发真实规则，测试代码不打入游戏包。截图、构建记录和校验值见 [验收文档](docs/实验三实现与验收.md)。扬声器实际听感、其他系统版本及长时间自然游玩仍需人工补验。

2026-11-24 开发阶段通过 GitHub 插件只读核对：本地实验二与远端导入历史不同，基线 31 个文件一致、旧 APK 不同。2026-11-30 按用户授权同步，以合并提交 `ce1b0a6` 衔接两边历史，保留已验收的源码与新 APK；同步使用普通推送，不做 force push。详情见验收文档。
