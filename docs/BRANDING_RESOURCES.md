# BiliWave 品牌资源

2026-10-24；0.1.4 更新 Android TV banner 与首屏 banner。本文记录当前资源引用关系，构建和发布结果以对应验证记录为准。

## 品牌与安装标识

- 应用名：BiliWave；正式 applicationId：`io.github.mr5.biliwave`；debug：`io.github.mr5.biliwave.debug`。
- 内部 Kotlin namespace、类名与 `Theme.NewBV*` 保持原实现名称，不影响桌面名称和安装标识。
- 包名变化使其成为独立应用，不能覆盖旧 `io.github.mr5.bvatv`，旧应用数据不会自动继承。
- GitHub 私有仓库已更名为 `mr5/biliwave`，应用更新链接同步指向新名称；自动选包只接受新 `BiliWave_` 前缀及匹配的字体/buildType，排除旧包名附件。

## 素材与引用链

用户原始素材位于工作区根目录 `BiliWave_logo.svg`（1024×1024）和 `BiliWave_banner.svg`（1280×720）。仓库内副本为 `docs/assets/biliwave-logo.svg` / `biliwave-banner.svg`；PNG 导出供预览，`icon.svg` 也使用新 logo。保留 `#1296DB` 电视图案与白色播放符号；当前横幅背景为 `#FAFAFB`，BiliWave 字标使用 Syncopate Bold 700 并转为路径，无运行时字体依赖。桌面图标继续使用原有独立 logo。

| 场景 | 资源与处理 |
|---|---|
| 普通/圆形桌面图标 | Manifest → `mipmap/ic_launcher` / `ic_launcher_round` → v26 adaptive XML → `drawable/ic_launcher_foreground.xml` + `color/ic_launcher_background`。前景由 SVG path 原样转换，保持天线圆头、线宽和 202px 偏移；背景采用原图 `#FAFBFD`。五档密度 WebP 后备图同步导出。 |
| 启动页 / 首次 loading | `MainActivity.installSplashScreen()` → `Theme.NewBV.Splash` → `windowSplashScreenAnimatedIcon` → `drawable/ic_splash_icon.xml`。使用完整的横向 banner（电视图案与 BiliWave 字标），在 288dp、1280×1280 的 vector 画布内按 0.52 比例居中放置；保持系统启动图标安全区内的完整构图。 |
| Android TV 横幅 | Application / Activity 的 `android:banner` → `drawable/ic_banner.webp`；间接 mipmap 引用也指向同一图片。由当前 1280×720 SVG 导出 WebP，与首屏使用同一横幅构图。README 也展示此资源。 |
| 可见名称 | `string/app_name`、安装权限说明、日志网页和导出日志头、当前 README、CI artifact / Release 标题、APK 文件前缀均改为 BiliWave。 |
| 通用 loading / 空态 | 原 `LoadingTip` / `ListFooterTip` 使用进度控件与语义图标，无旧品牌图案。用户头像、视频封面、B 站登录二维码及操作图标保留其内容语义。 |

旧的 BV-ATV 导出图已移除。历史发布说明、旧构建记录及上游作者/许可证保留原名称，不改写历史。
