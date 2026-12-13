# 静态分析与存量告警

仓库保留历史问题的明细。新增问题先修复，已有问题解决后同时删除对应条目。不要为通过 CI 更新摘要、压低严重级别或扩大排除范围。

## 日常检查

改动单个模块时可限定 Gradle 任务。完整检查在仓库根目录运行，PR 比较使用目标分支的提交。

```sh
./gradlew ktlintCheck detekt lintStandardDebug lintLegacyDebug lintDebug
python3 .github/scripts/check_android_lint.py
python3 .github/scripts/check_baselines.py "$BASE_SHA"
```

- [detekt](../config/detekt.yml) 区分生产逻辑、测试夹具与声明式布局。Compose 布局允许较长的参数表、函数和嵌套，仍检查分支复杂度及异常处理。收编的弹幕源码继续参与检查，生成代码不在源码目录内。
- Android Lint 保留完整报告。所有错误阻断构建，提示与随远程索引变化的版本建议只在报告展示。其余警告按模块、变体、规则、相对路径和源码片段比对，保留重复次数。单纯移动行号不产生差异。报告缺失也会失败。
- 基线按条目比较，删除旧条目不能抵扣新增条目。首次引入规则时只放行目标分支尚无 Android Lint 检查脚本且与首批清单摘要完全一致的变更。合并后可移除这段过渡检查。

## 清理过期记录

Android Lint 检查同时报告已解决条目。先生成上述全部报告，再用 `python3 .github/scripts/check_android_lint.py --update` 刷新各模块的 `config/lint/baseline.txt`。核对差异，只保留删除项。

以下命令会覆盖模块的 ktlint 和 detekt 基线。仅在无待保留的基线改动时运行，检查生成的差异，不提交空白文件。

```sh
./gradlew detektBaseline ktlintGenerateBaseline
python3 .github/scripts/check_baselines.py --generated
```

最后一步与当前 HEAD 比较。发现失效条目时会失败，提交删除后再比对。定期在独立检出上做这项检查，避免日常验证重复扫描。
