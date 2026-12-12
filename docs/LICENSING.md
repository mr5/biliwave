# 许可与对应源码核验

这份清单供维护者发布前核对，记录了当前选择和待确认事项。它不能替代对具体移植代码的授权审查。

## 源码与安装包

- 根目录 [LICENSE](../LICENSE) 沿用 MIT，保留 BV、newBV 和 BiliWave 贡献者的版权声明。独立使用这些 MIT 源文件时，保留版权与许可文本。另有许可的文件仍适用各自条款。
- 主版使用 `standard` 构建。它不依赖 Jellyfin 的音频扩展，不因另一个变体的依赖而自动更改许可。
- 兼容版使用 `legacy` 构建。[依赖声明](../player/build.gradle.kts)和[渲染器](../player/src/legacy/kotlin/dev/frost819/newbv/player/impl/exo/AudioRenderersFactory.kt)表明它直接打包并调用 [Jellyfin Media3 FFmpeg Decoder 1.8.0+1](https://central.sonatype.com/artifact/org.jellyfin.media3/media3-ffmpeg-decoder/1.8.0%2B1)。按组合程序处理，兼容版整体按 GPLv3 分发，保留各组件原许可。应同时提供许可、版权声明、对应源码及构建所需脚本。[GPLv3 第 1、5 和 6 条](../app/src/legacy/assets/licenses/GPL-3.0.txt)分别涉及对应源码、组合程序和非源码分发。
- 如希望以后两种安装包均不集成 GPL 组件，可以换用具有明确兼容许可的解码实现。替换前先在 Android 5.0、5.1 复测 AAC 软解、硬解、直播和低内存场景。不能仅凭 FFmpeg 的通用项目许可推断某个预编译扩展的许可。

## 获取同版源码

1. 在[发布页](https://github.com/mr5/biliwave/releases)找到安装版本的标签。发布正文中的「本版源代码」指向该标签，包含应用、Gradle 配置、版本目录和工作流。克隆完整仓库后检出该标签，按[开发指南](DEVELOPMENT.md)构建。复现发布变体见[发布指南](RELEASING.md)。自行签名时使用自己的密钥。
2. Jellyfin 扩展的[上游提交](https://github.com/jellyfin/jellyfin-androidx-media/tree/84ef4b7201a9e1edfc699c31acbc505511a4af1f)包含构建脚本和两个子模块指针。普通源码 ZIP 不自动包含子模块内容。可按下方步骤取回对应源码。
3. 上游的 [build.sh](https://github.com/jellyfin/jellyfin-androidx-media/blob/84ef4b7201a9e1edfc699c31acbc505511a4af1f/build.sh) 使用 Linux、NDK 26.1.10909125、最低 API 21 和指定的音频解码器列表。复现原生编译和打包时一并参照[对应发布工作流](https://github.com/jellyfin/jellyfin-androidx-media/blob/84ef4b7201a9e1edfc699c31acbc505511a4af1f/.github/workflows/extension-publish.yaml)。

```sh
git clone https://github.com/jellyfin/jellyfin-androidx-media.git
cd jellyfin-androidx-media
git checkout 84ef4b7201a9e1edfc699c31acbc505511a4af1f
git submodule update --init --recursive
git submodule status
```

核对 [AndroidX Media](https://github.com/androidx/media/tree/b7bbc6e2bc3e45ff3ed99884c114c50f03bba5c9) 与 [FFmpeg](https://github.com/FFmpeg/FFmpeg/tree/d388c347d41e4eb516dec05910551c5461e65615) 的提交。若上游 FFmpeg 地址不可访问，可在该克隆中将 `submodule.ffmpeg.url` 设为 `https://github.com/FFmpeg/FFmpeg.git` 后重试。保留相同的提交号。

## 发布前的人工核对

- **历史移植授权待核实**。[早期说明](https://github.com/mr5/biliwave/commit/571af5dd9f537484bfd8137121dab0aba47957b2)提到 blbl 的弹幕分段加载，[直播修复记录](https://github.com/mr5/biliwave/commit/4d0b4bd02a19ce95d282789f94531fe42f3b3272)提到直播恢复策略。本次在 [blbl](https://github.com/cat3399/blbl) 的默认分支未找到明确的项目许可证。核对引入时的文件、版本及授权记录，区分参考行为与复制实现。对确实复制且授权不明的部分，取得授权或独立实现后再分发。修改根许可证无法补足这一点。
  - 弹幕分段可从[引入记录](https://github.com/mr5/biliwave/commit/4be74826e658bb1b8c60605a37685bb851f461c8)和 `DanmakuViewModel.kt` 开始。
  - 直播重点核对 `ExoMediaPlayer.kt` 的 `tryRecoverBehindLiveWindow` 和 `LiveDataWebSocket.kt`。视频接口策略的参考记录见 `VideoPlayRepository.kt` 和 `PlayerViewModel.kt`。注释中的“参考”本身不能证明发生了复制。
- 对照 [第三方说明](../THIRD_PARTY_NOTICES.md) 和两个变体的依赖树，检查新增库、原生二进制、字体、图标、测试视频和品牌素材的授权。引入新版本时同步核对和更新许可、源码地址与构建脚本。
- 在未登录状态验证每个安装包旁的对应源码可以获取。维护发布版本的源码副本，包含确切版本的子模块、修改及构建脚本。上游失效或无法保证持续可用时，在发布处提供可下载的完整副本并更新链接。核验失败时暂缓分发相关安装包。
- `.github/scripts/verify_apk.py` 会检查随包许可与当前源码是否一致，无法据此判定完整的授权链。发布前还需在干净环境检查构建与下载。

```sh
./gradlew :app:dependencies --configuration standardReleaseRuntimeClasspath
./gradlew :app:dependencies --configuration legacyReleaseRuntimeClasspath
```
