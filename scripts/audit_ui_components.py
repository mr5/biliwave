#!/usr/bin/env python3
"""Audit production UI for direct Material interaction constructors/imports.

This is a lexical guard, not a Kotlin parser. Layout primitives and custom
Surface/Popup focus behavior require the manual review in docs/UI_COMPONENTS.md.
"""
from __future__ import annotations

import argparse
from dataclasses import dataclass
from pathlib import Path
import re

PACKAGES = ("androidx.compose.material3", "androidx.tv.material3", "androidx.compose.material")
CONTROLS = {
    "Button", "OutlinedButton", "TextButton", "ElevatedButton", "FilledTonalButton",
    "IconButton", "OutlinedIconButton", "FilledIconButton", "FilledTonalIconButton",
    "FilterChip", "SuggestionChip", "AssistChip", "InputChip", "Chip",
    "AlertDialog", "Checkbox", "TriStateCheckbox", "RadioButton",
    "Slider", "RangeSlider", "Switch", "ModalBottomSheet", "DropdownMenuItem",
}
INPUTS = {"TextField", "OutlinedTextField"}
SHELLS = {"BasicAlertDialog"}
SYMBOLS = CONTROLS | INPUTS | SHELLS
IMPORT = re.compile(r"(?m)^\s*import\s+([\w.]+\*?)(?:\s+as\s+(\w+))?")
CALL = re.compile(r"\b([A-Za-z_]\w*(?:\.[A-Za-z_]\w*)*)\s*\(")


def code_only(source: str) -> str:
    """Mask comments and literals while preserving offsets and line numbers."""
    result = list(source)
    i = 0
    while i < len(source):
        start = i
        if source.startswith("//", i):
            end = source.find("\n", i)
            i = len(source) if end < 0 else end
        elif source.startswith("/*", i):
            depth = 1
            i += 2
            while i < len(source) and depth:
                if source.startswith("/*", i):
                    depth += 1
                    i += 2
                elif source.startswith("*/", i):
                    depth -= 1
                    i += 2
                else:
                    i += 1
        elif source.startswith('"""', i):
            end = source.find('"""', i + 3)
            i = len(source) if end < 0 else end + 3
        elif source[i] in {'"', "'"}:
            quote = source[i]
            i += 1
            while i < len(source):
                if source[i] == "\\":
                    i += 2
                elif source[i] == quote:
                    i += 1
                    break
                else:
                    i += 1
        else:
            i += 1
            continue
        for pos in range(start, min(i, len(source))):
            if source[pos] != "\n":
                result[pos] = " "
    return "".join(result)


@dataclass(frozen=True)
class Finding:
    """One direct Material use, with its source location and severity."""
    path: Path
    line: int
    kind: str
    symbol: str


def scan_file(path: Path) -> list[Finding]:
    """Resolve explicit imports/aliases, wildcard imports, and qualified calls."""
    code = code_only(path.read_text(encoding="utf-8"))
    findings: list[Finding] = []
    names: dict[str, str] = {}
    wildcards: list[str] = []
    for match in IMPORT.finditer(code):
        qualified, alias = match.groups()
        package, _, symbol = qualified.rpartition(".")
        if package not in PACKAGES:
            continue
        if symbol == "*":
            wildcards.append(package)
            findings.append(Finding(path, code.count("\n", 0, match.start()) + 1, "IMPORT", qualified))
        elif symbol in SYMBOLS:
            names[alias or symbol] = qualified
            if symbol in CONTROLS:
                # Imports alone also catch stale dependencies after migration.
                line = code.count("\n", 0, code.find("import", match.start())) + 1
                findings.append(Finding(path, line, "IMPORT", qualified))
    surface_names = {"BiliDialogSurface", "dev.frost819.newbv.app.ui.component.design.BiliDialogSurface"}
    for imported in IMPORT.finditer(code):
        qualified, alias = imported.groups()
        if qualified == "dev.frost819.newbv.app.ui.component.design.BiliDialogSurface":
            surface_names.add(alias or "BiliDialogSurface")
    has_shared_surface = any(
        match.group(1) in surface_names for match in CALL.finditer(code)
    )
    for match in CALL.finditer(code):
        name = match.group(1)
        # A local composable named FilterChip is not a Material constructor.
        if re.search(r"\bfun\s*$", code[max(0, match.start() - 32):match.start()]):
            continue
        qualified = names.get(name, name)
        if "." not in qualified and wildcards and name in SYMBOLS:
            # A locally declared function shadows the wildcard import.
            if re.search(r"\bfun\s+" + re.escape(name) + r"\s*\(", code):
                continue
            qualified = wildcards[0] + "." + name
        package, _, symbol = qualified.rpartition(".")
        if package not in PACKAGES or symbol not in SYMBOLS:
            continue
        if symbol in SHELLS:
            # The platform window has no visual style; its content must use our panel.
            kind = "PLATFORM" if has_shared_surface else "MISSING_SHARED_SURFACE"
        else:
            kind = "INPUT" if symbol in INPUTS else "CALL"
        findings.append(Finding(path, code.count("\n", 0, match.start()) + 1, kind, qualified))
    return findings


def main() -> int:
    """Print reviewable findings and optionally fail for bare interaction use."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Exit 1 on raw controls/imports")
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[1], help="Repository root")
    args = parser.parse_args()
    root = args.root.resolve()
    source = root / "app/src/main/kotlin/dev/frost819/newbv/app/ui"
    if not source.is_dir():
        parser.error(f"Production UI directory missing: {source}")
    findings: list[Finding] = []
    for path in sorted(source.rglob("*.kt")):
        if "component/design" in path.relative_to(source).as_posix():
            continue
        findings.extend(scan_file(path))
    for finding in findings:
        print(f"{finding.path.relative_to(root)}:{finding.line}: {finding.kind} {finding.symbol}")
    violations = sum(item.kind not in {"INPUT", "PLATFORM"} for item in findings)
    inputs = sum(item.kind == "INPUT" for item in findings)
    shells = sum(item.kind == "PLATFORM" for item in findings)
    print(f"Raw controls/imports: {violations}; platform inputs: {inputs}; shared-surface window shells: {shells}.")
    print("Surface/Dialog/Popup and custom focus layouts: review docs/UI_COMPONENTS.md manually.")
    return 1 if args.check and violations else 0


if __name__ == "__main__":
    raise SystemExit(main())
