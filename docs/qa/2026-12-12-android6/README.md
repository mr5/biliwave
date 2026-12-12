# Android 6.0 兼容性验证

2026-12-12 在 ARM64 模拟器上验证。基于 `005b11e` 加本次工作区更改，未发布新版。最低 API 23，编译和目标 API 36。未调整画质上限、软硬解优先级、默认 SurfaceView、字体选择或用户数据格式。

| 环境 | 应用插桩 | 本地播放生命周期 | 真实视频输出 | 签名 Release |
| --- | --- | --- | --- | --- |
| Android 6.0 通用镜像，API 23 | 23/23 | 6/6 | 2/2 | 新装、冷启动、在线推荐、详情、点播 |
| Android 9 通用镜像，API 28 | 23/23 | 6/6 | 2/2 | 新装、冷启动、在线推荐、详情、点播有缓冲 |
| Android TV 16，API 36 | 23/23 | 6/6 | 2/2 | 只读模拟器内从 versionCode 178 覆盖安装到 215 并冷启动 |

各列分批运行。插桩在 Debug 下执行，覆盖时间表本地日期、配对保存与撤销、主页启动、视频能力、时间表交互、手机遥控按键和启动资源。播放器使用仓库内 854×480、24 fps 的 H.264 样片。新增两项测试通过实际的 BvVideoPlayer 绑定 SurfaceView 和 TextureView，分别要求至少渲染 24 帧，避免只凭播放进度判断。API 23 另在 1280×720 下用方向键滚动到最右侧设置入口。

## 在线验证及限制

- API 23 的首个调试样本遇到 AVC 输出缓冲区分配失败，后续源超时。正式包另一个 1080p 样本也触发 AVC 解码失败，现有回退逻辑改用同分辨率 HEVC，退出时 Media3 记录渲染 976 帧，丢帧 0，详情页续播位置 00:33。
- API 28 有视频源 TLS 握手超时。另一个正式包样本以 1080p HEVC 出画并渲染 45 帧，随后缓冲。未验证持续流畅播放。
- 同时运行 Debug 和 Release 时在 API 23 和 28 观察到端口占用引发的 BindException。两包的手机遥控服务都使用 8278，先停止另一包再启动通过。未调整端口、配对协议或网络策略。
- 未验证 Android 7/8、实体电视、真实 HDR 或杜比视界输出、直播和长时间稳定性。模拟器结果不能证明真机帧率。

## 构建与复测

针对 PgcTimelineViewModel、RemotePairingStore、VideoCapability 和 PlaybackSelection 的 53 项 JVM 测试通过。Android Lint 为 0 错误、143 警告、7 提示。应用主源码、应用与播放器插桩源码的 ktlint 检查通过。

本机使用 `-PprivateFonts=true` 验证正式包。通过 aapt、apksigner 和项目 verify_apk.py 确认最低 API 23、V1 和 V2 签名、包名与证书和改动前一致。测试包 SHA-256 为 `4c59679d7c671aa50ca4112c2936959b7ccb3df08dc09ed135a1780d277aeb3b`。

指定测试模拟器的 ANDROID_SERIAL，在项目根目录执行以下命令可复测两组插桩。测试前关闭模拟器中正在运行的另一版本，避免端口冲突。

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest :player:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/*.apk
adb install -r app/build/outputs/apk/androidTest/debug/*.apk
adb install -r player/build/outputs/apk/androidTest/debug/*.apk
app=dev.frost819.newbv.app
adb shell am instrument -w -e class \
  "$app.AndroidCompatibilityTest,$app.MainActivityTest,$app.util.MediaCodecVideoCapabilityProviderTest,$app.ui.screen.pgc.PgcTimelineContentTest,$app.remote.AppRemoteKeyDispatcherTest,$app.branding.SplashBannerResourceTest" \
  io.github.mr5.biliwave.debug.test/dev.frost819.newbv.app.CustomTestRunner
adb shell am instrument -w -e class dev.frost819.newbv.player.ExoMediaPlayerStreamTest \
  dev.frost819.newbv.player.test/androidx.test.runner.AndroidJUnitRunner
```
