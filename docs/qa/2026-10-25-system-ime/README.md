# 电视系统输入法与功能行图标

确认键直接搜索后，旧版没有明确调用电视系统输入法的路径。本轮上下功能行加入键盘图标入口；入口先聚焦编辑框，等待一帧后调用Compose键盘控制器和显式InputMethodManager.showSoftInput(view,0)，支持关闭后重新打开。普通聚焦保持手机输入和确认搜索，不主动弹出电视键盘。未修改两台电视的系统设置，未使用SHOW_FORCED。

功能行改为清空、删除、空格、键盘、手机、搜索六个线性图标，继承焦点内容色，图标提供中文无障碍名称；字母数字继续显示文字。手机仍为可选入口，内部测试标签保持兼容。

验证：Kotlin编译、ktlint/detekt通过；23项原生交互测试通过（上下图标入口、键盘打开/重开、不改文字、不提交、确认搜索、手机共存及无障碍名称）；4项共享图标JVM检查通过；18项UI审计通过且无原始控件违规。

真实系统验证见`system-ime.json`。`scripts/check_system_ime.py`只允许模拟器，临时将show_ime_with_hard_keyboard设为0，分别通过上下键盘图标打开IME，检查系统mInputShown和mIsInputViewShown均为true，按返回关闭后再打开，最后恢复原设置。它验证的是模拟器真实InputMethodManager/IME服务，不代表两台真机键盘都已实测。

保留首次启动未就绪的失败记录`system-ime-initial.json`，脚本随后改为等待首屏；文字按钮阶段的通过记录亦保留。最终图标入口通过结果以`system-ime.json`为准。无用户登录凭证或配对token记录。
