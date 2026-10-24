# 分类胶囊居中 · 2026-10-25

BiliChoiceChip 原来仅在起始侧保留 16dp 标记占位和 8dp 间距，未选中时标签向尾侧偏移。现改为文字两侧对称留白，选中标记独立定位；标签与控件宽度在选择切换时保持不变。共享 token 与 UI_COMPONENTS.md 同步更新。

验证：模拟器上 11 项相关 UI 测试通过（BiliControlsTest 4、FavoriteFolderDialogTest 7），已有布局测试增加真实标签中心与选择切换宽度不变的断言。app/core ktlint、app detekt、Debug 与插桩包构建通过，组件审计 0 违规。本轮未重复 JVM 全量测试、未运行真机性能采样，未执行真实账号互动。
