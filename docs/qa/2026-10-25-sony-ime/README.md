# Sony 原生输入法兼容性

目标设备：192.168.2.203，Sony Android 10 / API 29，默认输入法 com.sony.dtv.ime.chww/com.sony.dtv.ime.SIMEService。

r207 真机复现两个独立问题：首次点击键盘动作后编辑连接建立，但显示请求未成功；再次点击时 mShowRequested=true、mInputShown=true，Sony 服务仍 mIsInputViewShown=false。设备配置报告 qwerty/v/v，show_ime_with_hard_keyboard 原值为 0。临时设为 1 后，同一应用和输入法立即 mIsInputViewShown=true；还原 0 后不再显示。进一步核对 dumpsys input，外置 USB「2.4G Composite Devic」被标记 KeyboardType=2（字母键盘），同一接收器还提供鼠标接口；并非网页遥控器。诊断结束后为此设备保留 1，允许硬件输入设备连接时显示屏幕键盘；未切换默认输入法、未安装额外软件。

应用修复：Compose show 命令异步排队到 Choreographer；显式 InputMethodManager.showSoftInput 不再与其同帧执行。额外等待一帧，并重新核对编辑器焦点、关闭请求及窗口焦点。保留确认直接搜索、上下键离开编辑器和手机编辑同步；不使用 SHOW_FORCED，不由 APK 修改系统设置。等待帧只改善命令顺序，不作为 InputConnection 已就绪的证明，最终以真机测试为准。

真机验证结果见 sony-ime.json；回归和安装记录保存在本地构建日志及发布产物记录中。记录仅包含输入法状态和测试文字，不含账号或配对凭证。
