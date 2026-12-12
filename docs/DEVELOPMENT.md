# 从源码运行 BiliWave

只想安装电视版时，直接看[使用指南](GUIDE.md)。

## 第一次构建

安装 Git、JDK 17、Android SDK Platform 36、Build Tools 36.0.0 和 Platform Tools。将 SDK 的 `platform-tools` 加入 PATH，设置 `ANDROID_HOME`，或在仓库根目录的 `local.properties` 写入本机 `sdk.dir`。普通调试不需要账号凭证、私有字体或发布签名。

```sh
git clone https://github.com/mr5/biliwave.git
cd biliwave
./gradlew :app:assembleStandardDebug
```

Windows 使用 `gradlew.bat`。首次构建需要联网下载 Gradle 和依赖。需要复现某次发布时，先用 `git checkout` 切到对应标签，保留完整历史。只用 GitHub 下载的源码压缩包可能得到不同的版本信息。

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

## 按改动选择验证

在仓库根目录运行相关命令即可。以下示例分别检查图标、应用更新、UI 组件与发布工具。

```sh
./gradlew :app:testStandardDebugUnitTest --tests '*.TvIconsTest'
./gradlew :app:testStandardDebugUnitTest --tests '*.UpdateCheckTest'
python3 scripts/audit_ui_components.py --check
python3 -m unittest discover -s scripts -p 'test_audit_ui_components.py'
python3 -m unittest discover -s .github/scripts -p 'test_*.py'
```

修改共用逻辑时，确认两种构建都能编译。涉及播放时记录系统版本、片源与复现步骤，必要时对照[兼容性记录](qa/2026-12-12-android5/README.md)。涉及电视交互时，用方向键验证进入、返回及焦点恢复。模拟器回归脚本 `scripts/check_system_ime.py` 和 `scripts/run_app_remote_regression.py` 可通过 `--adb` 指定工具路径，参数见 `--help`。

部分联网测试需要单独配置测试账号。请参考 [local.properties.template](../local.properties.template)，只在本机填写实际需要的字段。不要把登录态、签名、日志原文或调试 APK 放进提交。
