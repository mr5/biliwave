# BiliWave 发布与应用内更新

发布前先完成[许可和对应源码核验](LICENSING.md)，确认两种安装包的许可证、依赖来源和版本链接。

项目仓库为 [mr5/biliwave](https://github.com/mr5/biliwave)。CI 在 main 推送时生成调试包，构建产物保留 7 天。发布时使用签名正式包。两个平台均只构建系统字体版本。

| 设备 | Gradle 变体 | 系统字体 Release 附件 |
|---|---|---|
| Android 6 及以上 | `standardRelease` | `BiliWave_*_release-system-fonts.apk` |
| Android 5.0 / 5.1 | `legacyRelease` | `BiliWave_*_release-android5-system-fonts.apk` |

产物位于 `app/build/outputs/apk/<standard|legacy>/<debug|release>/`。CI 校验最低 API、两版的包名、版本与签名，并检查只有兼容版包含四个 ABI 的 Conscrypt 和 FFmpeg。主版保留原文件名，以兼容旧版更新器。

## 签名与发布

1. 在 GitHub Actions Secrets 中设置 `SIGNING_PROPERTIES` 和 `SIGN_KEY`，内容分别为 signing.properties 和同一签名 key.jks 的 Base64。将配置中的 releaseStoreFile 设为 key.jks。不要提交密钥、配置或本地构建目录。
2. 以完整 Git 历史构建，确认 `git rev-list --count HEAD` 严格大于上一版版本码。CI 通过 `NEWBV_VERSION_BASE` 使用标签去掉 v 后的版本号。本地默认值取自 `buildSrc/src/main/kotlin/AppConfiguration.kt`。系统升级依据版本码，须保留连续的提交历史及原签名。
3. 维护 `.github/release-notes/<tag>.md`，推送形如 `vX.Y.Z` 的标签。也可手动指定已有标签重试。CI 校验平台、附件名、签名、版本、兼容库、随包许可及字体资源，发布到当前仓库。已存在同名附件时只校验，不覆盖。
4. 在未登录状态下确认最新稳定版、两个安装包、对应标签源码、许可和依赖下载链接均可访问。已有 Release 只会补附件，不会重写正文，需核对其源码链接。应用默认从 `https://api.github.com/repos/mr5/biliwave/releases/latest` 读取，无需内置令牌。私有仓库、草稿、预发布和仅上传的 Actions 产物不能提供公开更新。独立发行的分支请设置 `-PupdateRepository=owner/repo` 并使用自己的持续签名。

## 流水线与附件

同一个提交通过快速检查后，主版、兼容版在两台运行器分别构建未签名 APK，同时在第三台运行器检查数据升级。三者全部通过后，独立签名任务才在临时目录读取密钥并调用 SDK apksigner。只有发布任务可以写入 Release。中间未签名产物保留 1 天，签名产物保留 7 天。

每次新发布包含两份 APK、两份 [CycloneDX 清单](SUPPLY_CHAIN.md) 和 `SHA256SUMS`。在下载目录运行 `sha256sum -c SHA256SUMS` 核对内容，使用 `gh attestation verify <文件> --repo mr5/biliwave` 核对构建来源。重试仅补传缺失文件，同名文件字节不同会停止，先核对实际发布内容与版本。

## 本地检查

使用 `./check release` 可在没有正式密钥时检查未签名产物。以下签名检查只适用于已配置本地发布签名的环境。

```sh
./gradlew :app:assembleStandardRelease :app:assembleLegacyRelease
python3 .github/scripts/verify_apk.py --platform standard --signed app/build/outputs/apk/standard/release/*-system-fonts.apk
python3 .github/scripts/verify_apk.py --platform legacy --signed --compare-apk app/build/outputs/apk/standard/release/*-system-fonts.apk app/build/outputs/apk/legacy/release/*-system-fonts.apk
```

## 更新策略

正式版在主界面停留 3 秒后检查，成功后 24 小时内不重复提示。可在关于页关闭自动检查，手动检查不受间隔限制。调试版不自动检查，也不会接收正式包。

更新器按仓库、标签、设备系统和构建类型筛选已上传附件，再比较版本码。用户同意后流式下载，核对长度、可用的 SHA-256、包名、实际版本码和当前签名。校验通过后提交 Android 系统安装会话，用户可拒绝。不能自动从旧包名或其他签名迁移。首次启用更新器需要手动安装一个带此功能的版本。

每次发布前复核历史发布的附件、签名文件和敏感配置。已有标签下的旧构建流程保留当时的行为，请勿重跑用于生成当前公开版本。

## 旧系统的更新下载验证

检查版本使用 api.github.com，实际附件经 github.com 跳转到 release-assets.githubusercontent.com。旧设备可能能检查版本却无法验证下载域名的证书链。API 21–25 的更新客户端在系统缺少 ISRG Root X1 时补入[官方根证书](https://letsencrypt.org/certs/isrgrootx1.pem)，保留已有信任根和主机名校验。资源位于 `player/src/main/resources/biliwave/isrgrootx1.pem`，指纹由 `OkHttpUtilTest` 校验。API 26 及以上保持系统默认配置。

在安装了调试包和对应插桩包的模拟器上，可显式运行联网测试。此项使用公开稳定版的主版附件验证下载、长度与可用的 SHA-256，结束后删除文件，不安装。Android 5 的实际更新选择仍只允许兼容版。

```sh
adb shell am instrument -w -e publicReleaseDownload yes \
  -e class dev.frost819.newbv.app.update.UpdateDeviceTest#publicReleaseDownload \
  io.github.mr5.biliwave.debug.test/dev.frost819.newbv.app.CustomTestRunner
```
