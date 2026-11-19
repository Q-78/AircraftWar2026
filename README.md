# AircraftWar2026 · 实验二

Java Android 项目，最低 API 30。`MainActivity` 载入 `BaseGame`；`BaseGame` 用 SurfaceView 子线程更新和绘制，`GameWorld` 保存平台无关的移动、碰撞、生成与计分规则。默认单机模式。

原工程：[Q-78/AircraftWar](https://github.com/Q-78/AircraftWar)。原版 `AbstractFlyingObject.crash()` 的飞机纵向碰撞区域规则已迁移到 `GameWorld.Object.hits()`；图片加载和窗口边界已改为 Android 资源与逻辑画布尺寸。

当前 drawable 图片是临时绘制的占位图，用于验证迁移流程。网络限制使原仓库二进制素材未能下载，后续应以仓库 `src/images` 同名图片替换。

运行：用 Android Studio 打开本目录，使用 JDK 17、Android SDK 36，运行 `app`。手指拖动英雄机；自动射击。游戏结束后重新启动应用。
