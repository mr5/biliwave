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

状态使用 `GET /api/input/status`，发送文字使用表单编码的 `POST /input`；遥控按键使用 `POST /api/control`，字段为 `command`。状态接口返回 `{ready, controlReady}`，分别代表文字输入和应用遥控是否可用。遥控最多保留 8 个未完成点按，按序发送；离线、切后台或未确认结果均清空待发送按键，不自动重试。Cookie 由服务端管理；网页不读写配对凭证，不把文字存入本地持久存储。草稿在当前页面断线时保留。

Safari 可以通过“分享 → 添加到主屏幕”创建入口；局域网 HTTP 页面没有 Service Worker 离线能力，仍需电视在线且应用在前台，文字输入另需停在搜索页。配对由服务端长期保留，不主动过期；每个浏览器持有独立配对凭证。可在电视“手机输入 → 管理配对”中单独移除。最多保留 10 个配对，新增超限时移除最早的配对（FIFO）。浏览器可能自行清理数据，因此不保证凭证永久保留；清理数据后需重新配对。iOS 主屏幕独立容器首次仍可能需要输入电视上的六位配对码，无需反复扫码；Cookie 共享行为需以实际 iPhone / iOS 版本验证。若配对失效，可点“重新配对”返回服务端配对页面；存在草稿时先提示再跳转。

Node 测试使用编译后的 JS 和模拟 DOM / fetch 验证协议与状态，不代表已完成 Safari 真机或电视端集成验收。


页脚前的“当前设备名称”设置支持手动填写具体型号（如“我的 iPhone 16 Pro”），不推测 iOS 无法提供的型号。使用同源 Cookie 鉴权的 `GET /api/pairing/device` 读取 `{name}`，仅首次连接与重连时读取，保留未保存的编辑；使用 `POST /api/pairing/name` 表单 `name` 保存。名称先 trim，非空且最多 64 个 UTF-16 单元；服务器负责过滤控制字符。仅 `200 {ok:true}` 显示“设备名称已更新”，电视配对管理同步显示。
