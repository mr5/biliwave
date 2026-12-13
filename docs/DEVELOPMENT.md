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

封面回归用 `VideoCoverDeviceTest`，传入 `testCovers=true`。测试关闭图片缓存，用同一张推荐图的 HTTP 和 HTTPS 地址验证解码。旧系统还需检查 TLS 兼容性，不能通过放开明文流量修复图片。

### 播放与弹幕回归

- 验证从视频卡片直接播放和先看详情再播放两条路径。播放器打开详情后，逐级返回应能继续原来的播放。再选视频播放时，返回栈只保留一个播放器。
- 覆盖缺失分 P 标识、跨分 P 续播、快速切集和加载失败。只恢复当前分 P 的进度，不能串用旧流、音轨、字幕、弹幕或迟到的响应，失败后不得一直转圈。
- 暂停、缓冲、跳转、续播和循环后，弹幕仍应与视频同步。验证跨段加载和切集清空。改动收编的引擎时遵循[上游同步约定](../danmaku-engine/README.md)。
- 直播检查窗口过期恢复、弹幕认证失败、断线重连和同帧多包。认证成功后才发心跳，避免重连时反复请求令牌。记录系统版本、片源和复现步骤，分别核对 [Android 5](qa/2026-12-12-android5/README.md) 与 [Android 6](qa/2026-12-12-android6/README.md) 的兼容性。

### 影视播放接口

2026-12-13 对照 B 站桌面播放器的《加菲猫 2》原版与《欢迎来龙餐馆》。Web 影视以分集 `ep_id` 请求 `/ogv/player/playview`，复用 WBI、设备标识与当前登录态。只有接口不兼容（`-400`、`-404`）才尝试旧影视接口。不要将登录失效、风控、付费或授权失败当作线路故障重试。

- `arc.is_drm` 是影片标记。先区分 `video_info.is_preview` 和实际返回的轨道，会员电影也能下发不加密的试看 MP4。
- 正片的 `drm_type=widevine` 对应 `drm_tech_type=2`。分别传递每条音视频轨道的 `widevine_pssh`，由 [Media3 和系统 DRM](https://developer.android.com/media/media3/exoplayer/drm) 申请在线许可。切换清晰度要更新轨道，切换 CDN 要保留原轨道的初始化信息。
- App 影视请求按设备实测能力填写 `security_level`。设备证书与影片许可分开处理，见[Android 影视实测记录](qa/2026-12-13-ogv-drm/README.md)。
- 访客检查用 `./gradlew :bili-api:integrationTest --tests '*.OgvGuestPlaybackTest'`。真机先确认调试版有对应权益且设备空闲。安装调试版和测试 APK 后，单独运行 `OgvPlaybackDeviceTest`，通过 `ogvApi` 选择 `app`、`web`（默认）或 `auto`（App 首选，允许线路连接失败后改用 Web），传入 `ogvEpisode` 和期望的 `ogvMode`（`widevine`、`clear` 或 `preview`）。测试静音等待首帧，不上报进度。切勿导出原始请求头、播放地址或授权正文。

设备认证顺序由[播放设置](GUIDE.md#widevine-设备认证)决定。仅对 Google 标准设备认证路径生效。网络异常、非成功 HTTP 状态、空响应等可触发下一地址。响应交给系统后，系统拒绝签发结果不会再触发地址切换。

设备认证失败时，先根据 `OgvPlaybackDeviceTest` 报告的 DNS、TCP、TLS 或 HTTP 阶段检查网络。系统设备认证成功后才会申请影片许可。仅取到正片轨道、播放试看或在浏览器播放成功，都不能替代电视端受保护正片的首帧验证。

## 统一检查入口

在根目录运行 `./check --help`。需要 Python 3.12+、JDK 17，手机网页使用 [Node 版本](../.nvmrc) 和 [pnpm 版本](../tools/remote-input-web/package.json)。Windows 可在 Git Bash 中运行。首次检出建议执行以下命令。

```sh
./check doctor
./check install-hooks
```

| 命令 | 适用场景 |
| --- | --- |
| `./check fast` | 脚本、UI 组件、模块依赖和导入边界、基线、禁用用例及覆盖排除项 |
| `./check push --base origin/main` | 按已提交的变更选择检查并扫描新增提交，替换为实际远端主分支 |
| `./check web` | 手机网页类型、测试和打包资源一致性 |
| `./check lint` | Kotlin 与 Android [静态分析](STATIC_ANALYSIS.md) |
| `./check coverage --base main` | 两版 JVM 测试和[增量覆盖率](COVERAGE.md) |
| `./check supply` | 两版[依赖许可与 SBOM](SUPPLY_CHAIN.md) |
| `./check full` | 合并以上快速、网页、静态、覆盖和依赖检查，不触发设备或 APK 打包 |
| `./check build` | 构建两版调试 APK，可加 `--platform standard` 或 `--platform legacy` |
| `./check upgrade` | 设置、数据库、配对、备份及更新回归子集 |
| `ANDROID_SERIAL=emulator-5554 ./check smoke --platform standard` | 已启动的模拟器上验证焦点、字幕与删除账号弹窗。Android 5 选择 `legacy` |
| `./check mutation` | 在临时 HEAD 快照翻转迁移、账号和连播判断，验证相应用例确实捕获错误 |
| `./check release` | 本机验证两版未签名 R8 构建及 SBOM，可加 `--platform legacy` 或 `--platform standard` |

### 推送与 CI

- Hook 只对当前仓库设置 `core.hooksPath`，保留已有自定义配置。若已使用其他钩子，由原有入口调用 `.githooks/pre-push` 并转交参数和标准输入。取消本次安装用 `git config --local --unset core.hooksPath`。
- 推送需检出目标提交并保持工作区干净。已有分支与远端旧提交取共同祖先，新分支优先使用对应远端的 main，再回退本地 main。删除引用无需构建。快速检查和 Gitleaks 检查默认运行。纯文档跳过 Gradle，网页变更检查打包资源，Android 源码触发静态分析和两版 JVM 测试，构建配置变更还会核对依赖。
- Linux x64 和 Apple Silicon 首次扫描下载固定版本 Gitleaks，校验后缓存在 Git 目录。其他平台预装 `gitleaks`。依赖完整时可设 `GRADLE_OFFLINE=1`。本地有明确增量覆盖例外时用 `COVERAGE_EXCEPTIONS` 指向[逐模块说明文件](COVERAGE.md)。
- PR 默认扫描新提交、执行快速检查和手机网页测试。依赖变更追加两版清单。需要独立复核时添加 `full-qa` 标签，或手动触发 Full QA。每周日新加坡时间 04:33 计划执行两版覆盖率、静态检查、基线重生成对比、依赖审查、模拟器冒烟与未签名构建。PR 标签模式跳过 R8。报告保留 7 天。
- 本地钩子可被绕过，远端发布始终单独执行[发布验证](RELEASING.md)。请勿在同一工作目录并发运行写入相同报告的 Gradle 命令。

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

格式和命名由 [ktlint](../.editorconfig) 维护，复杂度和异常处理由 [detekt](../config/detekt.yml) 检查。新增警告、过期基线和专用命令见[静态分析](STATIC_ANALYSIS.md)。

### 测试边界

- 公开行为覆盖正常和失败路径，测试相互独立。单元测试用虚构数据，隔离网络和持久化状态。协程测试控制调度器，持续任务用有界虚拟时间并在结束时取消。
- 真实接口测试单独放在 `bili-api/src/integrationTest`。按 [local.properties.template](../local.properties.template) 在本机配置专用测试账号，确认用例副作用后用 `./gradlew :bili-api:integrationTest --tests '完整测试名'` 定向执行。默认测试和 CI 不使用真实账号。
- 新增代码的行覆盖率按[模块目标](COVERAGE.md)检查。JVM 报告排除了部分 UI 和平台实现，关键交互需另附设备验收结果。
