# BiliWave 品牌资源

2026-10-24；0.1.5 修正品牌资源密度、透明度与首屏配色。本文记录当前资源引用关系，构建和发布结果以对应验证记录为准。

## 品牌与安装标识

- 应用名：BiliWave；正式 applicationId：`io.github.mr5.biliwave`；debug：`io.github.mr5.biliwave.debug`。
- 内部 Kotlin namespace、类名与 `Theme.NewBV*` 保持原实现名称，不影响桌面名称和安装标识。
- 包名变化使其成为独立应用，不能覆盖旧 `io.github.mr5.bvatv`，旧应用数据不会自动继承。
- GitHub 私有仓库已更名为 `mr5/biliwave`，应用更新链接同步指向新名称；自动选包只接受新 `BiliWave_` 前缀及匹配的字体/buildType，排除旧包名附件。

## 素材与引用链

用户原始素材位于工作区根目录 `BiliWave_logo.svg`（1024×1024）和 `BiliWave_banner.svg`（1280×720）。仓库内副本为 `docs/assets/biliwave-logo.svg` / `biliwave-banner.svg`；PNG 导出供预览，`icon.svg` 也使用新 logo。保留 `#1296DB` 电视图案与白色播放符号；SVG 原图均保留透明背景；桌面横幅按用户指定合成 `#FAFAFB` 白底，普通字标为深色，首屏使用 `BiliWave_banner_inverse.svg` 浅色字标，BiliWave 字标使用 Syncopate Bold 700 并转为路径，无运行时字体依赖。桌面图标继续使用原有独立 logo。

| 场景 | 资源与处理 |
|---|---|
| 普通/圆形桌面图标 | Manifest → `mipmap/ic_launcher` / `ic_launcher_round` → v26 XML 直接引用 `drawable/ic_launcher_foreground.xml`，不经 AdaptiveIconDrawable 合成。前景由 SVG path 原样转换，保持天线圆头、线宽和 202px 偏移；矢量本体及后备图保持透明。移除 adaptive 包装，因为 Android 框架会先在图层画布填黑再合成背景，透明 background 仍会得到黑色底板（[AOSP 源码](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/master/graphics/java/android/graphics/drawable/AdaptiveIconDrawable.java)）。TV 五档后备图尺寸为 80/120/160/240/320px，原 SVG 四倍采样后以 Lanczos3 缩小，避免将手机尺寸图标放大。 |
| 启动页 / 首次 loading | `MainActivity.installSplashScreen()` → `Theme.NewBV.Splash` → `windowSplashScreenAnimatedIcon` → `drawable/ic_splash_icon.xml`。使用透明的 inverse 横幅（电视图案与浅色 BiliWave 字标），叠在原有黑色启动背景上，在 288dp、1280×1280 的 vector 画布内按 0.52 比例居中放置；保持系统启动图标安全区内的完整构图。 |
| Android TV 横幅 | Application / Activity 的 `android:banner` → 五档 `drawable-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_banner.webp`，分别为 160×90、240×135、320×180、480×270、640×360px，统一 160×90dp。使用普通版白底黑字，固定配色；原 SVG 四倍采样后用 Lanczos3 缩小并无损导出。移除未使用的方形 adaptive banner 包装，避免误引用裁切。 |
| 可见名称 | `string/app_name`、安装权限说明、日志网页和导出日志头、当前 README、CI artifact / Release 标题、APK 文件前缀均改为 BiliWave。 |
| 通用 loading / 空态 | 原 `LoadingTip` / `ListFooterTip` 使用进度控件与语义图标，无旧品牌图案。用户头像、视频封面、B 站登录二维码及操作图标保留其内容语义。 |

旧的 BV-ATV 导出图已移除。历史发布说明、旧构建记录及上游作者/许可证保留原名称，不改写历史。

## 清晰度验证边界

已连接 BRAVIA 4K UR2 的 Android 界面报告 1920×1080、320dpi，桌面由 `com.gathin.tvhome` 提供。面板名称含 4K 不代表 Android 桌面按 4K 绘制；设备最终缩放与启动器缓存会影响实际观感。首屏是系统 SplashScreen 的矢量图标槽位，完整 banner 的字标显示较小；资源抗锯齿修正不能保证消除系统放大后的所有台阶。

横幅和 logo 均以用户最新版路径为准，未重画图形。桌面固定普通白底黑字，深色首屏固定透明 inverse；不跟随系统夜间模式。
