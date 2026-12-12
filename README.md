<div align="center">

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/assets/biliwave-banner-inverse.png"/>
  <img src="docs/assets/biliwave-banner.png" alt="BiliWave 横幅" width="480"/>
</picture>

# BiliWave

**面向电视与盒子的 Android TV 客户端**

[![Android 5.0+](https://img.shields.io/badge/Android-5.0%2B-informational?logo=android)](docs/qa/2026-12-12-android5/README.md)
[![License](https://img.shields.io/badge/license-MIT-blue)](./LICENSE)

**BiliWave 不支持在中国大陆地区内使用，如有相关使用需求请使用 [云视听小电视](https://app.bilibili.com)**

</div>

BiliWave 基于 [Frost819/newBV](https://github.com/Frost819/newBV) 与 [aaa1115910/bv](https://github.com/aaa1115910/bv)，使用 Jetpack Compose 开发，面向 Android 5.0+（API 21）电视与盒子，兼容触屏操作。界面与交互逐步按个人使用习惯调整。项目仓库为 [mr5/biliwave](https://github.com/mr5/biliwave)。

Android 5.0 和 5.1 对部分系统 AAC 软解码器提供兼容处理，播放器使用独立的 TLS 实现，点播连接失败时可按音视频轨道切换备用地址。详见[兼容性验证记录](docs/qa/2026-12-12-android5/README.md)。

## 主要功能

- 视频推荐、热门、动态、搜索、作者主页，以及历史、收藏、稍后再看等个人入口。
- 动态页展示接口返回的真实更新作者与红点，点击头像进入作者主页。
- Media3 视频播放，支持弹幕、字幕、连续播放、画质与编码选择；详情页与播放器内可浏览评论。
- 直播推荐、分区、关注与排行榜，以及直播播放和实时弹幕。
- 遥控器与触屏操作、深浅主题、缓存清理和本地诊断日志。
- BiliWave 专属启动图标、Android TV 横幅与首屏 banner；播放器进度条使用无外框样式。
- 动态、个人内容、直播关注与已购课程等需登录页面提供可直接操作的「登录」入口。

首次使用默认深色主题与「最高可用画质」；更新保留已保存的主题和画质选择。画质设置支持 4K 等档位；实际可用画质受视频源、账号权限及设备解码能力限制，选择 4K 不代表所有视频都能以 4K 播放。

## 手机网页遥控与输入

电视搜索键盘上下功能行的键盘图标可打开电视系统输入法。手机与电视连接同一局域网，在功能行打开「手机」，首次扫码或填写六位配对码。网页触控板支持滑动移动、轻点确认，也可展开方向键；支持返回、播放/暂停和菜单，并调节系统媒体音量及静音。只有电视搜索输入框获得焦点时，网页才显示顶部输入区并尝试自动聚焦；文字双向同步，提供清空、取消和搜索。取消会让电视输入框失焦并收起网页输入区，上下键也能离开电视输入框，确认直接搜索。

手机布局适配小屏与横屏，设备管理和帮助默认折叠。Safari 可能限制远程触发软件键盘，此时点一下已显示的输入框即可输入。固定音量的 HDMI 输出是否可调取决于设备音频设置。

固定网址为 `http://电视IP:8278/input`。可收藏，也可在 iPhone Safari 中选择「分享 → 添加到主屏幕」，以后直接进入；IP变化后需使用新地址。应用退后台时关闭遥控服务，回到前台后可恢复连接，不控制系统主页、电源或其他应用。

配对不按时间自动移除，最多保留10个浏览器，超额时淘汰最早配对；在「手机 → 管理配对」可查看型号/名称、配对时间和最后使用时间，并单独移除。网页允许自定义设备名称：Safari通常无法提供iPhone具体型号，Android也取决于浏览器提供的信息，不推测硬件型号。浏览器清理数据或iOS主屏幕使用独立存储时，可能需要首次重新填写配对码。局域网HTTP入口不提供离线遥控能力。

## 安装与更新

从 [GitHub Releases](https://github.com/mr5/biliwave/releases) 下载与设备匹配的正式包。所有新构建均使用系统字体。

| 系统 | 附件名称 |
| --- | --- |
| Android 5.0、5.1 | `BiliWave_*_release-android5-system-fonts.apk` |
| Android 6 及以上 | `BiliWave_*_release-system-fonts.apk` |

正式版进入首页后会自动检查 GitHub 最新稳定版，成功检查后 24 小时内不再自动查询。可在「设置 → 关于」关闭自动检查或随时手动检查。发现更高版本时，选择「下载并安装」后才会下载，最后由系统询问是否安装。Android 8 及以上可能需要先允许本应用安装未知应用，授权后返回重试。

0.1.10 及更早版本没有此自动检查功能，请先手动下载安装一次新版本。原 BiliWave 用户可用相同签名的系统字体包覆盖升级。Android 5 请选择带 `android5` 的后续兼容版，已发布的 0.1.10 要求 Android 6 及以上。

同一版本的各个 release APK 使用相同包名、版本码与签名，可以相互覆盖安装。正式包名为 `io.github.mr5.biliwave`，调试包名为 `io.github.mr5.biliwave.debug`，应用名称固定为 **BiliWave Debug**，与正式版并排安装，账号和设置独立。

同包覆盖升级会保留当前设置、账号、搜索历史与手机配对。数据格式迁移及保留规则见 [DATA_MIGRATIONS.md](docs/DATA_MIGRATIONS.md)；卸载或清除数据不属于覆盖升级。

旧 BV-ATV 使用不同包名，BiliWave 首次安装是独立应用，需要重新登录；不会自动继承旧应用数据。旧 `newBV_` / `BV-ATV_` 附件不属于当前包名，请勿混装。

## 本地构建

需要 JDK 17 与 Android SDK 36：

```sh
./gradlew :app:assembleStandardDebug :app:assembleLegacyDebug
```

该命令分别在 `app/build/outputs/apk/standard/debug/` 和 `app/build/outputs/apk/legacy/debug/` 生成主版和兼容版。签名发布、应用内更新与附件校验见 [RELEASING.md](RELEASING.md)；开发规范见 [AGENTS.md](AGENTS.md)。UI 与性能优化的基准口径、复现脚本和原始数据见 [性能基准记录](docs/performance/README.md)。

## 致谢

- [Frost819/newBV](https://github.com/Frost819/newBV) — 本项目的重构基础
- [aaa1115910/bv](https://github.com/aaa1115910/bv) — 原始 BV 项目
- [cat3399/blbl](https://github.com/cat3399/blbl) — 部分实现参考与移植
- [AkDanmaku](https://github.com/Frost819/AkDanmaku) — 弹幕渲染引擎

## License

[MIT](LICENSE) © aaa1115910, Frost819

仅 Android 5 兼容版包含的第三方音频扩展 [Jellyfin Media3 FFmpeg Decoder 1.8.0+1](https://central.sonatype.com/artifact/org.jellyfin.media3/media3-ffmpeg-decoder/1.8.0%2B1) 单独声明 GPL-3.0 许可，参见[上游源码与许可](https://github.com/jellyfin/jellyfin-androidx-media)。
