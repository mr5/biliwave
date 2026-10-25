# Sony 原生输入法兼容性

目标设备：192.168.2.203，Sony Android 10 / API 29，默认输入法 com.sony.dtv.ime.chww/com.sony.dtv.ime.SIMEService。

r207 真机复现两个独立问题：首次点击键盘动作后编辑连接建立，但显示请求未成功；再次点击时 mShowRequested=true、mInputShown=true，Sony 服务仍 mIsInputViewShown=false。设备配置报告 qwerty/v/v，show_ime_with_hard_keyboard 原值为 0。临时设为 1 后，同一应用和输入法立即 mIsInputViewShown=true；还原 0 后不再显示。进一步核对 dumpsys input，外置 USB「2.4G Composite Devic」被标记 KeyboardType=2（字母键盘），同一接收器还提供鼠标接口；并非网页遥控器。诊断结束后为此设备保留 1，允许硬件输入设备连接时显示屏幕键盘；未切换默认输入法、未安装额外软件。

应用修复：Compose show 命令异步排队到 Choreographer；显式 InputMethodManager.showSoftInput 不再与其同帧执行。额外等待一帧，并重新核对编辑器焦点、关闭请求及窗口焦点。保留确认直接搜索、上下键离开编辑器和手机编辑同步；不使用 SHOW_FORCED，不由 APK 修改系统设置。等待帧只改善命令顺序，不作为 InputConnection 已就绪的证明，最终以真机测试为准。

真机验证结果见 sony-ime.json；回归和安装记录保存在本地构建日志及发布产物记录中。记录仅包含输入法状态和测试文字，不含账号或配对凭证。

## 后续：可见不代表方向导航可用

用户随后反馈原生键盘内不能方向导航。此前显示/输入连接检查没有覆盖输入法内部方向导航，不能据此声称系统键盘全部交互通过。

直接复现：Sony IME 可见时，DPAD_RIGHT 未移动键盘焦点，DPAD_DOWN 到达 MainActivity 后被搜索框的离开编辑器逻辑处理。只读检查电视预装 SoftwareKeyboard.apk（本机临时反汇编，不纳入仓库）确认 SIMEService.onKeyDown/onKeyUp 均要求 Configuration.hardKeyboardHidden == 2 才处理键盘导航；本设备因 USB 字母键盘报告该值为 1。show_ime_with_hard_keyboard=1 只允许显示，不能改变该固件分支。应用收到的按键已在系统 IME 处理之后，单纯停止 Compose 拦截不能修复 Sony IME 的该条件。

已启用并选择电视预装的 com.google.android.leanback.ime/com.google.leanback.ime.LeanbackImeService；没有安装新输入法或修改固件。四方向循环后确定能通过系统键盘实际提交一个字符，删除恢复原查询，结果见 sony-ime-navigation.json。google-ime-before/after.png 展示一次右键使焦点从 t 移到 y。保留 Google 输入法作为此电视的当前可用方案；可在系统键盘设置切回 Sony，但 USB 接收器仍被识别为字母键盘时，该固件限制会再次出现。此测试不代表中文候选或所有输入语言均验收。

网页遥控器只向应用窗口派发按键，不能操作另一个进程的系统 IME；上述真机方向测试使用系统 DPAD 事件。手机输入推荐使用网页文本同步，与系统键盘导航是不同路径。

用户反馈系统设置中不易切回后，已通过 ADB 恢复 Sony 为默认，并取消本轮新增的 Google IME 启用状态；实测 default_input_method 与 enabled_input_methods 均只指向原 Sony 输入法。上述 Google 当前默认状态为历史测试状态，不代表最终设备配置。show_ime_with_hard_keyboard 仍为前轮已开启的 1，此处只还原输入法选择。
