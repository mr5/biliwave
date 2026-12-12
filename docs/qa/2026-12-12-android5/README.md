# Android 5.0 和 5.1 兼容性验证

2026-12-12 基于 `9eb53ed` 和本次工作区更改，分包前使用系统字体 Debug 包测试。原单包最低 API 21，编译与目标 API 36，V1 和 V2 签名验证通过。已发布的 0.1.10 未变更。

## ARM64 模拟器结果

| 系统 | 降低 minSdk 时的应用插桩 | 修复后 AAC 播放测试 | SurfaceView 渲染帧数 | TextureView 渲染帧数 |
| --- | --- | --- | --- | --- |
| Android 5.0 通用镜像，API 21 | 24/24 | 9/9 | 27 | 27 |
| Android 5.1 通用镜像，API 22 | 24/24 | 9/9 | 32 | 27 |
| Android 6.0 通用镜像，API 23 | 未运行 | 9/9 | 28 | 27 |
| Android TV 16，API 36 | 24/24 | 9/9 | 26 | 26 |

应用测试覆盖启动、屏幕信息、活动网络、时间表日期、配对、遥控按键、手机输入弹窗、软键盘和视频能力。Android 5 两台模拟器均能加载在线推荐、打开详情，遥控服务在活动网络地址的 8278 端口监听。

播放测试含 6 项生命周期检查、2 项画面输出检查和 1 项渲染器选择检查。要求播放进度前进、AAC 音频输出缓冲区计数大于零、使用预期的音频渲染器，且两种画面输出各自在 30 秒内实际渲染至少 24 帧。表内记录的是累计帧数，旧模拟器有丢帧，不能据此推断真机帧率。四台模拟器还分别通过了手动开启 FFmpeg 音频后备和软件视频解码时的初始化测试。

## AAC 卡顿复现及修复

两台 Android 5 模拟器均不支持原片的 H.264 High Profile。改用 H.264 Baseline + AAC 后仍停在首帧，单声道和双声道均复现。系统 `mediaserver` 的 AAC 线程持续占用一个 CPU 核心，采样落在 `libstagefright_soft_aacdec.so` 的 `dit_fft`，音频服务未收到播放数据。换成 MP3 后进度恢复。

- API 21 和 22 仅在首选 `OMX.google.aac.decoder` 时为未加密 AAC 优先提供 FFmpeg。两台旧模拟器均使用之前卡住的 12 秒合成样片，320×240、24 fps、H.264 Baseline + 48 kHz 双声道 AAC-LC。实测渲染器为 `FfmpegAudioRenderer`。兼容渲染器拒绝 MP3 和加密 AAC。
- API 23 和 36 均使用原有的 854×480 H.264 High Profile + AAC 样片。默认只有 `MediaCodecAudioRenderer` 和 `MediaCodecVideoRenderer` 负责音视频。画质、HDR 检测和解码偏好不变。
- 系统字体 Debug 包由 48,694,969 增至 51,774,999 字节，约增加 2.94 MiB。四种 ABI 均包含 FFmpeg 原生库，已检查 ELF 和 APK 的 16 KiB 对齐。该扩展的许可见项目 README。

## AAC 修复后、TLS 调整前的在线点播

两台旧模拟器都在应用进程中加载了 FFmpeg 原生库，实际解码 1920×1080 HEVC，播放期间系统音频写入计数增加。

- API 21 在线样本渲染 210 帧，丢 2 帧，音频写入由 715 增到 1,146。之后连接被对端关闭，另一个样本 TLS 握手超时。
- API 22 首个样本连接被对端关闭。换片后渲染 608 帧，丢 0 帧，音频写入由 725 增至 2,085。期间多次缓冲并恢复。

上述结果验证了 AAC 音频输出和画面推进。当时未更改证书验证或网络策略。

## Android 5 播放器 TLS 与缓冲复测

改动前另一次复测中，API 21 在起播时报告 `SSL handshake timed out`。API 22 多次在播放和缓冲之间切换。应用的默认设置关闭主动 CDN 测速排序，原有的错误回退仅切换视频地址，音频仍取第一个候选。

API 21 和 22 使用 [Conscrypt Android 2.9.0](https://central.sonatype.com/artifact/org.conscrypt/conscrypt-android/2.9.0)，仅将 Provider 传给播放器和 CDN 测速共用的 TLS 上下文。2.10.0 的初始化在两台旧镜像上均因缺少 `X509ExtendedTrustManager` 失败。原生库或 Provider 不可用时回到平台 TLS。保持原 CA 信任库，在这两个版本使用 OkHttp 默认主机名校验，禁止跨 HTTP/HTTPS 重定向。未修改全局 Provider、画质、视频解码器或缓冲区大小。

点播视频和音频分别记住成功的地址。对原始 GET 请求，遇到连接异常、超时、408、500、502、503 或 504 时，每次请求最多尝试三个不同的同轨 HTTPS 地址，保留 Range 与播放来源请求头。跨主机时去掉 Cookie 和 Authorization。已开始接收响应体后的中断仍由 Media3 处理。关闭自动测速不会阻止故障切换。

| ARM64 模拟器 | TLS 和播放器插桩 | 同一 1080p HEVC 视频连续播放 | 另一视频快进约两分钟 |
| --- | --- | --- | --- |
| Android 5.0，API 21 | 12/12 | 约 82 秒，2,464 帧，丢 7 帧 | 自动续播，本轮共 1,679 帧 |
| Android 5.1，API 22 | 12/12 | 约 82 秒，2,478 帧，丢 1 帧 | 自动续播，本轮共 1,350 帧 |
| Android 6，API 23 | 14/14 | 未测在线 | 未测在线 |
| Android TV 16，API 36 | 14/14 | 未测在线 | 未测在线 |

两台 Android 5 模拟器均记录到 TLS 1.3，首轮起播后至主动退出未再次缓冲。第二轮分别选择其他视频，快进后短暂缓冲，重新建立连接后音频写入与帧输出继续。上述四次播放未观察到终止播放的 TLS 错误。改动前后推荐列表不同，不能将结果视作同一 CDN 的严格对照。备用地址切换通过模拟网络异常的单元测试验证。尚未验证实体电视、主观音质、音画同步精度、HDR 或杜比视界实机输出、直播和长时连续播放。

API 23 和 36 的两项额外测试覆盖原有域名兼容逻辑。四台设备均检查了全局 Provider 顺序和其他客户端 TLS 工厂未变。播放器相关的 148 项 JVM 用例通过，包括 4 项按轨道重试测试。系统字体 Debug APK 从 AAC 修复后的 51,774,999 字节增至 59,965,321 字节。复核最低 API 21、目标 API 36、V1/V2 签名和四种 ABI 的 16 KiB 对齐。

## 分包后复测

本地使用相同签名、版本码 216、包名 `io.github.mr5.biliwave`，构建两个系统字体 Release 包。两包均为 targetSdk 36，均通过 16 KiB ZIP 对齐检查。未替换已发布附件。

| 版本 | 最低 API | APK 字节数 | 原生库与安装结果 |
| --- | --- | ---: | --- |
| standard 主版 | 23 | 8,223,503 | 不含 Conscrypt 和 FFmpeg。在 API 23、36 上覆盖安装已发布的 0.1.10 后正常启动。API 21 拒绝安装主版。 |
| legacy 兼容版 | 21 | 15,639,454 | ARM、ARM64、x86、x86_64 均有两套兼容库。API 21、22 安装启动和在线点播正常。 |

分包后四台模拟器各通过 4 项应用启动与平台兼容性检查。播放器插桩在 API 21、22 各通过 12 项，在 API 23、36 各通过 14 项。签名兼容版另在两台旧模拟器各点播一个推荐视频，起播后发送方向右键，间隔约 12 秒采样三次。画面有变化，音频服务写入计数分别为 1104 → 1642 → 2182 和 1212 → 1770 → 2305。采样期间没有观察到 TLS 握手失败。高版本仅验证安装、启动及本地播放测试，未复测在线点播。应用更新选择测试覆盖同一 Release 同时存在两版、只存在错误平台、调试类型及字体不匹配的情况。

## 小内存设备的在线点播复现

在只读 Android 5.1 ARM64 模拟器内，临时设定 `dalvik.vm.heapgrowthlimit=48m` 后重启 Android 框架。此处 48 MiB 指应用堆上限，不能用整机 RAM 代替。使用上节分包后的系统字体 Release 包，未登录，从「热门 → 综合热门」选中视频，进入详情后按遥控器确认键播放。用同一模拟器、应用数据和视频对照，记录进程、解码器、视频尺寸、画面与系统音频写入计数。在播放期间反复执行 `dumpsys meminfo` 会触发垃圾回收，故对照测试只在末尾读取一次。

- 原包播放《结婚》（06:51）时已输出 1920×1080 画面，使用 `OMX.google.hevc.decoder`。两次运行均出现 `OutOfMemoryError`，随后进程退出。另一条 1920×822 HEVC 视频在开始播放后也出现内存耗尽。API 23 的 48 MiB 模拟器还在 H.264 播放时记录过内存耗尽。
- Android 5 和 6 的应用堆上限不超过 128 MiB 时，Media3 目标缓冲字节数设为堆上限的 1/8。48 MiB 堆对应音视频合计 6 MiB。该目标只影响预取，不能作为进程内存硬上限。保留起播与重新缓冲时间、画质和解码器选择。其他设备使用原配置。
- 仅调整缓冲后，API 22 同一视频仍在起播后耗尽内存。随后把小堆设备的 Coil 内存缓存、弹幕空闲位图池各设为堆上限的 1/16，并在防遮挡关闭时跳过蒙版下载。切换到其他视频后再开启防遮挡只加载当前视频的蒙版，关闭开关取消请求并释放引用。48 MiB 堆对应两项缓存各 3 MiB，视频画面及弹幕显示参数不变。

- 缓冲和缓存调整后，API 22 同一视频播放 35 秒时 Dalvik 已分配约 39 MiB，但快进仍触发 `BitmapFactory.decodeByteArray` 申请 25,920,012 字节，进程因内存不足退出。小堆设备改用 `BitmapRegionDecoder` 按当前预览帧的区域解码，快速拖动时串行处理。其余设备保留原整图缓存。

- 单帧解码后能显示预览，连续快进时仍观测到 8,204 字节分配失败。为减少 HTTP/2 在播放器缓冲以外的流预读，小堆设备的媒体客户端改为 HTTPS 上的 HTTP/1.1。TLS、Range、CDN 候选和证书校验逻辑不变。其余客户端与大堆或新版设备保留原协议选择。

最终签名包在 48 MiB 堆的 API 22 上复测《结婚》，两次方向右键快进后预览和播放均正常。依然是 `OMX.google.hevc.decoder` 解码 1920×1080。末次采样 Dalvik 已分配 43,206 KiB，音频写入从 8,184 增至 9,935，返回详情前为 10,460。退出时渲染 1,645 帧，丢 25 帧。此处是模拟器样本，不能据此判断实体设备、其他视频或长时播放的稳定性。API 21 的大堆对照组也完成另一条 1920×822 HEVC 视频的播放和两次快进。

同一个 API 22 进程返回详情后继续播放相关推荐《极限四选一》，仍为 1920×1080 HEVC，完成快进并正常返回，渲染 1,121 帧。该轮 Dalvik 已分配的两次采样为 47,639 和 44,266 KiB，仍接近堆上限。API 23 复测一条视频时出现网络超时，停留在播放错误页，未退出进程。改播《结婚》时正常输出 1920×1080 H.264，音频写入从 3,515 增至 4,120。

可通过以下命令复测内存预算、弹幕按需加载及预览帧。API 23 和 36 使用 `StandardDebug`。

```sh
./gradlew :player:testLegacyDebugUnitTest --tests '*PlaybackMemoryBudgetTest' \
  :app:testLegacyDebugUnitTest --tests '*DanmakuViewModelTest'
./gradlew :app:connectedLegacyDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=dev.frost819.newbv.app.util.VideoShotRegionTest
```

## 指定视频回归 BV1kCCfzFEM9

2026-12-12，使用两台只读 Android 5.1 ARM64 模拟器，应用堆上限同为 48 MiB，均未登录。搜索「爆笑吐槽2026年度十大烂剧」，打开三代鹿人的 21:48 视频（P1，CID 44380783528），在详情页按确认播放。两包均为系统字体签名版 0.1.10，版本码 216，均使用 `OMX.google.hevc.decoder` 输出 1920×1080。

| 安装方式 | SHA-256 前 12 位 | 实测结果 |
| --- | --- | --- |
| 最初分包的兼容版 | `373c2142365f` | 已出画，随后 GC 达到 47/48 MiB，申请 8,204 字节报 `OutOfMemoryError`，进程退出。 |
| 单独安装上一轮低内存修复版 | `0988542f98a4` | 快进、快退、跳转至 12:48 和 19:24 均恢复播放，返回详情前渲染 4,962 帧，丢 6 帧。末次堆分配采样 42,305 KiB。 |
| 在闪退设备上覆盖安装同一修复版 | `0988542f98a4` | 跳转至 19:21 后正常播放，返回详情前渲染 2,016 帧，丢 0 帧。末次堆分配采样 41,176 KiB。 |

两台设备均观察到音频写入增加。退出播放器时系统 `MessageQueue` 有向已结束的 Choreographer 线程发消息的警告，未终止进程。在原进程内再次点播放分别渲染 323 和 415 帧，正常返回详情。跳转后有短暂缓冲。本次为抽段回归，未完整播完，也未验证实体设备。两包使用同一解码器，因此这次复现的直接证据指向堆耗尽，不能据此排除其他设备特有的解码问题。

## Android 5 普通堆分档与大堆对照

2026-12-12，签名系统字体 Release，版本码 216。此次策略取代前文 Android 5 的固定比例。仅兼容版在 API 21、22 申请大堆，系统实际授权可与普通堆相同。预算按 ActivityManager 的普通堆和运行时上限中的较小值计算，单位均为 MiB。

| 普通堆 | 音视频预取目标 | 封面内存缓存、弹幕空闲位图池各自上限 |
| --- | --- | --- |
| ≤64 | 堆的 1/8，48 对应 6，64 对应 8 | 堆的 1/16，上限 3 |
| >64 至 128 | 堆的 1/8，最低 12 | 6 |
| >128 至 256 | 堆的 1/8，最低 24 | 12 |
| >256 | 原配置 | 原配置 |

Android 5 开播时读取预览时间索引，拖动时按需下载当前拼图，保留最近一张压缩拼图和最多三帧区域解码结果。首次跨拼图预览可能要等待网络。分档设备继续按防遮挡开关请求蒙版。收到运行内存偏低、界面隐藏或更严重的回调时清理封面、预览和空闲弹幕位图，保留音视频缓冲及在用位图。主版不声明大堆，Android 6 仍只在堆不超过 128 时使用原来的 1/8 和 1/16，更新系统保留原配置。

### 新旧版对照

两台同型号只读 API 22 ARM64 模拟器，普通堆 48，大堆 128，使用上节同一视频。通过搜索进入详情后播放，未登录。两版均为 1920×1080、OMX.google.hevc.decoder。按确认后每约 2 秒采集一次系统音频写入，每五次采集一次 dumpsys meminfo，共 6 个内存样本，随后单独做快进和后台切换。下表为 Dalvik Heap 的 Heap Alloc，采样会触发 GC，不能代表全程峰值或进程总内存。

| 版本（SHA-256 前 12 位） | 堆上限 | 起播阶段采样均值 | 起播阶段采样最大值 | 三次跳转后采样最大值 | 渲染帧 / 丢帧 |
| --- | --- | --- | --- | --- | --- |
| 上一轮修复版 0988542f98a4 | 48 | 36.94 | 38.44 | 40.05 | 4636 / 1 |
| 本轮兼容版 49f605c49205 | 128 | 33.46 | 35.14 | 42.86 | 4629 / 0 |

两版均正常返回详情，进程未重启。首次检测到音频写入增长分别在第 4 和第 5 个采样点，此后每次都有增长。旧包没有播放器状态日志，无法精确统计短缓冲。新包初始缓冲约 9.23 秒，三次手动跳转对应 0.52、0.16、0.53 秒缓冲，未记录其他缓冲。19:11 预览正常，按 Home 后封面缓存从 1,084,728 字节降至 0，回到前台后音频写入恢复增长。单次网络样本无法推断启动速度改善，跳转后新版分配量也可能高于旧版。

### 相同 APK 不同授权

同两台模拟器覆盖安装本轮兼容版，普通堆均为 48。分别临时设置 dalvik.vm.heapsize 为 48m 和 128m，重启 Android 框架。运行时上限由 Runtime.maxMemory 核对，两台预取均为 6，图片和空闲弹幕缓存各 3。进入同一视频后跳到 12:47.9，观察至回到详情。每组跳转后采样 5 次，均能显示预览，恢复音视频，进程未退出。

| 实际堆上限 | 跳转后已分配均值 / 采样最大值 | 初始缓冲 | 跳转缓冲 | 非操作触发的再缓冲 | 渲染帧 / 丢帧 |
| --- | --- | --- | --- | --- | --- |
| 48 | 40.64 / 41.22 | 6.61 秒 | 6.20 秒 | 0 次 | 1604 / 4 |
| 128 | 38.71 / 39.65 | 7.00 秒 | 6.79 秒 | 0 次 | 1585 / 0 |

缓冲时间由 Media3 从 BUFFERING 转到 READY 的日志计算，网络条件不可控。保留大堆申请的理由是增加瞬时分配的余量，不能据此认为播放会更快。抽段对照未完整播完，未验证实体设备的厂商内存策略或长时间后台保活。

### 平台隔离检查

- API 21 实际启动签名兼容版，普通堆 96、大堆 192 时预取 12、缓存各 6。普通堆 192、大堆 256 时预取 24、缓存各 12。
- API 23 分别安装签名兼容版和主版，API 36 安装签名主版，均正常启动且系统包标志无 LARGE_HEAP。两版 APK 均完成系统字体与签名校验，主版清单没有 largeHeap。
- 单测覆盖普通堆阈值、上限不足、预览按需下载及弹幕蒙版。模拟器执行 OkHttpUtilTest、ExoMediaPlayerStreamTest、VideoShotRegionTest，分别检查网络、音视频播放与跳转、预览解码、回收后的在用位图和大堆标志。

## 构建及检查

下面以 Android 5 为例。测试 Android 6 及以上时，将任务中的 `Legacy` 改为 `Standard`，目录中的 `legacy` 改为 `standard`。

```sh
./gradlew :app:assembleLegacyDebug :app:assembleLegacyDebugAndroidTest :player:assembleLegacyDebugAndroidTest
adb install -r app/build/outputs/apk/legacy/debug/*system-fonts.apk
adb install -r app/build/outputs/apk/androidTest/legacy/debug/*.apk
adb install -r player/build/outputs/apk/androidTest/legacy/debug/*.apk
app=dev.frost819.newbv.app
search=$app.ui.screen.search
adb shell am instrument -w -e class \
  "$app.PlatformCompatibilityTest,$app.AndroidCompatibilityTest,$app.MainActivityTest,$app.util.MediaCodecVideoCapabilityProviderTest,$search.PhoneInputDialogTest,$search.SearchInputColumnTest#systemActionsInBothRowsFocusEditorAndShowIme_withoutSubmittingOrEditing,$search.SearchInputColumnTest#ordinaryEditorFocusKeepsImeHidden_andSystemActionOpensAndReopensIt,$app.remote.AppRemoteKeyDispatcherTest" \
  io.github.mr5.biliwave.debug.test/dev.frost819.newbv.app.CustomTestRunner
adb shell am instrument -w -e class dev.frost819.newbv.player.OkHttpUtilTest,dev.frost819.newbv.player.ExoMediaPlayerStreamTest \
  dev.frost819.newbv.player.test/androidx.test.runner.AndroidJUnitRunner
```

多台模拟器同时连接时，先设置目标设备的 `ANDROID_SERIAL`。降低 minSdk 时应用 Lint 报告 0 错误、140 警告、7 提示。AAC 修复后播放器 Lint 报告 0 错误、3 警告。相关 ktlint、Detekt、组件审计及其 18 项测试通过。
