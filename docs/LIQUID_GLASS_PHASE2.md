# 液态玻璃：第二期调研记录

核查日期：2026-10-23，Asia/Singapore。

用户最新决定：**液态玻璃暂不实现，留第二期**。本轮已停止兼容性网络核查、依赖引入和玻璃实现；未修改第一期普通材质。下面记录已核对的公开源码与文档、尚未解决的工程问题，供第二期继续。候选库没有在本项目完成构建、API28 设备验证或性能实测。

## 第二期目标与验收边界

用户要求可参考成熟社区实现，并覆盖 Android 9 / API28。完整目标包含真实背景采样、模糊、折射与边缘高光。应在首页导航、播放菜单、简介及选集等实际页面分别验证，而不是只在演示背景上展示一个透明容器。

这几个能力需要分别检查：

| 能力 | 实际处理 | 不能用作完成证据的替代效果 |
| --- | --- | --- |
| 背景采样 | 获取面板后方当前真实像素，随内容移动和视频变化更新 | 固定封面图、一次性的无关截图、纯色渐变 |
| 模糊 | 对相邻像素做卷积或近似滤波，削弱高频细节 | 增加半透明底色 |
| 折射 | 根据玻璃形状、厚度和边缘位置改变采样坐标，使背景出现可观察的位移 / 弯曲 | 只有模糊，或者仅画外边框 |
| 边缘高光 | 受形状和光照方向影响的 rim / specular 明暗变化 | 固定白色描边不能单独证明完整玻璃效果 |

CPU blur 只说明旧平台能够模糊图像。API28 还需要实际执行折射的像素坐标映射，并证明它处理的是正确的实时背景。API33+ AGSL 成功不能自动覆盖 API28。

## 已核查的候选

### BuildItCode / LiquidGlass

来源：[项目与 README](https://github.com/BuildItCode/LiquidGlass)、[主线版本目录](https://github.com/BuildItCode/LiquidGlass/blob/master/gradle/libs.versions.toml)、[v0.2.5 版本目录](https://github.com/BuildItCode/LiquidGlass/blob/v0.2.5/gradle/libs.versions.toml)、[构建配置](https://github.com/BuildItCode/LiquidGlass/blob/master/glass/build.gradle.kts)。以下为本轮实际读到的内容，`master` 后续可能变化。

| 项目 | 已核查结果 | 第二期仍需完成 |
| --- | --- | --- |
| 平台与处理路径 | README 说明 minSdk24；API33+ GPU / AGSL，API24–32 legacy CPU。源码的 `SoftwareBackdropCapture.drawGlass` 调用 `CpuBlurCache.glassRefraction`，包含实际 bitmap 处理，随后叠加 tint。 | API28 最终画面、取消 / 复用 / 错误回退及性能验证。 |
| CPU 模糊与折射 | `Shaders.kt` 有 `stackBlur`、`applyCpuGlassRefraction` 和折射映射缓存；并非只从 README 推断存在 CPU 路径。 | 以棋盘 / 网格 / 移动边缘验证真实位移与模糊，分别开关对照。 |
| 硬件图像读回 | 主线有 `HardwarePictureReader`：API29+ 复用 `HardwareRenderer` / `ImageReader`，失败时回退平台 picture snapshot；软件后端文档写 API28 可在 worker 读回录制的硬件 picture。 | API28 硬件图像与实际 TV 驱动兼容；不能把 API29 类的存在当作 API28 已验证。 |
| 发行版本 | README 推荐 JitPack `com.github.BuildItCode:LiquidGlass:0.2.5`，称 Git tag 为 `v0.2.5`。本轮读取到 master catalog `glass=0.8.0`，而 `v0.2.5` tag catalog 为 `0.2.3`；模块 publication 另定义 artifactId `glass`。 | 这些版本 / 坐标差异需通过实际 JitPack POM、AAR、构建日志与固定 commit 核对。本轮未完成发行包验证。 |
| 许可证 | README 标为 MIT。 | 本轮未取得独立完整 LICENSE / NOTICE 与最终包许可证元数据；二期接入前须核对适用版本、保留必要通知和来源。 |
| Compose 兼容 | 上游目录使用 Kotlin2.2.10、Compose BOM2026.02.01，声明按该 BOM 测试。本项目当前声明 Kotlin2.4.10、Compose1.8.2。 | 核对实际 API / ABI 与依赖解析，避免未经验证地连带升级整个 UI 栈。 |
| Native 依赖 | 主线构建包含 NDK27.1.12297006 / CMake3.22.1；README 称 AAR 带多个 ABI 的 blur 库，并有 JVM fallback。 | 最终发行 AAR 的 ABI、大小、加载失败回退与本项目打包验证。 |
| 成熟度 | 存在公开源码、测试与示例，可作为候选继续评估。 | 本轮未认定其发行稳定性或本项目适用性，README 功能声明不能代替设备实测。 |

处理源码：[SoftwareBackdropCapture.kt](https://github.com/BuildItCode/LiquidGlass/blob/master/glass/src/main/java/com/builditcode/glass/SoftwareBackdropCapture.kt)、[Shaders.kt](https://github.com/BuildItCode/LiquidGlass/blob/master/glass/src/main/java/com/builditcode/glass/Shaders.kt)、[HardwarePictureReader.kt](https://github.com/BuildItCode/LiquidGlass/blob/master/glass/src/main/java/com/builditcode/glass/HardwarePictureReader.kt)、[BackdropCapture.kt](https://github.com/BuildItCode/LiquidGlass/blob/master/glass/src/main/java/com/builditcode/glass/BackdropCapture.kt)。

### skydoves / Cloudy

来源：[官方 README](https://github.com/skydoves/Cloudy)、[官方文档](https://skydoves.github.io/Cloudy/)、[官方发布记录](https://github.com/skydoves/Cloudy/releases)。README 给出坐标 `com.github.skydoves:cloudy:1.0.0-alpha01`，项目采用 Apache-2.0；最终版本与包仍需接入时核对。

已核查的关键区别：Android31+ 可用 RenderEffect blur；Android30 及以下可显式启用 CPU blur，背景模糊默认可能使用 scrim。**Android33 以下的 liquid lens / shader 折射路径为 no-op**；开启旧版本 CPU blur 不会自动提供 API28 的液态折射。Cloudy 的旧平台模糊能力可以作为部分候选，不能单独记作完整满足本项目 API28 玻璃目标。

## 播放器背景采样仍未解决

BuildItCode 本轮核查到的 source modifier 记录 Compose `draw` 子树。源码中未核查到把播放器 `SurfaceView` 的真实视频帧接入该 capture 管线的公开 `PixelCopy` 接口。Compose 内容或硬件图片被正确捕获，不能证明独立视频 Surface 也被捕获。

第二期至少需要明确采样接口与所有权：由播放器侧提供实际 Surface、允许采样的区域和生命周期；按平台能力取得真实帧（API28 可评估 PixelCopy），再与 Compose 前景所需的背景组合，交给玻璃处理。还需处理取消、Surface 重建、暂停、旋转、黑边、HDR / 色彩空间、受保护内容、错误状态和 bitmap 回收。本轮没有实现或验证这条视频路径，也没有声称已解决。

## 后续验证顺序

1. 固定许可清晰、发行可取得的版本，记录源码 commit / AAR 校验值及依赖解析结果。
2. 在独立 API28 测试场景分别证明采样、blur、refraction 和高光，补动态更新、形状、跨窗 / 弹层与资源释放回归。
3. 接入真实播放器 Surface 采样后，验证菜单 / 简介 / 选集实际背景和相同视频状态，避免把普通 Compose 示例结果外推到视频。
4. 在目标 Android TV 测量帧时间、后台 worker、Java / native heap、bitmap 峰值、热稳定性与多面板并发，再决定分辨率、更新频率和失效策略。
5. 与 Cheers 同尺度截图及操作对照，记录视觉差异、能力降级和设备限制。

**本项目性能结论尚不存在。** 当前设备回归出现过的 OOM 属于已有第一期回归排查，发生时未引入本记录中的玻璃依赖或实现；不能归因于玻璃。字体资源复用与回归进程内存问题继续按其独立证据定位。
