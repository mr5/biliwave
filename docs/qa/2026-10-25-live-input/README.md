# 手机遥控与实时输入回归

本轮覆盖仅聚焦时输入、双向文本与版本冲突、上下键离开、确认搜索、清空/取消、手机响应式、常见图标及系统媒体音量。

- `layout.json`：已安装 Chrome 的 320×568、375×667、390×844、430×932、844×390 视口，两种模式共十组，无横向溢出，遥控模式无需纵向滚动；另验证浏览器实时发送、电视修改回显、清空、取消及 CDP 真实触摸的轻点、拖动回原点和取消。HTTP 为本地协议模拟服务，不能当作电视端集成。
- `web-remote-390.png` / `web-input-390.png`：真实 Chrome 渲染截图，手机视口，未包含 iOS 软件键盘。
- `e2e/result.json`：首次模拟器协议与焦点端到端结果；`e2e-final/` 保留音量测试夹具假定固定值的失败记录，最终复测另存 `e2e-verified/`。
- `scripts/check_remote_web_layout.ts`：Node 24 内置 HTTP/WebSocket + 已安装 Chrome，零新增依赖；运行 `node --experimental-strip-types scripts/check_remote_web_layout.ts`。可用 `CHROME_PATH` 指定浏览器，第二参数指定输出目录。

原生测试覆盖真实 LivePlayerController 的返回先隐藏控件、再次返回退出，以及 Dialog/Popup 未消费按键才回退当前窗口返回回调。早期回归发现 DecorView 消费合成 Back 却未触发模态返回，改从当前焦点视图分发；保留首次失败输出于本机 `/private/tmp/biliwave-live-input-native-final.log`，最终复测单独记录。

iPhone/Safari 真机自动弹出软件键盘未测。WebKit 对无用户手势的程序聚焦有限制，输入区自动显示并尝试聚焦；系统拦截时需点一下输入框。系统媒体音量是否影响 HDMI 固定音量输出取决于硬件设置，不将模拟器验证当作电视/音箱兼容性结论。

验证汇总：网页54项行为测试；网络/配对47项 JVM 测试；搜索/配对19项原生测试与返回分发7项原生测试；UI审计18项及零原始组件违规。原生最后修复将无焦点弹窗回退目标保留为注册的 Compose 内容视图；真实直播夹具显式请求焦点，避免仅窗口获得焦点却没有焦点控件的无效断言。
