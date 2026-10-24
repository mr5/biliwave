# 一级页面返回、发现分类与固定键盘

## 修改

- Main 一级列表注册真实纵向状态。非顶部返回先移焦主导航并 scrollToItem(0)/scrollTo(0)；途中重复返回被消费，旧退出计时清除；到顶后首次返回才提示再次退出。页面切换与离场组合隔离，后台取消回顶任务。
- 发现页状态携带当前分类；保留当前及最近两个类别列表/分页游标，旧响应不覆盖新类别。切换直接回顶，详情返回保持原位置；分页观察当前状态，错误不会持续自动重试。
- 内置键盘不再依赖 IME inset 隐藏；上下各一排清除/删除/空格/搜索，入口在顶部搜索。保留 TextField、候选组词、光标与选区；删除不拆 UTF-16 代理项。

## 验证记录

- [首次完整构建](gradle.txt)：987 项 JVM 测试通过；app ktlint/detekt 与 core ktlint 通过。
- UI 组件审计零违规，18 项 Python 审计测试通过。
- [首轮原生输出](native-initial-failure.txt)：37 项，36 通过；恒真 IME 返回放行测试失败。保留失败证据，修复后另存结果，不能据首轮宣布全部通过。
- 分类缓存 [JVM 前后对照](../../performance/runs/2026-10-25-ugc-category-switch-jvm/paired-run-1/RESULTS.md)：固定虚拟网络延迟，非真实 UI 帧率。
- 本轮没有执行真实账号的点赞、投币、收藏或稍后再看写操作，没有切换/关机真机页面。

## 最终验证

- [最终原生回归](native-final.txt)：37/37 通过，包含真实 BackHandler + 网格到顶后首按/次按退出验证，以及键盘上下两排动作布局、选区编辑、IME composing 与恒真 inset 返回放行。
- [最终静态检查](final-check.txt)：app ktlint/detekt 通过。
- 首轮 IME 失败的 [焦点诊断](ime-focus-diagnostic.txt) 确认 clearFocus 后编辑框仍聚焦；修复为关闭 IME 后显式 requestFocus 到顶部搜索按钮，再验证第二次返回到达根处理器。
- 基准临时目录改用 JVM 系统临时目录，另跑通过，兼容 Linux CI；原始对照另存 paired-run-2，保留第一轮数据。
- 真机安装与版本签名信息由本地 release metadata 另记；本轮没有采集真实 TV UI 帧率。

