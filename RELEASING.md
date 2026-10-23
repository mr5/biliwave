# 私有发布

目标仓库为 `mr5/bv-atv`。`main` push 生成系统字体 debug artifact；推送已存在提交的 `vX.Y.Z` tag 或手动运行 workflow（输入已有 tag）生成签名系统字体 Release。CI 从不打包私有字体，且发布前检查仓库为 private、APK 不含 `private_fonts`、签名有效。重复运行不会覆盖已有同名资产，也不会移动 tag。

在仓库 Secrets 设置 `SIGNING_PROPERTIES`、`SIGN_KEY`，分别为 `signing.properties` 和同一 `key.jks` 的 base64 内容；配置中的 `releaseStoreFile=key.jks`。两种字体版本必须沿用此签名。密钥、配置和字体均已忽略，不能提交。

苹果字体仅在 macOS 本机显式打包。将字体保留在 `core/src/debug/assets/private_fonts/`，下载同 tag 的系统字体 release APK 后运行：

```sh
scripts/build-private-release.sh v0.1.0 /absolute/path/to/system-fonts.apk
```

脚本要求工作区已提交、HEAD 对应该 tag，并核验两个 APK 的包名、版本码、版本名和签名相同。脚本只构建；确认目标仓库仍为 private 后，显式上传到已有 Release（不使用 `--clobber`）：

```sh
test "$(gh api repos/mr5/bv-atv --jq .private)" = true
gh release view v0.1.0 --repo mr5/bv-atv
gh release upload v0.1.0 app/build/outputs/apk/release/*-apple-fonts.apk --repo mr5/bv-atv
```

默认 debug 使用本机字体，release 使用系统字体；`-PprivateFonts=true/false` 同时控制打包和运行时选择。更新仓库可用 `-PupdateRepository=owner/repo`、`-PprivateReleaseRepository=true/false` 覆盖。APK 文件名为 `newBV_<code>_<version>_<debug/release>-<system/apple>-fonts.apk`；两个版本从同一 tag 构建以保持版本码一致。

正式安装包 ID：`io.github.mr5.bvatv`；调试包 ID：`io.github.mr5.bvatv.debug`。
