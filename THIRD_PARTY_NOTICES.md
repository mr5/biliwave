# BiliWave 的来源与许可

BiliWave 由社区维护，与哔哩哔哩官方没有隶属关系。项目沿用 [MIT 许可证](LICENSE)，保留原作者的版权声明。第三方代码、字体、图标及库各自的许可仍然有效。项目许可不授予视频、封面、商标或平台服务的使用权。

## 源码和随包资源

| 项目 | 使用位置与说明 |
| --- | --- |
| [BV](https://github.com/aaa1115910/bv) 和 [newBV](https://github.com/Frost819/newBV) | 本项目基于两者继续开发。原 MIT 版权声明保存在根目录 `LICENSE`。 |
| [AkDanmaku](https://github.com/KwaiAppTeam/AkDanmaku) | 通过 [Frost819 的分支](https://github.com/Frost819/AkDanmaku) 引入并修改。详见[改动说明](danmaku-engine/README.md)和[许可](danmaku-engine/LICENSE)，其中包括 libGDX 的 Apache 2.0 文本。 |
| [blbl](https://github.com/cat3399/blbl) | 上游开发记录提到弹幕分段加载和直播恢复策略。尚未确认历史移植部分的授权范围，不能据此推定为 MIT。见[核验记录](docs/LICENSING.md)。 |
| [mdui 2.1.4](https://github.com/zdhxiong/mdui/tree/v2.1.4/packages/mdui) | 日志网页的界面组件。保留原作者的 [MIT 声明](app/src/main/assets/licenses/mdui.txt)。 |
| [Material Icons Round](https://github.com/google/material-design-icons) | 日志网页图标字体，按 [Apache 2.0](app/src/main/assets/licenses/Apache-2.0.txt) 提供。 |
| [ISRG Root X1](https://letsencrypt.org/certificates/) | 用于旧系统更新下载的公开根证书。 |
| [Conscrypt 2.9.0](https://github.com/google/conscrypt/tree/2.9.0) | 仅 Android 5 兼容版使用的网络组件，详见[上游许可及第三方声明](app/src/legacy/assets/licenses/Conscrypt.txt)。 |

## Android 5 兼容版

文件名以 `-android5.apk` 结尾的安装包还集成了 [Jellyfin Media3 FFmpeg Decoder 1.8.0+1](https://github.com/jellyfin/jellyfin-androidx-media/tree/84ef4b7201a9e1edfc699c31acbc505511a4af1f)。该组件声明采用 GPL 第 3 版。兼容版组合程序按 [GPLv3](app/src/legacy/assets/licenses/GPL-3.0.txt) 分发，可按其条款修改和再分发，不提供担保。Android 6 及以上的主版不包含这个解码器。

请从 [BiliWave 发布页](https://github.com/mr5/biliwave/releases) 选择与安装版本一致的标签，获取该版本的源代码、构建说明及依赖来源。兼容版的额外源码包括 [AndroidX Media](https://github.com/androidx/media/tree/b7bbc6e2bc3e45ff3ed99884c114c50f03bba5c9)、[FFmpeg](https://github.com/FFmpeg/FFmpeg/tree/d388c347d41e4eb516dec05910551c5461e65615) 和 [Jellyfin 构建脚本](https://github.com/jellyfin/jellyfin-androidx-media/blob/84ef4b7201a9e1edfc699c31acbc505511a4af1f/build.sh)。

## 在安装包中查找

两种 APK 的 `assets/licenses/` 均有本说明、`BiliWave.txt`、`AkDanmaku.txt`、`mdui.txt` 和 `Apache-2.0.txt`。兼容版另附 `GPL-3.0.txt` 和 `Conscrypt.txt`。以上列出直接引入的主要来源，完整的构建依赖以该标签的 Gradle 配置和解析结果为准。
