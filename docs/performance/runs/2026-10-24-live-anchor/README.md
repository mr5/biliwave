# 直播弹幕浮层锚点修复

直播复用 PlayerSettingsPopup 时仅指定了弹幕分类，因此落入点播六按钮布局的 `anchorSteps=5`：右边距 260dp、底边距 150dp。直播自身画质、线路等弹层使用右边距 40dp、底边距 144dp，导致弹幕面板额外向左偏 220dp。

修复：共享面板接受可选的 DpOffset；直播所有弹层统一使用同一个 (-40dp, -144dp) 锚点。弹幕设置内容、设置动作和点播默认位置不变。

验证：[31 项模拟器原生回归通过](native-regression.txt)，其中新增两项直接使用 Android UiAutomation 的活动弹层窗口 boundsInScreen：

1. 从直播弹幕按钮直达，与直播画质面板比较 right、bottom、width。
2. 从直播完整设置打开弹幕，与原直播菜单比较 right、bottom。

窗口宽度同时断言为真实 220dp，避免误取整屏窗口而让坐标比较虚假通过。保留点播 15 项及直播按钮 7 项既有回归。Debug/AndroidTest 构建、ktlint、detekt 通过。

这些是 UI 坐标回归，不是新的性能采样；不混入 [先前真机性能对照](../2026-10-24-tv/README.md)。电视保持待机，仅静默安装签名 Release 修复包，不以未执行的真机播放检查冒充通过。
