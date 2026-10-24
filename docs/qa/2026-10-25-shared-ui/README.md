# 共享 UI 组件迁移 · 2026-10-25

共享实现位于 `ui/component/design/BiliControls.kt`，尺寸、间距、圆角与状态标记位于 `core/theme/BiliWaveDesign.kt`。普通按钮、次要按钮、分类/多选、标签和图标按钮集中处理触控、遥控器、无障碍、禁用状态与反色焦点。收藏夹、投币和播放器互动面板复用统一面板；设置、搜索、个人页、直播/热门空态与卡片操作迁移共享控件。已有导航、媒体卡片和多级菜单保留专用布局，复用状态规则。

AGENTS.md、`docs/UI_COMPONENTS.md` 与项目 `.agents/skills/biliwave-ui/` 说明新增与迁移要求，审计已接入 CI。平台输入保持 IME/光标行为；无默认外观的窗口壳保留焦点/模态规则，面板统一复用共享实现。

## 验证

- 全量应用 JVM 单元测试 974 项通过。
- 模拟器 emulator-5554 / API 36 原生 UI 回归 119 项通过；完整类清单见 `native-test-classes.json`。覆盖新共享组件的焦点/选择分离、真实内边距、禁用防写、深浅主题及首次点击；以及收藏夹草稿与确认、详情页、搜索 IME、卡片操作、设置恢复与播放器弹出菜单。
- 组件审计 0 个裸旧式控件；1 个平台输入和 8 个共享面板窗口壳为信息项。18 项永久审计单元测试通过。
- app/core ktlint、app detekt、Debug 与插桩 APK 构建通过。
- 项目 skill 使用官方 quick_validate 校验通过。YAML 校验依赖仅安装在 `/private/tmp/biliwave-skill-deps`，未改系统 Python。
- 本轮没有运行电视播放性能采样，也没有宣称全部专用布局已逐像素对照。UI 自动化仅用模拟器与假数据，没有账号互动写操作。

原始结果保存在同目录。部署签名包与设备核验另保存在本地 releases 目录。
