"""Compare Android Lint warnings without suppressing any findings in Gradle."""
import argparse
from collections import Counter
from pathlib import Path
import xml.etree.ElementTree as ET

# Reports for the exact variants built by 'lintDebug lintStandardDebug lintLegacyDebug'.
REPORTS = {
    "app": ("standardDebug", "legacyDebug"),
    "player": ("standardDebug", "legacyDebug"),
    "core": ("debug",),
    "danmaku": ("debug",),
    "danmaku-engine": ("debug",),
    "data": ("debug",),
}
# These change with the Maven/SDK index even when no code has changed.
VERSION_ADVICE = {"AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable"}


def source_path(module: str, file: str) -> str:
    # Cached XML may have been produced by a runner with a different checkout root.
    path = file.replace("\\", "/")
    if f"/{module}/src/" in path:
        return "src/" + path.rsplit(f"/{module}/src/", 1)[1]
    return path.rsplit(f"/{module}/", 1)[-1].removeprefix(f"{module}/")


def warnings(module: str, variant: str, report: Path) -> Counter:
    issues = ET.parse(report).getroot()
    if issues.tag != "issues":
        raise ValueError(f"Unexpected Android Lint report: {report}")
    findings = Counter()
    for issue in issues.findall("issue"):
        rule, severity = issue.attrib["id"], issue.attrib["severity"]
        if severity in {"Error", "Fatal"}:
            raise SystemExit(f"{report}: fix {severity} {rule} before updating baselines")
        if severity in {"Hint", "Information", "Ignore"} or rule in VERSION_ADVICE:
            continue
        if severity != "Warning":
            raise ValueError(f"Unexpected Android Lint severity: {severity}")
        paths = sorted(source_path(module, loc.attrib["file"]) for loc in issue.findall("location"))
        anchor = issue.get("errorLine1", "").strip()
        if not anchor and not paths:
            anchor = issue.attrib["message"]
        key = "\t".join((variant, rule, ", ".join(paths), " ".join(anchor.split()))).rstrip()
        findings[key] += 1
    return findings


def check(update: bool) -> None:
    failed = False
    for module, variants in REPORTS.items():
        current = Counter()
        for variant in variants:
            report = Path(module) / f"build/reports/lint-results-{variant}.xml"
            current.update(warnings(module, variant, report))
        baseline = Path(module) / "config/lint/baseline.txt"
        if update:
            baseline.parent.mkdir(exist_ok=True, parents=True)
            baseline.write_text("".join(f"{item}\n" for item in sorted(current.elements())), encoding="utf-8")
            continue
        previous = Counter(baseline.read_text(encoding="utf-8").splitlines()) if baseline.exists() else Counter()
        for label, delta in (("new", current - previous), ("stale", previous - current)):
            if delta:
                failed = True
                print(f"{baseline}: {sum(delta.values())} {label} Android Lint warnings")
                for item in sorted(delta.elements())[:10]:
                    print(f"  {item}")
    if failed:
        raise SystemExit("Fix new warnings and remove resolved entries. See docs/STATIC_ANALYSIS.md.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--update", action="store_true", help="Refresh local warning snapshots for review")
    check(parser.parse_args().update)
