# BiliWave 私有发布

目标仓库为 `mr5/biliwave`，保持 private。改名后的包名与旧 BV-ATV 不同，首次安装需要重新登录，不会自动继承旧应用数据。发布附件只选择 `BiliWave_` 前缀，排除旧 `newBV_` / `BV-ATV_` 附件和旧包名。

`main` push 生成系统字体 debug artifact；推送已存在提交的 `vX.Y.Z` tag 或手动运行 workflow（输入已有 tag）生成签名系统字体 Release。CI 从不打包私有字体，发布前检查仓库为 private、APK 不含 `private_fonts`、签名有效。重复运行不会覆盖已有同名资产，也不会移动 tag。

## 签名配置

在仓库 Secrets 设置 `SIGNING_PROPERTIES`、`SIGN_KEY`，分别为 `signing.properties` 和同一 `key.jks` 的 base64 内容；配置中的 `releaseStoreFile=key.jks`。两种字体版本必须沿用此签名。密钥、配置和字体均已忽略，不能提交。

## 系统字体版本

以 0.1.4 为例，在 `main` 上完成提交、必要验证，并将发布说明写入 `.github/release-notes/v0.1.4.md` 后，为该提交创建并推送 `v0.1.4` tag。CI 自动构建并发布 `BiliWave_*-system-fonts.apk`，发布正文取自对应 tag 的 release-notes 文件。

如需重试已存在 tag 的构建，可手动运行 Build and Release workflow 并输入 `v0.1.4`。已有同名系统字体资产时，CI 会下载该附件，核验系统字体打包、签名有效性，并与本次独立构建的 APK 比较包名、版本码、版本名及签名证书；全部一致则保留现有附件，不重复上传。校验不通过则失败，需核查资产与构建记录，不自动覆盖。

## 苹果字体版本

苹果字体仅在 macOS 本机显式打包。将字体保留在 `core/src/debug/assets/private_fonts/`，准备同 tag 的系统字体 release APK（可从 Release 下载，也可使用本机预构建产物）后运行：

```sh
scripts/build-private-release.sh v0.1.4 /absolute/path/to/BiliWave_system-fonts.apk
```

脚本要求工作区已提交、HEAD 对应该 tag，并核验两个 APK 的包名、版本码、版本名和签名相同。脚本只构建；确认目标仓库仍为 private 后，显式上传到已有 Release（不使用 `--clobber`）：

```sh
test "$(gh api repos/mr5/biliwave --jq .private)" = true
gh release view v0.1.4 --repo mr5/biliwave
gh release upload v0.1.4 app/build/outputs/apk/release/BiliWave_*-apple-fonts.apk --repo mr5/biliwave
```

## 本机预构建并先发布两个字体版本

也可在同一 tag、同一干净提交上，使用相同签名先在 macOS 本机构建系统字体版，再运行上述脚本构建苹果字体版。系统字体构建需设置与 tag 一致的版本基线，例如：

```sh
export NEWBV_VERSION_BASE=0.1.4
./gradlew :app:assembleRelease -PprivateFonts=false
```

先将系统字体 APK 保留到独立路径，再将其传给 `scripts/build-private-release.sh v0.1.4`，供苹果字体版核验包名、版本与签名。确认私有仓库和两个 APK 校验通过后，可先在 `v0.1.4` Release 发布两个字体附件，正文使用 `.github/release-notes/v0.1.4.md`。

CI 仍会从同一 tag 独立构建系统字体版；若 Release 已有同名系统附件，则下载并执行上述校验，一致后保留现有附件。CI 不构建苹果字体版，也不覆盖已发布附件。

默认 debug 使用本机字体，release 使用系统字体；`-PprivateFonts=true/false` 同时控制打包和运行时选择。更新仓库可用 `-PupdateRepository=owner/repo`、`-PprivateReleaseRepository=true/false` 覆盖。

APK 文件名为 `BiliWave_<code>_<version>_<debug/release>-<system/apple>-fonts.apk`；两个字体版本必须从同一 tag 构建以保持版本码一致。

正式安装包 ID：`io.github.mr5.biliwave`；调试包 ID：`io.github.mr5.biliwave.debug`。
