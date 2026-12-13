# 从源码运行 BiliWave

只想安装电视版时，直接看[使用指南](GUIDE.md)。

## 第一次构建

安装 Git、JDK 17、Android SDK Platform 36、Build Tools 36.0.0 和 Platform Tools。将 SDK 的 `platform-tools` 加入 PATH，设置 `ANDROID_HOME`，或在仓库根目录的 `local.properties` 写入本机 `sdk.dir`。普通调试不需要账号凭证、私有字体或发布签名。

```sh
git clone https://github.com/mr5/biliwave.git
cd biliwave
./gradlew :app:assembleStandardDebug
```

Windows 使用 `gradlew.bat`。首次构建需要联网下载 Gradle 和依赖。构建代理只在本机配置，不写入仓库。需要复现某次发布时，先用 `git checkout` 切到对应标签，保留完整历史。只用 GitHub 下载的源码压缩包可能得到不同的版本信息。

| 设备 | 调试构建任务 | 产物目录 |
| --- | --- | --- |
| Android 6 及以上 | `:app:assembleStandardDebug` | `app/build/outputs/apk/standard/debug/` |
| Android 5.0、5.1 | `:app:assembleLegacyDebug` | `app/build/outputs/apk/legacy/debug/` |

用 Android Studio 选择对应的 Build Variant 并运行，或用 `adb devices` 确认设备，再执行 `adb -s 设备序列号 install -r 安装包路径`。每次构建的文件名可能不同，请选择刚生成的 APK。

调试版显示为 BiliWave Debug，包名 `io.github.mr5.biliwave.debug`。正式版为 `io.github.mr5.biliwave`。二者账号和设置隔离。调试版不会自动安装正式包。发布签名、版本码和更新源见[发布指南](RELEASING.md)。

## 从哪里改起

| 目录 | 负责内容 |
| --- | --- |
| `app` | 电视界面、导航、播放控制、遥控服务、应用更新 |
| `player` | 播放、音视频轨道和网络。优先把旧系统特例放在 `src/legacy`，主版实现放在 `src/standard` |
| `core`、`data` | 主题、焦点、日志、账号、数据库和偏好 |
| `bili-api`、`bili-api-grpc`、`bili-subtitle` | 接口与字幕 |
| `danmaku`、`danmaku-engine` | 弹幕组件与渲染 |
| `tools/remote-input-web` | [手机网页](../tools/remote-input-web/README.md)的 TypeScript 源码。构建网页需要 Node.js 和 pnpm |

模块内部沿用上游的 Kotlin 包路径。历史文档提到的 `bv/` 和接口参考资料是可选的本地对照材料，构建无需这些目录。

## 跨模块行为

### 数据流与接口

- 界面发事件并随生命周期收集状态。ViewModel 按业务职责管理状态，数据读写经 Repository 统一处理。必须在页面恢复后仍可见的结果放进状态，避免一次性事件丢失。协程随所属生命周期取消，阻塞工作移出主线程。
- 各数据源独立处理加载、失败和刷新。页面请求默认 10 秒超时，超时或失败后结束加载，刷新清除对应错误。只处理本次请求自己的超时，继续向上传播外部取消。
- 新增或迁移接口时先核对现有实现和上游 BV，再对照接口文档。仍有歧义的 Web 请求只在获授权的会话中验证。记录用途、鉴权、字段语义和依据，样例先脱敏。保持签名、UA、设备标识和登录态与端点匹配，显式映射偏好与接口枚举。
- 覆盖未登录、请求错误、验证挑战和缺字段响应。即使返回成功码，也要区分验证挑战与有效播放数据。切换账号时避免短暂显示前一账号的信息。

### 播放与弹幕回归

- 验证从视频卡片直接播放和先看详情再播放两条路径。播放器打开详情后，逐级返回应能继续原来的播放。再选视频播放时，返回栈只保留一个播放器。
- 覆盖缺失分 P 标识、跨分 P 续播、快速切集和加载失败。只恢复当前分 P 的进度，不能串用旧流、音轨、字幕、弹幕或迟到的响应，失败后不得一直转圈。
- 暂停、缓冲、跳转、续播和循环后，弹幕仍应与视频同步。验证跨段加载和切集清空。改动收编的引擎时遵循[上游同步约定](../danmaku-engine/README.md)。
- 直播检查窗口过期恢复、弹幕认证失败、断线重连和同帧多包。认证成功后才发心跳，避免重连时反复请求令牌。记录系统版本、片源和复现步骤，分别核对 [Android 5](qa/2026-12-12-android5/README.md) 与 [Android 6](qa/2026-12-12-android6/README.md) 的兼容性。

## 按改动选择验证

从最小相关检查开始。纯文档核对内容和链接，涉及共享逻辑时确认两种变体都能编译。除手机网页外，在仓库根目录运行下列命令。

| 改动 | 验证示例 |
| --- | --- |
| Kotlin | `./gradlew :app:ktlintCheck :app:detekt`，将 `:app` 换成受影响模块 |
| 应用逻辑 | `./gradlew :app:testStandardDebugUnitTest --tests '*.UpdateCheckTest'`，兼容版用 `:app:testLegacyDebugUnitTest` |
| 接口逻辑 | `./gradlew :bili-api:test --tests '*.VideoPlayRepositoryUnitTest'` |
| 电视交互 | 提交前运行 `python3 scripts/audit_ui_components.py --check`，在设备或模拟器上运行相关插桩测试，验证方向键、确认、返回与焦点恢复 |
| 组件审计脚本 | `python3 -m unittest discover -s scripts -p 'test_audit_ui_components.py'` |
| 发布工具 | `python3 -m unittest discover -s .github/scripts -p 'test_*.py'` |
| 持久化与备份 | 按[迁移规范](DATA_MIGRATIONS.md#验证与发布)验证升级及失败恢复 |
| 手机网页 | 在[网页源码目录](../tools/remote-input-web/README.md)用 pnpm 检查、测试并同步打包资源 |

插桩测试按设备选择 `:app:connectedStandardDebugAndroidTest` 或 `:app:connectedLegacyDebugAndroidTest`，用 `-Pandroid.testInstrumentationRunnerArguments.class=完整测试类名` 限定范围。模拟器回归可用 `scripts/check_system_ime.py` 和 `scripts/run_app_remote_regression.py`，参数见 `--help`。

### 静态检查

[ktlint 配置](../.editorconfig)管理格式与命名，[detekt 配置](../config/detekt.yml)在默认规则上检查代码质量。模块内的 `config/{ktlint,detekt}/baseline.xml` 只记录存量问题。修复后删除对应条目，避免为通过检查而扩大基线。调整规则时运行 `./gradlew ktlintCheck detekt`，核对 Android、JVM 和收编源码的报告。

### 测试边界

- 公开行为覆盖正常和失败路径，测试相互独立。单元测试用虚构数据，隔离网络和持久化状态。协程测试控制调度器，持续任务用有界虚拟时间并在结束时取消。
- 真实接口测试单独放在 `bili-api/src/integrationTest`。按 [local.properties.template](../local.properties.template) 在本机配置专用测试账号，确认用例副作用后用 `./gradlew :bili-api:integrationTest --tests '完整测试名'` 定向执行。默认测试和 CI 不使用真实账号。
- 新增代码的覆盖率目标默认为 80%（含播放器、弹幕和 ViewModel），接口和字幕模块为 90%，数据层为 85%，UI 关键交互为 60%。低于目标时在 PR 说明原因。执行 `./gradlew jacocoAggregatedReport jacocoLegacyAggregatedReport` 自动运行对应单测并分别生成主版和兼容版报告，共享模块只运行一次。聚合报告排除了部分 UI 和平台实现，需单独说明插桩覆盖情况。覆盖率目标用于评审，CI 不自动判定达标。
