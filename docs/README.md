# BiliWave 文档

想在电视上开始使用？请先看[安装与使用指南](GUIDE.md)。这里也有[数据与隐私说明](PRIVACY.md)和[问题反馈入口](https://github.com/mr5/biliwave/issues/new/choose)。

## 开发与维护

| 想做什么 | 从这里开始 |
| --- | --- |
| 在本机构建、安装和测试 | [开发指南](DEVELOPMENT.md) · [贡献指南](../CONTRIBUTING.md) |
| 本地门禁与 CI | [统一检查入口](DEVELOPMENT.md#统一检查入口) · [静态分析](STATIC_ANALYSIS.md) · [增量覆盖率](COVERAGE.md) · [依赖与 SBOM](SUPPLY_CHAIN.md) |
| 修改接口或页面状态 | [数据流与接口](DEVELOPMENT.md#数据流与接口) · [测试边界](DEVELOPMENT.md#测试边界) |
| 调整电视布局、图标或遥控器焦点 | [UI 组件规范](UI_COMPONENTS.md) · [品牌资源](BRANDING_RESOURCES.md) |
| 修改手机遥控网页 | [网页源码与验证](../tools/remote-input-web/README.md) |
| 调整播放器或弹幕 | [播放与弹幕回归](DEVELOPMENT.md#播放与弹幕回归) · [弹幕引擎](../danmaku-engine/README.md) |
| 修改存储或设置 | [数据迁移与覆盖升级](DATA_MIGRATIONS.md) |
| 评估流畅度 | [性能记录与复现](performance/README.md) |
| 准备发布 | [签名、发布与更新](RELEASING.md) · [许可与源码核验](LICENSING.md) · [安全反馈](../SECURITY.md) |

## 历史资料

[上游需求](PRD.md)和[开发计划](开发计划.md)记录早期设计，可能包含已经替换的页面、功能或本地参考目录。[发布摘要](../.github/release-notes/)、[审计记录](audits/)和[设备测试](qa/)反映各自当时的版本。已把部分历史记录中的本机路径改为相对路径，局域网地址替换成示例地址。当前可供安装的文件以[稳定版发布页](https://github.com/mr5/biliwave/releases/latest)为准。
