# BiliWave 0.1.3 私用预览版

基于 newBV / BV，最低 Android 9。本版延续 0.1.2 的播放、评论、直播与设置功能，主要更新动态作者入口和 BiliWave 品牌。

- 动态页新增真实更新作者列表与红点，只展示接口返回的有更新作者；点击头像进入作者主页，返回可恢复焦点。
- 应用名更新为 BiliWave，替换启动图标与 Android TV 横幅，并整理 README 和安装说明。
- 正式包名改为 `io.github.mr5.biliwave`，调试包名为 `io.github.mr5.biliwave.debug`。

## 下载安装

从私有仓库 [mr5/biliwave 的 Releases](https://github.com/mr5/biliwave/releases) 下载，需要有仓库访问权限的 GitHub 账号。只选 `BiliWave_` 前缀、`release` 类型的 APK，排除旧 `newBV_` / `BV-ATV_` 附件及旧包名 `io.github.mr5.bvatv`。

- `-system-fonts.apk`：CI 构建，系统字体，不包含苹果字体。
- `-apple-fonts.apk`：macOS 本机使用已有苹果字体资产构建。

同一版本的两种 release APK 使用相同包名、版本码与签名，可以相互覆盖安装。旧 BV-ATV 与本版包名不同，首次安装需要重新登录，不会自动继承旧应用数据。

## 已知事项

- 部分作者主页头图仍有缺失，后续继续完善。
- 液态玻璃效果延后第二期。
- 最高可用画质与 4K 等档位受视频源、账号权限及设备解码能力限制。
- 本版为个人自用预览，真机兼容性仍需持续验证。
