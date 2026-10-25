# BiliWave 手机遥控器网页

使用 Node.js 24 与 pnpm 10.11.0，在本目录执行：

```sh
pnpm install --frozen-lockfile
pnpm build
pnpm check
pnpm test
```

`src/app.ts` 编译为 `app/src/main/assets/remote_input/app.js`；构建同时复制 HTML、CSS 与图标。运行时不依赖第三方资源。`src/icon-180.png`、`src/icon-192.png`、`src/icon-512.png` 由仓库 `docs/assets/biliwave-logo.png` 按对应尺寸缩放得到，无新增品牌设计。

服务端静态映射：

- `/input` → `remote_input/index.html`，`text/html; charset=utf-8`
- `/input/app.js` → `remote_input/app.js`，`application/javascript; charset=utf-8`
- `/input/style.css` → `remote_input/style.css`，`text/css; charset=utf-8`
- `/input/manifest.webmanifest` → `remote_input/manifest.webmanifest`，`application/manifest+json`
- `/input/icon-180.png`、`/input/icon-192.png`、`/input/icon-512.png` → `remote_input/` 下同名文件，`image/png`

状态使用 `GET /api/input/status`，发送文字使用表单编码的 `POST /input`；遥控按键使用 `POST /api/control`，字段为 `command`。状态接口返回 `{ready, controlReady, text, revision}`，`ready` 仅表示电视文字编辑器获得焦点。输入面板默认隐藏，焦点出现时置顶并尝试聚焦；Safari 异步聚焦未必弹出键盘，提供点按输入框的提示。手机文字在 180ms 防抖后实时同步，`POST /input` 携带 `text` 与基准 `revision`，成功响应必须包含 `{ok:true,text,revision}`。单一写入队列合并最新草稿，携带 `{text,revision}` 的 409 按服务端权威快照重新设定基准并最多重试一次，允许服务重启后 revision 降低；无快照的 409 只刷新输入可用性并停止重放当前草稿，轮询不会覆盖未同步草稿或 IME 组合输入。空内容立即同步清空。搜索先等待最新文字确认再发送 `ok`。取消直接发送 `cancelInput`，不等待未同步或正在同步的文字；取消确认后才主动收起面板并放弃未同步草稿，旧文字请求的晚到响应不会恢复面板。状态轮询空闲 1 秒、输入时 500ms，不重叠。遥控最多保留 8 个未完成点按，按序发送；离线、切后台或未确认结果均清空待发送按键，不自动重试。Cookie 由服务端管理；网页不读写配对凭证，不把文字存入本地持久存储。草稿在当前页面断线时保留。系统音量按钮使用 `volumeDown`、`mute`、`volumeUp`，与遥控按键共用有界串行队列。

Safari 可以通过“分享 → 添加到主屏幕”创建入口；局域网 HTTP 页面没有 Service Worker 离线能力，仍需电视在线且应用在前台，文字输入另需电视编辑器获得焦点。配对由服务端长期保留，不主动过期；每个浏览器持有独立配对凭证。可在电视“手机 → 管理配对”中单独移除。最多保留 10 个配对，新增超限时移除最早的配对（FIFO）。浏览器可能自行清理数据，因此不保证凭证永久保留；清理数据后需重新配对。iOS 主屏幕独立容器首次仍可能需要输入电视上的六位配对码，无需反复扫码；Cookie 共享行为需以实际 iPhone / iOS 版本验证。若配对失效，可点“重新配对”返回服务端配对页面；存在草稿时先提示再跳转。

Node 测试使用编译后的 JS 和模拟 DOM / fetch 验证协议与状态，不代表已完成 Safari 真机或电视端集成验收。


页脚前的“当前设备名称”设置支持手动填写具体型号（如“我的 iPhone 16 Pro”），不推测 iOS 无法提供的型号。使用同源 Cookie 鉴权的 `GET /api/pairing/device` 读取 `{name}`，仅首次连接与重连时读取，保留未保存的编辑；使用 `POST /api/pairing/name` 表单 `name` 保存。名称先 trim，非空且最多 64 个 UTF-16 单元；服务器负责过滤控制字符。仅 `200 {ok:true}` 显示“设备名称已更新”，电视配对管理同步显示。

主遥控区域为触控板：轻点确认，滑动按主轴发送方向命令，约 14 CSS px 判定移动意图，之后每 44 px 发送一步；单事件与全局命令队列均有上限。拖动后即使回到起点也不触发确认，超过 500ms 的长按、取消、失去捕获和多指触摸不触发确认。Pointer Capture 和 `touch-action:none` 保留触控板手势；页面其余区域仍可正常滚动。顶部可切换触控板与方向键，两种方式共用同一控制区域，触控板也支持键盘方向键与 Enter/空格。

返回键置于触控区域下方中央，以较大的中性色按钮突出；播放/暂停与菜单位于两侧。控制方式仅保存在当前页面内存，默认触控板。
