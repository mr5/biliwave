# UGC 分类切换 JVM 对照实验

目标：验证分类来回切换是否重复请求、是否同步清空当前可见列表，以及正确分类数据何时可见。这个实验衡量确定性的请求与状态行为，**不测实际 UI 帧率、按键响应、CPU、内存或真实网络耗时**。

## 实验实现

- 测试：`UgcCategorySwitchBenchmarkTest`；baseline fixture 冻结 `aaa7db9` 的完整 `UgcViewModel`，仅改包名、移除 Hilt/Inject 注解和对应 imports，并进行格式化。原始源 SHA-256 为 `c572bf9180607ca7cf2312dcb846c7e6147c1a032d4548ce7c4ba761b3f61c79`。生产组直接实例化当前真实 `UgcViewModel`。
- 两组同一 MockK 仓库模型，每次调用固定延迟 **250 虚拟毫秒**，每类固定 24 条无封面网络请求的本地数据，无下一页、无登录写操作。
- 每组先执行 1 个完整预热轮，再分别采样 3 轮。每轮新建 VM，预先等待“动画 → 游戏 → 动画”完成，保证两个类别都访问过；随后连续切换游戏/动画 10 次，每次等待协程完全空闲。
- 保留预热原始数据。每个测量步骤记录请求数增量、切换同步返回后是否空列表、正确分类内容可见虚拟毫秒，以及数据条数；验证响应中的 aid 全部属于目标分类。
- 每轮单独记录预置阶段请求数。两组预置请求数允许不同，因为缓存本身就是被测行为；测量区间使用相同 10 次切换，初始化和预置请求不计入测量区间。

## 运行与原始记录

已执行并归档 [首轮对照结果](runs/2026-10-25-ugc-category-switch-jvm/paired-run-1/RESULTS.md)。复现命令：

```sh
JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home \
  ./gradlew --offline :app:testDebugUnitTest \
  --tests 'dev.frost819.newbv.app.viewmodel.ugc.UgcCategorySwitchBenchmarkTest'
```

每次运行在 JVM 临时目录中新建 `biliwave-ugc-switch-*`（兼容 macOS 和 CI Linux），不覆盖旧结果。测试标准输出 `UGC_CATEGORY_SWITCH_BENCHMARK_OUTPUT` 给出目录；含 `metadata.json`、`samples.json`（6 条采样及每步数据）、`warmups.json`（两条）、`instrumentation.txt`。metadata 记录 UTC、JVM/主机、baseline 原始与 fixture、生产和基准源码 SHA-256。instrumentation 仅写测试结局，**完整 Gradle 原始输出须另行留存**。测试失败也尽力保存已完成轮次。

主代理归档到 `runs/YYYY-MM-DD-ugc-category-switch-jvm/` 的独立运行目录，并附完整 runner 输出、Git HEAD/工作区状态和结果表（每组中位数与范围）。此实验在同一 JVM 内对照冻结与当前实现，因此 `samples.json` 按 variant 区分两组；不生成 APK，设备、字体和 UI 帧样本记“不适用”，不伪造 before/after APK 证据。

## 限制与待测

虚拟时间由测试调度器推进，250ms 是注入的固定请求延迟；缓存可见为 0 虚拟毫秒仅代表同步状态命中，不能解释为实际 0ms 用户响应。该顺序场景等待每次请求完成，不涵盖快速取消、超时和过期响应，后者由 `UgcViewModelTest` 的 mock 回归覆盖。仅测两个已访问分类，不能推断首次访问或超过缓存容量时都无需请求；也不测列表布局、滚动、焦点动画、图片加载与生命周期恢复。真实 Compose/设备帧性能及 Release 真机验收仍待单独对照，不据此宣称实际 FPS 或电视流畅度改善。
