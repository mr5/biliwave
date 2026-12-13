"""Reject new suppressions even if other baseline entries were removed."""

import subprocess
import sys
import xml.etree.ElementTree as ET
from collections import Counter
from pathlib import Path


def entries(xml: bytes) -> Counter:
    root = ET.fromstring(xml)
    if root.tag == "SmellBaseline":
        return Counter(item.text for item in root.iter("ID"))
    if root.tag == "baseline":
        return Counter(
            (file.attrib["name"], error.attrib["source"], error.attrib["line"], error.attrib["column"])
            for file in root.findall("file")
            for error in file.findall("error")
        )
    raise ValueError(f"Unexpected baseline format {root.tag}")


def check(base: str) -> None:
    tracked = set(subprocess.check_output(["git", "ls-tree", "-r", "--name-only", base], text=True).splitlines())
    for tool in ("ktlint", "detekt"):
        for path in Path(".").glob(f"*/config/{tool}/baseline.xml"):
            previous = Counter()
            if str(path) in tracked:
                previous = entries(subprocess.check_output(["git", "show", f"{base}:{path}"]))
            added = entries(path.read_bytes()) - previous
            if added:
                raise SystemExit(f"Fix the {sum(added.values())} new violations hidden in {path}")


if __name__ == "__main__":
    check(sys.argv[1])
