"""Exercise selected safety invariants against single mutations in an isolated HEAD snapshot."""
import argparse
import subprocess
import tarfile
import tempfile
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSERTIONS = {
    "java.lang.AssertionError",
    "org.opentest4j.AssertionFailedError",
    "com.google.common.truth.AssertionErrorWithFacts",
    "com.google.common.truth.ComparisonFailureWithFacts",
}


@dataclass(frozen=True)
class Mutation:
    module: str
    task: str
    symbol: str
    original: str
    replacement: str
    method: str

    @property
    def source(self):
        return Path(self.module, "src/main/kotlin", self.symbol.replace(".", "/") + ".kt")

    @property
    def report(self):
        return Path(self.module, "build/test-results", self.task, f"TEST-{self.symbol}Test.xml")


CASES = (
    Mutation("data", "testDebugUnitTest", "dev.frost819.newbv.data.datastore.SettingsMigrations",
             "version in 0..CURRENT_VERSION", "version >= 0",
             "future settings format is rejected without modifying file"),
    Mutation("app", "testStandardDebugUnitTest", "dev.frost819.newbv.app.viewmodel.player.ContinuousPlaybackPolicy",
             "current.seasonId != next.seasonId", "current.seasonId == next.seasonId",
             "pgc current ep identity resolves duplicate aid and does not cross unrelated season"),
    Mutation("app", "testStandardDebugUnitTest", "dev.frost819.newbv.app.data.AccountRepositoryImpl",
             "Prefs.uid == user.uid", "Prefs.uid != user.uid",
             "deleting a different account keeps the current one and removing it signs out"),
)


def mutate(case, source):
    if source.count(case.original) != 1:
        raise ValueError(f"Expected one mutation site in {case.source}. Update scripts/check_mutations.py.")
    return source.replace(case.original, case.replacement)


def check_result(case, report, status, mutated):
    if not report.is_file():
        raise ValueError(f"{case.symbol}: no fresh JUnit result. Check Gradle output.")
    suite = ET.parse(report).getroot()
    tests = suite.findall("testcase")
    if len(tests) != 1 or tests[0].get("classname") != case.symbol + "Test" or tests[0].get("name") != case.method + "()":
        raise ValueError(f"{case.symbol}: expected exactly the selected test")
    if suite.find(".//error") is not None or suite.find(".//skipped") is not None:
        raise ValueError(f"{case.symbol}: test errored or skipped")
    failures = tests[0].findall("failure")
    if mutated:
        if status == 0:
            raise ValueError(f"{case.symbol}: mutation survived")
        if status != 1 or len(failures) != 1 or failures[0].get("type") not in ASSERTIONS:
            raise ValueError(f"{case.symbol}: expected assertion failure, got {failures[0].get('type') if failures else status}")
    elif status or failures:
        raise ValueError(f"{case.symbol}: original test must pass")


def run(root, cases, offline, mutated=False):
    args = ["./gradlew", "--max-workers=2", "--console=plain"]
    if offline:
        args.append("--offline")
    for module, task in dict.fromkeys((c.module, c.task) for c in cases):
        args.append(f":{module}:{task}")
        for case in cases:
            if (case.module, case.task) == (module, task):
                (root / case.report).unlink(missing_ok=True)
                args.extend(["--tests", f"{case.symbol}Test.{case.method}"])
    result = subprocess.run(args, cwd=root, capture_output=True, text=True)
    try:
        for case in cases:
            check_result(case, root / case.report, result.returncode, mutated)
    except (ValueError, ET.ParseError):
        print("\n".join((result.stdout + result.stderr).splitlines()[-40:]))
        raise


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--offline", action="store_true", help="Resolve Gradle dependencies from the local cache")
    args = parser.parse_args()
    rev = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=ROOT, text=True).strip()
    print(f"Testing committed snapshot {rev}", flush=True)
    with tempfile.TemporaryDirectory(prefix="biliwave-mutations-") as temp:
        root = Path(temp)
        with tempfile.TemporaryFile() as archive:
            subprocess.run(["git", "archive", rev], stdout=archive, cwd=ROOT, check=True)
            archive.seek(0)
            with tarfile.open(fileobj=archive) as snapshot:
                snapshot.extractall(root, filter="data")
        run(root, CASES, args.offline)
        print("Original tests passed", flush=True)
        for case in CASES:
            source = root / case.source
            original = source.read_text()
            source.write_text(mutate(case, original))
            try:
                run(root, [case], args.offline, mutated=True)
            finally:
                source.write_text(original)
            print(f"Detected mutation in {case.symbol}", flush=True)


if __name__ == "__main__":
    try:
        main()
    except (ValueError, ET.ParseError) as error:
        raise SystemExit(str(error))
