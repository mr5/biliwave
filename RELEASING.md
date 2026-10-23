# BiliWave 私有发布

目标仓库为 `mr5/biliwave`，保持 private。改名后的包名与旧 BV-ATV 不同，首次安装需要重新登录，不会自动继承旧应用数据。发布附件只选择 `BiliWave_` 前缀，排除旧 `newBV_` / `BV-ATV_` 附件和旧包名。

`main` push 生成系统字体 debug artifact；推送已存在提交的 `vX.Y.Z` tag 或手动运行 workflow（输入已有 tag）生成签名系统字体 Release。CI 从不打包私有字体，发布前检查仓库为 private、APK 不含 `private_fonts`、签名有效。重复运行不会覆盖已有同名资产，也不会移动 tag。

## 签名配置

在仓库 Secrets 设置 `SIGNING_PROPERTIES`、`SIGN_KEY`，分别为 `signing.properties` 和同一 `key.jks` 的 base64 内容；配置中的 `releaseStoreFile=key.jks`。两种字体版本必须沿用此签名。密钥、配置和字体均已忽略，不能提交。

## 系统字体版本

以 0.1.3 为例，在 `main` 上完成提交、必要验证，并将发布说明写入 `.github/release-notes/v0.1.3.md` 后，为该提交创建并推送 `v0.1.3` tag。CI 自动构建并发布 `BiliWave_*-system-fonts.apk`，发布正文取自对应 tag 的 release-notes 文件。

如需重试已存在 tag 的构建，可手动运行 Build and Release workflow 并输入 `v0.1.3`。已有同名资产时上传会失败，应先核查现有资产与构建记录。

## 苹果字体版本

苹果字体仅在 macOS 本机显式打包。将字体保留在 `core/src/debug/assets/private_fonts/`，下载同 tag 的系统字体 release APK 后运行：

```sh
scripts/build-private-release.sh v0.1.3 /absolute/path/to/BiliWave_system-fonts.apk
```

脚本要求工作区已提交、HEAD 对应该 tag，并核验两个 APK 的包名、版本码、版本名和签名相同。脚本只构建；确认目标仓库仍为 private 后，显式上传到已有 Release（不使用 `--clobber`）：

```sh
test "$(gh api repos/mr5/biliwave --jq .private)" = true
gh release view v0.1.3 --repo mr5/biliwave
gh release upload v0.1.3 app/build/outputs/apk/release/BiliWave_*-apple-fonts.apk --repo mr5/biliwave
```

默认 debug 使用本机字体，release 使用系统字体；`-PprivateFonts=true/false` 同时控制打包和运行时选择。更新仓库可用 `-PupdateRepository=owner/repo`、`-PprivateReleaseRepository=true/false` 覆盖。

APK 文件名为 `BiliWave_<code>_<version>_<debug/release>-<system/apple>-fonts.apk`；两个字体版本必须从同一 tag 构建以保持版本码一致。

正式安装包 ID：`io.github.mr5.biliwave`；调试包 ID：`io.github.mr5.biliwave.debug`。
