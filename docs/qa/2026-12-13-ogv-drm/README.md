# Android 影视取流与 Widevine 设备认证

2026-12-13，对照 BiliWave `bf26d66` 与本版修复、B 站官网安装包和调试版真机响应。结果受片源、账号权益、客户端版本和设备能力影响。

## 结论

- Android TV 16（API 36）临时模拟器在缺少 Widevine L3 证书的情况下，通过 Google 中国区地址取得证书，系统接受响应并成功打开会话。未对已有证书的 L1 电视重新认证。
- Android 10 电视实测 Widevine L1。App 影视接口按真实能力填写 `security_level` 后，《加菲猫 2》和《魔法黑森林》均返回 Widevine 正片轨道。此前的 App 请求未填该字段。
- Web 路径实测两部正片、普通电影和试看均渲染首帧。App 路径在媒体线路连接失败时仍可能需要切换到 Web。

## 官方客户端的可核查信息

[哔哩哔哩技术团队](https://www.bilibili.com/opus/924187626792026344)披露，平台组合使用自研 BiliDRM、FairPlay 和 Widevine L1。下表仅列出从[官方下载中心](https://app.bilibili.com/)获取并通过 APK 签名完整性检查的版本。未安装或运行官方客户端。包中存在接口标识，不能据此判定某部影片实际走哪条路径。

| 安装包 | 版本 | 可见的播放接口标识 |
| --- | --- | --- |
| 手机版 `tv.danmaku.bili` | 9.23.0 | PGC `PlayURL` v2、统一播放 `PlayViewUnite` |
| HD 版 `tv.danmaku.bilibilihd` | 2.0.1 | PGC `PlayURL` v2、统一播放 `PlayViewUnite` |
| 电视版 `com.xiaodianshi.tv.yst` | 1.9.0.1 | `/x/tv/playurl`、`bilibili.app.playurl.v1.PlayURL` |

三份安装包均出现 BiliDRM 和 Widevine 标识，以及 B 站域名下的设备认证路径 `https://bvc-drm.bilivideo.com/googleapis/certificateprovisioning/v1/devicecertificates/create`。手机版和 HD 版还包含 `/bili_widevine` 影片许可路径。未向 B 站认证路径提交真实设备认证请求，未确认其对第三方客户端开放。

## App 接口对照

在同一电视和同一调试版登录会话中，使用项目现有 `android_hd` gRPC 配置，保持分集、CID、画质和编码请求一致。[PGC v2](../../../bili-api-grpc/proto/bilibili/pgc/gateway/player/v2/playurl.proto) 对照组使用默认安全等级 0，实验组填入系统实测 L1 对应的 1。另用项目现有的[统一接口](../../../bili-api-grpc/proto/bilibili/app/playerunite/v1/playerunite.proto)传入分集与季标识。它的 [VideoVod](../../../bili-api-grpc/proto/bilibili/playershared/playershared.proto) 未声明安全等级，不能视为与 L1 组等价。

| 影片 | PGC v2 默认值 | PGC v2 实测 L1 | 统一接口，本次请求 |
| --- | --- | --- | --- |
| 加菲猫 2、魔法黑森林 | 各 4 条视频轨，保护标记为真，类型 0，无 PSSH | 各 5 条视频轨和 3 条音频轨含 PSSH，类型 2 | 各 4 条视频轨，类型 0，无 PSSH |
| 欢迎来龙餐馆 | 6 条普通视频轨 | 6 条普通视频轨 | 6 条普通视频轨 |
| 魔法满屋 | 试看 | 试看 | 试看 |

PSSH 是初始化数据。类型 0 或缺少 PSSH 都不足以判定受保护内容可按普通流播放。不能把 BiliDRM（3）按 Widevine（2）解释。当前 [App 数据映射](../../../bili-api/src/main/kotlin/dev/frost819/newbv/biliapi/entity/PlayData.kt)按业务标记识别受保护正片，过滤缺少 PSSH 的受保护视频轨，并保留独立的未加密试看。

## 电视首帧回归

在 Android 10 L1 电视调试版上运行 `OgvPlaybackDeviceTest`。以播放器的首帧回调为准，未捕获受保护画面，未测试完整播放或长期续期。

| 影片 | Web | App 优先并开启自动选源 |
| --- | --- | --- |
| 加菲猫 2 | Widevine 正片通过 | 媒体连接失败，Web 重试后正片通过 |
| 魔法黑森林 | Widevine 正片通过 | 媒体连接失败，Web 重试后正片通过 |
| 欢迎来龙餐馆 | 普通正片通过 | App 普通正片通过 |
| 魔法满屋 | 试看通过 | App 试看通过 |

两部受保护影片在 App 直连测试中均获得 HTTP 200 许可响应，媒体连接仍出现握手失败或超时。自动选源先尝试现有候选线路。仅当 App 影视的媒体连接失败或超时且无备用线路时，重新请求一次同一分集的 Web 播放信息，使用该接口的请求头和独立授权结果，不修改用户偏好。等待连接超时会延迟起播。HTTP 拒绝、风控、设备认证、影片许可错误均不触发该切换。

设备测试分别验证取流、媒体请求头、重试条件和首帧。ViewModel 的重试次数、请求头切换和接口偏好由单元测试验证。

## 中国区认证验证

1. 电视和开发机分别向 `www.googleapis.com`、`www.googleapis.cn` 的设备证书路径，以及上述 B 站路径发送无凭据的空 POST。三者均可建立 TLS 连接并返回 HTTP 403。这只能证明服务有响应。
2. 在未登录、只读启动的临时模拟器上，首次打开会话得到 `NotProvisionedException`。确认系统提供的默认地址为预期的 Google HTTPS 证书路径后，仅将主机改为 `www.googleapis.cn`。禁止重定向，保留标准 TLS 校验。系统生成的请求返回 HTTP 200，`provideProvisionResponse` 成功，再次 `openSession` 成功。退出模拟器后不保留该次状态。
3. 未覆盖其他厂商固件、国内不同运营商或 L1 首次签发。未导出认证正文、许可、登录凭据或签名参数。

上述记录对应 v0.1.17，现行规则见[播放设置](../../GUIDE.md#widevine-设备认证)。该版本仅当默认 Google HTTPS 设备认证路径出现域名解析、连接失败或超时时，才尝试中国区地址。TLS 校验失败、HTTP 拒绝、厂商自定义地址和影片许可均不切换。不要为了复测清除真机证书。

依据见 [Android MediaDrm](https://developer.android.com/reference/android/media/MediaDrm)、[ProvisionRequest](https://developer.android.com/reference/android/media/MediaDrm.ProvisionRequest)、[ExoPlayer 中国区认证讨论](https://github.com/google/ExoPlayer/issues/6370)和[腾讯云 Android 播放器文档](https://cloud.tencent.com/document/product/881/20213)。
