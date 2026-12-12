---
name: biliwave-ui
description: 在 BiliWave Android TV 项目实现、迁移或审查 UI 组件时使用，统一按钮、分类、弹窗、焦点、选中状态与间距，并执行项目组件审计。适用于界面开发和遗留样式整改，不用于无 UI 改动的播放内核或接口工作。
---

# BiliWave UI

在项目内工作，以仓库根目录的 `AGENTS.md` 为入口。根目录包含 `app/`、`core/`、`docs/`；本 skill 位于 `.agents/skills/biliwave-ui/`。用户本轮明确选择优先于默认规范。

## 先选共享组件

读取 [组件规范](../../../docs/UI_COMPONENTS.md)，查看实际实现：

- `app/src/main/kotlin/dev/frost819/newbv/app/ui/component/design/BiliControls.kt`
- `core/src/main/kotlin/dev/frost819/newbv/core/theme/BiliWaveDesign.kt`

普通动作使用 `BiliButton` / `BiliOutlinedButton`，图标动作使用 `BiliIconButton`；有持久选中状态的分类与多选使用 `BiliChoiceChip`，无状态标签入口使用 `BiliSuggestionChip`。普通弹窗使用 `BiliModalDialog`；必须保留平台窗口焦点/模态规则时，保留窗口壳并用 `BiliDialogSurface` 统一面板。

组件能满足需求时直接复用。缺少通用能力时优先扩展设计层，避免业务页重新导入 Material 默认交互控件或另写同款 Surface。卡片、导航、播放器浮层、滚动分集/评论保留专用布局，复用颜色、尺寸和状态规则；不要为了统一组件改掉必要的路由、遥控器焦点链或多级菜单定位。IME 输入基础保留平台行为。

## 改动时的关键约束

- 从 `BiliWaveDesign` 取尺寸、圆角、内边距与焦点缩放，字体继承应用主题，使用系统字体。
- 持久选中与焦点是两个状态：离开焦点后仍显示选中；聚焦反色时仍能辨认选中标记。子 Text/Icon 默认继承内容色，避免焦点白底白字。
- 文本和头像等实际内容也要留 padding；检查首尾项、长中文、滚动底边与外扩焦点是否被裁切。先逐类代码走查，再针对关键状态做必要截图；截图比较使用相同内容并检查页面底部。
- 基础组件内统一遥控器、触控和无障碍点击回调，业务页不要重复叠加同款点击处理。disabled/pending 必须阻止写操作，不能只换颜色。
- 弹窗初始焦点在弹窗内容挂载后请求，避免在父窗口提前 requestFocus。整行设置开关保留一个可聚焦操作，避免嵌套开关抢焦点。
- 多选弹窗区分草稿、确认与取消；成功后同步真实状态，失败保留可重试状态。不要让 UI 样式迁移改变业务提交语义。
- 最低系统版本按 `AppConfiguration.minSdk` 执行，高版本保留原有能力。减少动画偏好应生效，静态控件不创建持续动画。性能变化按 `docs/performance/README.md` 留基准，不能把模拟器结果当真机结论。

## 验证与交付

从仓库根目录运行：

```sh
python3 scripts/audit_ui_components.py --check
python3 -m unittest discover -s scripts -p 'test_audit_ui_components.py'
```

结合改动运行相应 Kotlin 编译、ktlint/detekt 和已有 UI 回归。新通用交互重点验证首次点击、焦点/选中分离、禁用防写、深浅主题，以及弹窗确认/取消；不要为纯可逆外观变更堆叠镜像实现的测试。脚本只做词法审计，零违规不等于所有专用布局已完成视觉验收。

记录修改的共享组件、迁移范围、保留专用布局的理由及实际验证范围。不要声称未执行的设备或截图对照已经通过。安装、发布与设备操作遵循当前会话的实际授权；本 skill 不新增外部操作权限，不接管用户正在使用的电视。
