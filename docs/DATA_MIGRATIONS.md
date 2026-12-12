# 用户数据与升级规范

本规范只覆盖 BiliWave 当前应用包的版本升级。正式包为 `io.github.mr5.biliwave`，Debug 包为 `io.github.mr5.biliwave.debug`；两者沙箱独立，不能将 Debug 的新安装误认为正式版数据丢失。字体变体在同一构建类型下使用同包名、同签名，覆盖时沿用数据。

## 当前格式基线

| 数据 | 位置（相对应用私有目录） | 当前格式 |
|---|---|---|
| 多账户、凭据、搜索历史 | `databases/AppDatabase.db` | Room schema 4 |
| 当前登录状态、凭据副本、播放/外观/弹幕/导航等偏好 | `files/datastore/Settings.preferences_pb` | `settings_storage_version=1` |
| 手机配对、令牌摘要、设备名、配对与使用时间 | `shared_prefs/phone_input_pairing.xml` 的 `devices` JSON | version 1 |

账号凭据也存在 DataStore 中，不能把它当成只含外观设置的非敏感文件。观看历史、收藏和关注等业务数据通过服务端接口同步。本地存储未额外加密，不提供设置导入导出或跨包数据搬迁。

## 设置迁移

`SettingsMigrations` 是设置转换的唯一入口，Prefs 初始化前执行。此前已发布的无版本设置定义为0；0→1保留所有已有键，仅补格式标记，并兼容此前弹幕总开关转换。已经有独立总开关的用户，其开关与空过滤列表保持原样；旧的空类型列表仍保留原来的关闭含义。新装维持既有默认值。

迁移在同一个 DataStore updateData 中按顺序完成转换与版本提交，异常不提交半成品。成功后才初始化 Prefs 缓存。遇到未来格式版本拒绝打开，不重置文件；相同版本的重复启动不重复迁移。后续转换只能追加，不删除已发布步骤或改写旧步骤的含义。

## 数据库迁移

当前提交的4.json为现有正式应用的数据库基线，不需要为本次发布虚增版本或造一次空迁移。生产入口统一从 `AppDatabaseMigrations` 注册真实结构迁移；当前注册表为空。后续改表必须增加版本、保留4.json并新增schema及迁移测试。未知版本拒绝打开，保留原文件；不得启用破坏性回退。

测试从当前提交schema创建包含虚构账号auth、锁与中文搜索记录的磁盘库，再通过生产入口打开；另外覆盖重开与自增序列保留，以及未来版本降级拒绝且原数据仍在。它们不代表已经实现任何尚不存在的4→5转换。

## 配对格式

`RemotePairingStore` 先读取格式版本再解析记录。同版本新增可选字段必须有缺省值，读写保留未知根与设备字段。lastUsedAt缺失时保持null，使用时补齐，不影响授权或FIFO顺序。只有持久化成功后才替换内存授权状态。

未知未来版本、非法结构、损坏JSON或超限原文不授权、不允许后续写入覆盖。恢复应由支持该格式的版本或明确的恢复流程处理，不自动丢弃原数据重新配对。未来改变鉴权或字段含义时必须升版本并在迁移入口新增经过测试的转换。

## 备份和恢复边界

当前关闭系统自动备份，并在旧系统备份规则及Android12+的云备份、设备转移分支中显式排除存储域。原因是设置文件本身也含登录凭据，不能只排除数据库。该策略不清理已经存在的系统备份；不声称OEM设备转移已全部实机验收。正常同包覆盖升级保留私有数据，卸载或清除数据仍会删除本地数据。

将来需要可迁移的设置备份时，应先分离可导出的用户偏好与账号/配对凭据，定义白名单、格式版本和导入失败保留规则，再实现用户主动导出/导入。不得直接导出整个私有目录。

## 验证与发布

- `:data:testDebugUnitTest`：设置迁移、原有偏好回归、当前数据库基线与未知版本保护。
- `:app:testStandardDebugUnitTest --tests '*RemotePairingStoreTest' --tests '*RemoteInputServerTest' --tests '*BackupRulesTest'`：配对持久化、授权服务及两代备份规则。
- CI固定运行迁移、弹幕兼容、数据库、配对与备份检查后才构建发布包。
- 真机覆盖升级必须保持包名与签名，不卸载、不清数据、不自动恢复默认；Debug并排安装使用独立设置和登录状态。

实现依据：[DataStore原子更新](https://developer.android.com/topic/libraries/architecture/datastore)、[Room数据库迁移](https://developer.android.com/training/data-storage/room/migrating-db-versions)、[Android备份规则](https://developer.android.com/identity/data/autobackup)。

## 稳定版更新检查

在原 DataStore 中添加 `auto_check_update`（布尔，默认开启）和 `last_update_check`（长整数，毫秒，默认 0）。只增加可缺省字段，无需更改数据库或迁移已有偏好。正式版每天最多成功自动检查一次，手动检查不受该时间戳限制。历史 BiliWave 字体变体可由同包名、同签名的后续系统字体包覆盖。
