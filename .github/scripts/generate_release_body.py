#!/usr/bin/env python3
"""生成 GitHub Release 的正文（release notes）。

约定：发版前将面向用户的摘要写在
`.github/release-notes/<tag>.md`，CI 读取后拼接「全部提交」与
Full Changelog 链接作为 Release 正文；摘要文件缺失时仍提供安装说明与源码链接。

用法（CI 中由 release.yml 调用）：

    GITHUB_REF_NAME=v1.1.0 \
    GITHUB_REPOSITORY=mr5/biliwave \
    python3 .github/scripts/generate_release_body.py release_body.md

说明：仓库提交多为直接 push（无 PR），GitHub 的 generate_release_notes
只会输出一个 compare 链接，故改为从提交信息生成。
"""

from __future__ import annotations

import os
import re
import subprocess
import sys

# 按 conventional commit 前缀分组；未识别的归入「其他」
_LABELS: list[tuple[str, str]] = [
    ("feat", "✨ 新功能"),
    ("fix", "🐛 修复"),
    ("perf", "⚡ 性能"),
    ("refactor", "♻️ 重构"),
    ("docs", "📝 文档"),
    ("test", "✅ 测试"),
]
_OTHER_LABEL = "🔧 其他"

# 形如 `feat(player): xxx` / `fix: xxx` / `feat!: xxx`
_COMMIT_PREFIX = re.compile(r"^(\w+)(?:\([^)]*\))?!?:\s*(.+)$")


def _git(*args: str) -> str:
    result = subprocess.run(
        ["git", *args],
        capture_output=True,
        text=True,
        check=True,
    )
    return result.stdout


def _previous_tag(tag: str) -> str | None:
    # A cancelled release may have a Git tag but no public APKs.
    for candidate in os.environ.get("STABLE_RELEASE_TAGS", "").splitlines():
        if candidate != tag and re.fullmatch(r"v[0-9]+(?:[.][0-9]+){2,3}", candidate):
            try:
                _git("merge-base", "--is-ancestor", "refs/tags/" + candidate, tag)
                return candidate
            except subprocess.CalledProcessError:
                continue
    try:
        described = _git("describe", "--tags", "--abbrev=0", f"{tag}^").strip()
    except subprocess.CalledProcessError:
        return None
    return described or None


def _group_commits(subjects: list[str]) -> dict[str, list[str]]:
    label_of = dict(_LABELS)
    grouped: dict[str, list[str]] = {}
    for subject in subjects:
        match = _COMMIT_PREFIX.match(subject)
        prefix = match.group(1) if match else None
        entry = match.group(2) if match else subject
        grouped.setdefault(label_of.get(prefix, _OTHER_LABEL), []).append(entry)
    return grouped


def main() -> None:
    tag = os.environ.get("GITHUB_REF_NAME", "").strip()
    repo = os.environ.get("GITHUB_REPOSITORY", "").strip()
    out_path = sys.argv[1] if len(sys.argv) > 1 else "release_body.md"

    notes_path = os.path.join(".github", "release-notes", f"{tag}.md")

    previous = _previous_tag(tag) if tag else None
    rev_range = f"{previous}..{tag}" if previous else (tag or "HEAD")

    subjects = [
        line
        for line in _git("log", "--no-merges", "--pretty=format:%s", rev_range).splitlines()
        if line.strip()
    ]

    compare_url = (
        f"https://github.com/{repo}/compare/{previous}...{tag}"
        if previous
        else f"https://github.com/{repo}/commits/{tag}"
    )

    source = f"https://github.com/{repo}/tree/{tag}"
    files = f"https://github.com/{repo}/blob/{tag}"
    lines = [
        "## 下载安装包",
        "",
        "展开下方 **Assets（附件）**，只下载一个以 `.apk` 结尾的文件。",
        "",
        "- **Android 6 及以上** 选文件名以 `_release.apk` 结尾的主版。",
        "- **Android 5.0 或 5.1** 选文件名以 `_release-android5.apk` 结尾的兼容版。",
        "",
        f"已安装 BiliWave 的用户可以直接更新，无需卸载。[安装与常见问题]({files}/docs/GUIDE.md)",
        "",
    ]

    if os.path.isfile(notes_path):
        with open(notes_path, encoding="utf-8") as handle:
            summary = handle.read().strip()
        if summary:
            # 电视端的更新弹窗只展示正文开头几行，优先显示本版改动。
            lines[:0] = [summary, ""]

    lines.extend([
        f"[本版源代码]({source}) · [构建方法]({files}/docs/DEVELOPMENT.md) · "
        f"[第三方声明]({files}/THIRD_PARTY_NOTICES.md)",
        "",
        f"Android 5 兼容版按 [GPLv3]({files}/app/src/legacy/assets/licenses/GPL-3.0.txt) 分发。"
        f"[获取配套源码及解码器构建脚本]({files}/docs/LICENSING.md)",
        "",
    ])

    if subjects:
        grouped = _group_commits(subjects)
        lines.extend(["<details>", "<summary>全部提交</summary>", ""])
        for _, label in _LABELS:
            entries = grouped.get(label)
            if entries:
                lines.append(f"**{label}**")
                lines.extend(f"- {entry}" for entry in entries)
                lines.append("")
        others = grouped.get(_OTHER_LABEL)
        if others:
            lines.append(f"**{_OTHER_LABEL}**")
            lines.extend(f"- {entry}" for entry in others)
            lines.append("")
        lines.append("</details>")
        lines.append("")

    lines.append(f"[查看完整改动]({compare_url})")

    with open(out_path, "w", encoding="utf-8") as handle:
        handle.write("\n".join(lines).strip() + "\n")


if __name__ == "__main__":
    main()
