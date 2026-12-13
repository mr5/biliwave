"""Check PR suppressions or compare regenerated Kotlin baselines with HEAD."""
import argparse
from collections import Counter
from hashlib import sha256
from pathlib import Path
import subprocess
import xml.etree.ElementTree as ET


def entries(xml: bytes) -> Counter:
    root = ET.fromstring(xml)
    if root.tag == "SmellBaseline":
        if root.findall("ManuallySuppressedIssues/ID"):
            raise ValueError("Use generated detekt baselines, not manual suppressions")
        return Counter(item.text for item in root.findall("CurrentIssues/ID"))
    if root.tag == "baseline":
        return Counter(
            (file.attrib["name"], error.attrib["source"], error.attrib["line"], error.attrib["column"])
            for file in root.findall("file")
            for error in file.findall("error")
        )
    raise ValueError(f"Unexpected baseline format {root.tag}")


def read_entries(path: Path, raw: bytes) -> Counter:
    if path.suffix == ".txt":
        return Counter(raw.decode().splitlines())
    return entries(raw)


def snapshot(generated: bool, base: str = "") -> Counter:
    findings = Counter()
    patterns = ["*/config/ktlint/baseline.xml", "*/config/detekt/baseline.xml"]
    if not generated:
        patterns.append("*/config/lint/baseline.txt")
    if base:
        tracked = subprocess.check_output(["git", "ls-tree", "-r", "--name-only", base], text=True).splitlines()
        paths = [Path(p) for p in tracked if any(Path(p).match(pattern) for pattern in patterns)]
    else:
        paths = [path for pattern in patterns for path in Path().glob(pattern)]
    for path in paths:
        raw = subprocess.check_output(["git", "show", f"{base}:{path}"]) if base else path.read_bytes()
        for key, count in read_entries(path, raw).items():
            findings[f"{path}: {key}"] = count
    return findings


def check(base: str, generated: bool = False) -> None:
    current, previous = snapshot(generated), snapshot(generated, base)
    added, stale = current - previous, previous - current
    # One audited adoption of new rules. Only the exact initial set can pass,
    # and only against a base predating this policy. Remove after first merge.
    if added and not generated:
        digest = sha256("\n".join(sorted(current.elements())).encode()).hexdigest()
        if digest == "c15594bf384b2eeff1db8dbcb2fe575b93e32b39c45ff0c30803e81cc1750391" and not subprocess.check_output(
            ["git", "ls-tree", "--name-only", base, ".github/scripts/check_android_lint.py"]
        ):
            print(f"Initial reviewed static analysis inventory: {sum(added.values())} entries")
            return
    if added or (generated and stale):
        for label, delta in (("new", added), ("stale", stale if generated else Counter())):
            for item in sorted(delta.elements())[:10]:
                print(f"{label}: {item}")
        raise SystemExit("Static analysis baselines have drifted. See docs/STATIC_ANALYSIS.md.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("base", nargs="?", help="PR base commit to compare against")
    mode.add_argument("--generated", action="store_true", help="Check regenerated Kotlin baselines against HEAD")
    args = parser.parse_args()
    check(args.base or "HEAD", args.generated)
