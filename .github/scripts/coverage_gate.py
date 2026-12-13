"""Check changed JVM lines, test results and JaCoCo policy without external tools."""
import argparse
import json
import os
import re
import subprocess
import xml.etree.ElementTree as ET
from collections import Counter, defaultdict
from dataclasses import dataclass
from pathlib import Path

TARGETS = {"bili-api": 90, "bili-subtitle": 90, "data": 85}
REPORTS = {"standard": "jacocoAggregatedReport", "legacy": "jacocoLegacyAggregatedReport"}
# Match the test tasks bound in build.gradle.kts. Never include stale release or integration XML.
TEST_TASKS = {
    **{m: ("test",) for m in ("bili-api", "bili-subtitle")},
    **{m: ("testDebugUnitTest",) for m in ("core", "data", "danmaku", "danmaku-engine")},
    **{m: ("testStandardDebugUnitTest", "testLegacyDebugUnitTest") for m in ("app", "player")},
}


def added_lines(diff):
    """Read zero-context git hunks. Deletions do not advance the target line number."""
    path = number = None
    for line in diff.split("\n"):
        if line.startswith("diff --git "):
            path = number = None
        elif number is None and line.startswith("+++ b/"):
            path = Path(line[6:].rstrip("\t"))
        elif line.startswith("@@ "):
            number = int(re.search(r"\+(\d+)", line)[1])
        elif number is not None and line.startswith("+"):
            if path is None:
                raise ValueError("Unsupported source path in git diff")
            yield path, number, line[1:]
            number += 1


def exclusions(script):
    match = re.search(r"val\s+jacocoExcludes\s*=\s*listOf\((.*?)\)[ \t]*$", script, re.S | re.M)
    if not match:
        raise ValueError("Missing or unrecognized jacocoExcludes list")
    body = re.sub(r"//[^\n]*", "", match[1])
    if re.sub(r'"[^"]*"|[\s,]', "", body):
        raise ValueError("Expected literal JaCoCo exclusions")
    return set(re.findall(r'"([^"]+)"', body))


def policy_errors(base_script, script, additions):
    errors = []
    for pattern in sorted(exclusions(script) - exclusions(base_script)):
        errors.append(f"New JaCoCo exclusion: {pattern}")
    for path, n, text in additions:
        if path.name == "build.gradle.kts":
            # Report filters belong to the central list. Robolectric needs this one JDK exception.
            if re.search(r"(?:^\s*|\.)excludes?\s*(?:\(|\+?=)", text) and text.strip() not in (
                "exclude(jacocoExcludes)", 'excludes = listOf("jdk.internal.*")'
            ) and not re.search(r"\b(group|module)\s*=", text):
                errors.append(f"{path}:{n} Review new test or coverage exclusion")
        elif len(path.parts) >= 4 and "test" in path.parts[2].lower():
            annotation = re.search(r"@(?:[\w.]+\.)?(Ignore|Disabled)\b", text.split("//", 1)[0])
            if annotation and not re.match(r'\s*\(\s*(?:value\s*=\s*)?"\s*[^"\s]', text[annotation.end():]):
                errors.append(f"{path}:{n} Disabled test needs an explicit reason")
    return errors


def diff_inputs(base):
    def git(*args):
        return subprocess.check_output(["git", "-c", "core.quotePath=false", *args], text=True)

    sha = git("rev-parse", "--verify", "--end-of-options", base + "^{commit}").strip()
    diff = git("diff", "--no-ext-diff", "--no-color", "--no-textconv", "-U0", "-w", "-M",
               "--diff-filter=ACMR", sha, "--", "*.kt", "*.java", "*build.gradle.kts")
    additions = list(added_lines(diff))
    errors = policy_errors(git("show", sha + ":build.gradle.kts"), Path("build.gradle.kts").read_text(), additions)
    changed = defaultdict(set)
    for path, n, _ in additions:
        if len(path.parts) >= 4 and path.parts[1] == "src" and path.suffix in (".kt", ".java"):
            if path.parts[2] in ("main", "debug", "legacy", "standard", "legacyDebug", "standardDebug"):
                changed[path].add(n)
    return changed, errors


def exceptions(text):
    return set(re.findall(r"^Coverage-Exception:[ \t]+([\w-]+)[ \t]+\S[^\n]*$", text, re.M))


@dataclass
class Hits:
    covered: int = 0
    lines: int = 0
    branches: int = 0
    total_branches: int = 0

    def add(self, line):
        ci, mi, cb, mb = (int(line.get(k, 0)) for k in ("ci", "mi", "cb", "mb"))
        self.covered += ci > 0
        self.lines += ci + mi > 0
        self.branches += cb
        self.total_branches += cb + mb


def measured(root, changed, variant):
    sources = {(p.get("name"), s.get("name")): s for p in root.findall("package") for s in p.findall("sourcefile")}
    if not sources:
        raise ValueError(f"{variant} JaCoCo report contains no sources")
    stats = defaultdict(Hits)
    missing = []
    for path, lines in sorted(changed.items()):
        module, _, source_set = path.parts[:3]
        if source_set not in ("main", "debug", variant, variant + "Debug"):
            continue
        package = re.search(r"^\s*package\s+([\w.]+)", path.read_text(), re.M)
        key = (package[1].replace(".", "/") if package else "", path.name)
        if key not in sources:
            missing.append(path)
            continue
        for line in sources[key].findall("line"):
            if int(line.get("nr")) in lines:
                stats[module].add(line)
    return stats, missing


def ratio(hits, total):
    return f"{hits}/{total} ({100 * hits / total:.1f}%)" if total else "—"


def coverage_summary(root, changed, variant, allowed, errors):
    stats, missing = measured(root, changed, variant)
    lines = [f"### {variant}"]
    for counter in root.findall("counter"):
        if counter.get("type") in ("LINE", "BRANCH"):
            hits = int(counter.get("covered"))
            lines.append(f"- {counter.get('type')} {ratio(hits, hits + int(counter.get('missed')))}")
    if stats:
        lines.extend(["", "| Module | Changed lines | Changed branches | Target | Result |",
                      "|---|---:|---:|---:|---|"])
    for module, h in sorted(stats.items()):
        target = TARGETS.get(module, 80)
        status = "OK"
        if h.covered * 100 < h.lines * target:
            if module in allowed:
                status = "⚠️ Exception"
            else:
                status = "FAIL"
                errors.append(f"{variant}/{module} below {target}% changed-line coverage")
        lines.append(f"| {module} | {ratio(h.covered, h.lines)} | {ratio(h.branches, h.total_branches)} | {target}% | {status} |")
    if missing:
        lines.extend(["", f"Outside JVM measurement ({len(missing)} files). Review separately.",
                      ", ".join(f"`{p.name}`" for p in missing[:15])])
    return lines


def test_summary(results, errors):
    counts = Counter()
    details = []
    for suite, files in results.items():
        before = counts["tests"]
        for file in files:
            try:
                root = ET.parse(file).getroot()
            except (OSError, ET.ParseError):
                errors.append(f"Unreadable JUnit report in {suite}")
                continue
            for key in ("tests", "failures", "errors", "skipped"):
                counts[key] += int(root.get(key, 0))
            for test in root.findall("testcase"):
                if any(test.find(tag) is not None for tag in ("failure", "error", "skipped")):
                    # Keep log contents, messages and stack traces out of the public summary.
                    method = re.split(r"[\[(]", test.get("name", ""), maxsplit=1)[0]
                    details.append(f"- {suite} · {test.get('classname')} · {method}")
        if counts["tests"] == before:
            errors.append(f"Missing or empty test results for {suite}")
    if counts["failures"] or counts["errors"] or counts["skipped"]:
        errors.append("JVM test failures, errors or skipped cases")
    return [" · ".join(f"{k}: {counts[k]}" for k in ("tests", "failures", "errors", "skipped")), *details[:20]]


def verify_sessions(report, variant, errors):
    sessions = len(report.findall("sessioninfo"))
    if sessions < len(TEST_TASKS):
        errors.append(f"{variant} JaCoCo is incomplete: {sessions} sessions for {len(TEST_TASKS)} modules")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", help="Base commit to compare to the checkout (including tracked working tree changes)")
    parser.add_argument("--policy-only", action="store_true", help="Check disabled tests and exclusions without Gradle")
    parser.add_argument("--exceptions-file", type=Path, help="Read explicit per-module explanations instead of the PR body")
    args = parser.parse_args()
    if args.policy_only and not args.base:
        parser.error("--policy-only requires --base")
    lines = ["## JVM quality", ""]
    changed, errors = diff_inputs(args.base) if args.base else ({}, [])
    if not args.policy_only:
        allowed = set()
        if args.exceptions_file:
            allowed = exceptions(args.exceptions_file.read_text())
        elif os.getenv("GITHUB_EVENT_NAME") == "pull_request":
            event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
            allowed = exceptions(event["pull_request"].get("body") or "")
        results = {f"{module}/{task}": (Path(module) / "build/test-results" / task).glob("TEST-*.xml")
                   for module, tasks in TEST_TASKS.items() for task in tasks}
        lines.extend(test_summary(results, errors))
        for variant, task in REPORTS.items():
            report = Path("build/reports/jacoco") / task / f"{task}.xml"
            try:
                root = ET.parse(report).getroot()
                verify_sessions(root, variant, errors)
                lines.extend(coverage_summary(root, changed, variant, allowed, errors))
            except (OSError, ET.ParseError, ValueError) as error:
                errors.append(f"{variant} coverage unavailable: {error}")
    lines.extend(["", *[f"- FAIL · {error}" for error in errors]] if errors else ["", "Passed"])
    summary = "\n".join(lines) + "\n"
    print(summary)
    if not args.policy_only:
        path = Path("build/reports/quality.md")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(summary, encoding="utf-8")
    if os.getenv("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as stream:
            stream.write(summary)
    return int(bool(errors))


if __name__ == "__main__":
    raise SystemExit(main())
