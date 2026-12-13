# 发布依赖和许可检查

Gradle 按版本解析主版和兼容版的 Release 运行时依赖及脱糖输入。清单包含传递依赖，不会把调试工具、测试库、BOM 约束或内部项目模块算作外部二进制。许可核对和生成报告可以独立于 APK 打包执行。

```sh
./gradlew :app:standardReleaseInventory :app:legacyReleaseInventory
python3 .github/scripts/sbom.py standard
python3 .github/scripts/sbom.py legacy
```

报告位于 `build/reports/sbom/{standard,legacy}.cdx.json`，采用 [CycloneDX 1.5 JSON](https://cyclonedx.org/docs/1.5/json/)。每个外部组件包含解析后的 Maven 坐标、PURL、原始构建输入的 SHA-256 和登记的 SPDX 许可表达式。若用于正式发版，在同一次 Gradle 调用中执行对应变体的 Inventory 和 assemble 任务，确保版本及输入一致。

## 新增或升级依赖

1. 比较 `app/build/reports/inventory/<platform>.json`，核对新增、变更和移除的坐标。更新 Gradle 校验元数据时独立核实二进制来源及校验值。
2. 对照**该版本**的 POM、父 POM、随包许可和上游声明，更新[许可登记表](../config/release-licenses.json)。登记精确到版本，涵盖传递依赖。两版都已移除的坐标应一并删除。初始登记取自本机解析版本的 POM 及父 POM，`javax.annotation-api` 的 CDDL 版本采用 JAR 内的 `META-INF/LICENSE.txt`。
3. 检查器允许已登记的 MIT、Apache-2.0 和 BSD-3-Clause。其他许可需要单独审查和按模块限定。Jellyfin 解码器和 Conscrypt 只能用于兼容版。新增本地二进制依赖或同一坐标有多个不同制品时，须先补充追踪逻辑。按[许可核验](LICENSING.md)更新对应源码说明及随包许可。
4. 运行两版检查和 `python3 -m unittest discover -s .github/scripts -p 'test_sbom.py'`。手机遥控网页只使用开发工具，新增运行时包时检查会失败，须先给打包和清单生成流程补充 npm 依赖及许可追踪。

清单描述 Gradle 解析的发布输入。R8 可能裁剪部分代码。源码收编的 AkDanmaku、手工引入的资源、字体、证书及原生库内部组成仍须对照[第三方说明](../THIRD_PARTY_NOTICES.md)人工核验。脚本检查登记和适用范围，无法替代来源和授权审查。
