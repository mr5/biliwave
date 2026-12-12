# BiliWave 性能基准记录规范

性能改动先留存基线，再复测；报告必须链接原始数据。代码推断、模拟器测试、真机测试分别表述，缺失数据标记“未测”，不得用零代替。

## 必填记录

每次实验独立保存到 `runs/YYYY-MM-DD-topic/{before,after}/`，禁止覆盖旧运行：

- `metadata.json`：UTC 时间、Git commit/工作区状态、生产源码 SHA-256、基准源码 SHA-256、APK SHA-256、版本、构建类型、字体版本、设备型号/系统/ABI、屏幕尺寸/密度、主机环境、操作脚本、预热及采样参数。
- `instrumentation.txt`：未经裁剪的执行输出，包括失败信息。
- `samples.json`：每次采样数据，保留原始 UI 帧耗时，不只保留百分比。
- 实验报告：问题、假设、唯一改动范围、前后结果、测试结果、局限与待测项。一次改动涉及多个点时，注明结果属于整组修改，不声称拆分归因。

不同 commit 不足以证明不同 APK；源码和 APK 指纹必须一起保留。实验期间的测试代码、格式化等差异也要说明。运行失败、丢样、脚本变化或中断必须记录，不拼接成一次成功实验。

原始数据只能记录性能与设备配置，禁止包含登录凭证、令牌、Cookie、用户内容及播放地址。

## 对照条件

1. 使用同一设备、系统、分辨率、密度、构建类型、字体、输入脚本、采样窗口、编译与缓存状态。模拟器还需固定宿主机和 AVD；变更 GPU/CPU/内存配置须新建基线。
2. 采样期间不同时构建、跑其他测试或操作该设备。注明电源、温度、网络和后台负载等无法控制的因素；不得宣称实验室精度。
3. 每个场景预热后至少重复三次，保留所有结果，报告中位数及范围；遇到明显 JIT/热身漂移，应增加预热与重复次数后再用于发布门槛。
4. 冷启动/热启动、冷缓存/热缓存分组；在线页面 API 等待与本地渲染分开计时。同一视频比较必须固定 aid/cid、编码、分辨率、帧率、弹幕与字幕状态。
5. Debug 合成场景适合定位和回归，不能代替签名 Release 真机验收。真机离线或待机时记录待测，不远程唤醒代替用户验收。

## 指标口径

| 指标 | 口径及限制 |
|---|---|
| UI 帧耗时 | `Window.FrameMetrics.TOTAL_DURATION`；报告样本数、P50/P95/P99。没有绘制帧时为 N/A，不能写成“0ms”或“0 FPS 卡死”。此值不是屏幕完整呈现延迟。 |
| UI 卡顿 | 正式门槛应使用 FrameTimeline/Perfetto 或 Macrobenchmark，结合实际刷新率/deadline；固定 16.67ms 只能作 60Hz 参考，不能称为真实丢帧率。回调丢样须另记。 |
| 主线程 CPU | 同一主线程 `Debug.threadCpuTimeNanos()` 前后差，记录采样实际墙钟时长。CPU ms / 墙钟 ms 仅表示该线程一个核心的占用比例，不是整机 CPU。 |
| 内存 | `Debug.getPss()` 的进程 PSS，单位 KB；包含 instrumentation/JIT，单次差值不能证明泄漏或长期节省。泄漏另做反复进出及稳定后采样。 |
| 视频输出 FPS | 播放器诊断的近 10 秒 Avg/1% Low，记录真实编码器、尺寸、SAR、rendered/dropped 和视频时间段；不是 Compose UI FPS，也不是电视面板刷新率。 |
| 启动/响应 | 明确定义起止点，例如按键→焦点视觉完成、启动 intent→首屏可交互；仅 `am start -W` 不等于首屏可交互。 |

## 当前自动化基准

`FocusPerformanceBenchmark` 使用真实系统时钟、固定 24 张本地卡片，不使用 Compose 测试虚拟时钟，不发网络请求。场景为静态焦点、聚焦呼吸边框、每 100ms 一次的连续焦点切换，各预热 5000ms、采样约 3000ms、重复三次。连续切换直接调用 FocusRequester，衡量 UI 焦点与动画成本，不包含遥控器输入事件分发延迟。

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home
./gradlew --offline :app:assembleStandardDebug :app:assembleStandardDebugAndroidTest
python3 scripts/record_ui_performance.py \
  --serial emulator-5554 \
  --label before \
  --output docs/performance/runs/YYYY-MM-DD-focus/before
# 完成修改、同类型构建后，以 --label after 和新的输出目录复测。
```

脚本仅接受显式指定的模拟器，安装使用 `-r`，不卸载应用，不连接或唤醒电视。构建完成后再启动采样。输出目录存在则拒绝运行，避免覆盖基线。每次产出 9 条样本，否则报错并保留失败日志。

运行完成后使用 `python3 scripts/summarize_ui_performance.py <before目录> <after目录>` 生成汇总；该工具核对设备与工作负载条件，并对基准源码指纹差异显式标记，不会悄悄视为同版脚本。

当前基准未测 GPU 时间、功耗、温度，也未记录 FrameMetrics 回调丢样数，不能据其声称精确 jank/丢帧率。后续真机正式基准需补这些口径与长时间稳定性。

## 页面验收矩阵

整体优化至少覆盖以下路径；代码走查、自动化、性能实测必须分列记录：

- 主导航与所有分类：连续方向键、双击刷新、loading/失败/空状态、刷新不抢焦点。
- 推荐/动态/热门/发现/直播/我的：列表滚动到底、筛选与返回位置、登录与未登录入口。
- 作者/关注/历史/收藏：进入→返回焦点、数据刷新与分页、长列表内存。
- 视频详情：下滑到底→回到顶部、标题安全留白、分 P/标签/评论及弹窗返回。
- 普通与直播播放器：控件显隐、逐级菜单与返回、统一弹幕设置、暂停/切换/退出资源释放。
- 播放性能：同一条横版/竖版视频，1080p/4K、H.264/H.265 分开测；标准 SurfaceView 与兼容 TextureView 分开测。
- 设置/搜索/登录：键盘和遥控器切换、设置立即生效、进入后台后恢复最新状态。

## 接受与回退

首轮只记录趋势，不以一次模拟器结果设全机型绝对门槛。建立稳定 Release 真机基线后，再为对应设备/场景设 P95、响应与内存回归阈值。视觉、焦点或播放比例回归，即使 CPU 下降也不能验收；退回独立变更并保留失败证据。

## 真机补测口径

`record_tv_ui_performance.py` 只在已开机且 BiliWave 位于前台时运行，要求传入与电视安装文件 SHA-256 一致的本地 Release APK，并校验动态页更新作者数量与初始焦点。不会自动唤醒或跳转页面。

同一场景采集三次静止、三次连续焦点切换；预热 5 秒。主线程 CPU 来自 `/proc/<pid>/task/<pid>/stat` 的 user+system ticks，以设备 `CLK_TCK` 换算；设备为 100Hz 时只具备 10ms 计数精度，单个 5 秒窗口的 0 tick 不等于没有 CPU/功耗。墙钟用设备 `/proc/uptime`，采样期间保持开机。

UI 帧记录使用 Android 10 `dumpsys gfxinfo ... framestats`，与模拟器 `Window.FrameMetrics` 分开比较；保留原始输出、过滤采样前已存在的帧，并将导航拆成短窗口，降低环形缓冲截断风险。ADB 脚本的按键时间包含注入开销，不能当作真实遥控器响应延迟。

```bash
python3 scripts/record_tv_ui_performance.py \
  --serial 192.168.2.203:5555 --label before-release \
  --apk /path/to/installed-system-fonts-release.apk \
  --expected-authors 2 \
  --output docs/performance/runs/YYYY-MM-DD-tv/before
```

真实页面会受服务端内容影响。作者数量、焦点位置或版本不同则拒绝启动；若仅保证作者栏一致而未保证下方视频内容一致，报告必须说明，不能声称全页逐像素对照。播放诊断截图单独记录视频标题/aid/cid、时间段、实际分辨率、编码、Avg/1% Low 及证据文件，禁止从 UI 焦点数据推导播放 FPS。

2026-10-24 后续更新：用户已到家，取消自动关机。播放回归脚本默认保持电视电源状态，只有显式传入 `--sleep-on-exit` 且本次得到授权才待机。此前失败记录中的自动待机是旧脚本行为，保留历史，不再作为默认流程。当前不自动切换用户正在使用的电视页面。
