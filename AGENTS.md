# BiliWave 协作约定

按任务查阅[开发指南](docs/DEVELOPMENT.md)和[专题索引](docs/README.md)。上游需求和旧验收记录只作历史参考。

代码能说明的实现细节无需抄录，能自动检查的规则交给 lint、测试或 CI 执行。本文只保留需要人工判断的全局约束和必要的文档入口。

## 全局约束

- 保持单 Activity（系统要求除外）、类型安全的 Navigation Compose 路由和 Hilt 注入。点播与直播统一用 Media3，不引入其他播放器或 DI 框架，不用手写单例替代注入。
- 不引入代理、区域解锁、Ali CDN 替换、Firebase 或 Google Services。崩溃记录默认留在本地，上报仅限可选的自建服务。
- 同时支持主版和 Android 5 兼容版。新 API 按系统版本和设备能力启用，保留主版体验。非升级任务不改工具链版本。
- 覆盖升级必须保留账号、设置和手机配对。涉及存储、备份、包名或签名时先读[迁移规范](docs/DATA_MIGRATIONS.md)。禁止用卸载、清数据、恢复默认或擅自降级解决升级问题。
- 真实凭据、密钥和个人信息不得进入代码、日志、截图、测试夹具或 CI 产物。
- 设备测试不得唤醒待机电视或打断用户操作。测试后保持电源状态，除非用户本次明确要求待机。

## 按任务执行

- 新增、迁移或审查电视 UI 时使用 [biliwave-ui](.agents/skills/biliwave-ui/SKILL.md)，遵守[组件与焦点规范](docs/UI_COMPONENTS.md)。性能改动先按[基准规范](docs/performance/README.md)留存对照。
- 新增行为和缺陷修复都要补测试。按[验证指南](docs/DEVELOPMENT.md#按改动选择验证)检查受影响范围，说明结果和未测项。提交与合并遵循[贡献指南](CONTRIBUTING.md)。
