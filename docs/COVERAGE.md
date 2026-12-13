# JVM 增量覆盖率

在仓库根目录执行。仅检查新增的测试禁用标记和覆盖率排除项时，使用第一条命令即可。完整检查需要两份对应当前源码的报告。

```sh
python3 .github/scripts/coverage_gate.py --policy-only --base main
./gradlew jacocoAggregatedReport jacocoLegacyAggregatedReport
python3 .github/scripts/coverage_gate.py --base main
```

`--base` 接受本地已有的提交或分支。脚本比较该提交与当前检出，包含已跟踪的工作区更改。新文件请先加入 Git。基分支有独立更新时，本地可用 `--base "$(git merge-base main HEAD)"`。只汇总当前两版结果时省略 `--base`。脚本读取现有报告，无法判断本地是否在上次运行后改过源码或只跑了部分测试。

## 判定规则

- 逐变体、逐模块统计 Kotlin 和 Java 的新增及修改行，忽略删除、纯空白改动和 JaCoCo 未标记为可执行的行。同名文件按包名区分。分支覆盖率仅展示。行覆盖率按准确比例判断，默认目标为 80%，`bili-api`、`bili-subtitle` 为 90%，`data` 为 85%。
- JVM 报告未收录的文件单独列出数量及部分文件名。UI 关键交互沿用 60% 的验收目标，另附插桩测试结果，不能用 JVM 比例代替。覆盖率过滤规则集中在根构建脚本，新增排除模式会导致检查失败。
- 默认单测须全部执行。失败、出错、跳过、缺少测试结果或变体报告会使检查失败。新增 `@Ignore` 或 `@Disabled` 需在同一行写出具体原因。需人工操作的真实接口用例留在独立集成测试集中。汇总只列部分失败或跳过的测试名，详细原因在对应模块本地测试报告中查看。

首次接入设备相关逻辑等确有原因暂未达到目标时，在 PR 正文单独写一行 `Coverage-Exception: 模块名 原因及补测方式`，每个模块单独说明。本地可用 `--exceptions-file 路径` 读取相同格式的说明。例外在汇总中保留警告，仅适用于该次检查的对应模块行覆盖率，不会跳过测试或放宽排除规则。
