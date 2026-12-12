# Release Notes（发版摘要）

本目录保存各标签发布时的历史说明。旧版的包名、字体选项、系统要求和下载入口可能已经失效。当前安装方式见[使用指南](../../docs/GUIDE.md)。

发版前，在本目录为本版本撰写摘要。文件名如下。

```
.github/release-notes/<tag>.md
```

例如 `v0.1.9.md`。CI 的 `.github/workflows/release.yml` 会调用
`.github/scripts/generate_release_body.py` 读取该文件，作为 GitHub Release
正文的「更新摘要」，并附上折叠的提交列表与 Full Changelog 链接。

## 约定

- 文件名必须与 tag **完全一致**（含 `v` 前缀），CI 才能读到。
- 内容面向用户，按「新功能 / 修复 / 优化」等分组，无需逐条罗列提交；
  提交列表 CI 会自动附上。
- 即使摘要缺失，CI 仍会输出安装说明、对应版本的源码和许可链接及提交列表。
- 摘要文件随 tag 一起提交，保证该版本可复现（`git show <tag>:.github/release-notes/<tag>.md`）。

## 为什么不用 GitHub 自动生成

仓库提交多为直接 push（无 PR），`softprops/action-gh-release` 的
`generate_release_notes` 只会输出一个 compare 链接。故改为由本目录的摘要 +
提交列表生成正文。

模板见 [TEMPLATE.md](./TEMPLATE.md)。
