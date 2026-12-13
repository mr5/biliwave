"""Shared local and CI verification commands; see ./check --help."""
import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys

CI = Path(".github/scripts")
WEB = Path("tools/remote-input-web")
STATIC = ["ktlintCheck", "detekt", "lintStandardDebug", "lintLegacyDebug", "lintDebug"]
REPORTS = ["jacocoAggregatedReport", "jacocoLegacyAggregatedReport"]
INVENTORY = [f":app:{p}ReleaseInventory" for p in ("standard", "legacy")]
UPGRADE = {
    ":data:testDebugUnitTest": ["SettingsMigrationsTest", "DanmakuMasterPrefsTest", "AppDatabasePersistenceTest"],
    ":app:testStandardDebugUnitTest": ["UpdateCheckTest", "GithubReleaseTest", "RemotePairingStoreTest", "BackupRulesTest"],
}
SMOKE = ["ui.component.FocusSaverTest", "ui.screen.settings.SubtitleSettingsTest", "ui.screen.user.RemoveAccountDialogTest"]
COMMANDS = {
    "doctor": "Check available tools and hook configuration",
    "install-hooks": "Enable the repository pre-push hook locally",
    "fast": "Check scripts, UI conventions, architecture and change policies",
    "web": "Type-check and test the mobile remote, compare packaged files",
    "push": "Select local checks by changed paths, including commit secret scan",
    "lint": "Run Kotlin and Android static checks",
    "coverage": "Run JVM tests, report both variants and gate changed lines",
    "supply": "Check release dependency licenses and generate both SBOMs",
    "full": "Fast + web + lint + coverage + supply",
    "build": "Build debug APKs without an installer or release signing",
    "upgrade": "Run the installation data regression subset",
    "smoke": "Run critical UI tests on one connected emulator",
    "mutation": "Check selected mutations in a temporary checkout",
    "release": "Build and verify unsigned minified APKs and SBOMs",
    "pre-push": "Git hook entry point",
}


def run(*args, **kwargs):
    print("+", *args, flush=True)
    subprocess.run(args, check=True, **kwargs)


def git(*args):
    return subprocess.check_output(["git", "-c", "core.quotePath=false", *args], text=True).strip()


def gradle(*tasks):
    flags = []
    if os.getenv("GITHUB_ACTIONS") == "true":
        flags = ["--no-daemon", "--max-workers=3", "--no-parallel", "-Pkotlin.compiler.execution.strategy=in-process",
                 "-Dorg.gradle.jvmargs=-Xmx6g -Dfile.encoding=UTF-8 -XX:+UseG1GC"]
    if os.getenv("GRADLE_OFFLINE") == "1":
        flags.append("--offline")
    run("./gradlew", *flags, *tasks)


def script(name, *args):
    run(sys.executable, CI / (name + ".py"), *args)


def fast(base):
    run(sys.executable, "-m", "unittest", "discover", "-s", CI)
    run(sys.executable, "-m", "unittest", "discover", "-s", "scripts")
    run(sys.executable, "scripts/audit_ui_components.py", "--check")
    script("check_architecture")
    script("check_baselines", base)
    script("coverage_gate", "--policy-only", "--base", base)


def web():
    installed = WEB / "node_modules/.pnpm/lock.yaml"
    if os.getenv("CI") or not (WEB / "node_modules").exists():
        run("pnpm", "install", "--frozen-lockfile", cwd=WEB)
    elif not installed.exists() or installed.read_bytes() != (WEB / "pnpm-lock.yaml").read_bytes():
        raise SystemExit(f"Dependencies changed. Run pnpm --dir {WEB} install --frozen-lockfile")
    run("pnpm", "check", cwd=WEB)
    run("pnpm", "test", cwd=WEB)
    assets = "app/src/main/assets/remote_input"
    if git("status", "--porcelain", "--untracked-files=all", "--", assets):
        raise SystemExit(f"Commit the regenerated files in {assets}")


def verify(tasks, base, exceptions):
    try:
        gradle("--continue", *tasks)
    finally:
        if REPORTS[0] in tasks:
            script("coverage_gate", "--base", base, *(["--exceptions-file", exceptions] if exceptions else []))
    if "detekt" in tasks:
        script("check_android_lint")
    if INVENTORY[0] in tasks:
        for platform in ("standard", "legacy"):
            script("sbom", platform)


def smoke(platform):
    serial = os.environ.get("ANDROID_SERIAL", "")
    if not re.fullmatch(r"emulator-\d+", serial):
        raise SystemExit("Set ANDROID_SERIAL to the target emulator. Physical TVs are excluded.")
    adb = ["adb", "-s", serial]
    if subprocess.check_output([*adb, "shell", "getprop", "ro.kernel.qemu"], text=True).strip() != "1":
        raise SystemExit("The selected target is not an emulator")
    task = f":app:assemble{platform.title()}Debug"
    gradle(task, task + "AndroidTest")
    out = Path("app/build/outputs/apk")
    for directory in (out / platform, out / "androidTest" / platform):
        apk, = (directory / "debug").glob("*.apk")
        run(*adb, "install", "-r", "-t", apk)
    classes = ",".join("dev.frost819.newbv.app." + name for name in SMOKE)
    runner = "io.github.mr5.biliwave.debug.test/dev.frost819.newbv.app.CustomTestRunner"
    result = subprocess.check_output([*adb, "shell", "am", "instrument", "-w", "-e", "class", classes, runner],
                                     text=True, timeout=300)
    print(result)
    if not re.search(r"^OK \([1-9]\d* tests?\)\s*$", result, re.M):
        raise SystemExit("Smoke tests failed or did not run")


def plan(files):
    actions = {"fast"}
    for path in files:
        if path.startswith(("tools/remote-input-web/", "app/src/main/assets/remote_input/")):
            actions.add("web")
        elif path.startswith(("docs/", ".github/", "scripts/", ".githooks/")) or path.endswith(".md") or path == "check":
            continue
        elif path.startswith("config/") or "/config/" in path or path == ".editorconfig":
            actions.add("lint")
            if path.endswith("release-licenses.json"):
                actions.add("supply")
        elif path.startswith(("gradle/", "buildSrc/")) or path.endswith((".gradle.kts", ".properties", "gradlew")):
            actions.update(("lint", "coverage", "supply"))
        elif "/src/" in path or "/proto/" in path or "/schemas/" in path:
            actions.update(("lint", "coverage"))
    return actions


def push(base, exceptions):
    files = git("diff", "--name-only", base, "HEAD").splitlines()
    actions = plan(files)
    run(sys.executable, "scripts/scan_secrets.py", base + "..HEAD")
    fast(base)
    if "web" in actions:
        web()
    tasks = [task for name, group in (("lint", STATIC), ("coverage", REPORTS), ("supply", INVENTORY))
             if name in actions for task in group]
    if tasks:
        verify(tasks, base, exceptions)


def hook_bases(lines, remote):
    head = git("rev-parse", "HEAD")
    bases = set()
    for line in lines:
        local, oid, target, old = line.split()
        if not oid.strip("0"):
            continue  # deletion
        if git("rev-parse", oid + "^{commit}") != head:
            raise SystemExit(f"Check out {local} first. The hook verifies only the checked-out commit.")
        if not old.strip("0"):
            tracking = f"refs/remotes/{remote}/main"
            old = tracking if not subprocess.call(["git", "show-ref", "--verify", "--quiet", tracking]) else "main"
            if git("rev-parse", old) == head:
                old = "HEAD^"
        bases.add(git("merge-base", old, head))
    return bases


def install():
    previous = subprocess.run(["git", "config", "--get", "core.hooksPath"], capture_output=True, text=True)
    hooks = Path(git("rev-parse", "--git-path", "hooks"))
    if previous.returncode == 0 and previous.stdout.strip() != ".githooks":
        raise SystemExit("Existing core.hooksPath found. Chain .githooks/pre-push from your hook instead.")
    if previous.returncode and any(p.is_file() and os.access(p, os.X_OK) and not p.name.endswith(".sample")
                                   for p in hooks.glob("*")):
        raise SystemExit("Existing hooks found. Chain .githooks/pre-push from your hook instead.")
    run("git", "config", "--local", "core.hooksPath", ".githooks")


def discover_tools():
    if sys.platform == "darwin" and "JAVA_HOME" not in os.environ:
        for prefix in ("/opt/homebrew", "/usr/local"):
            home = Path(prefix) / "opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"
            if (home / "bin/java").is_file():
                os.environ["JAVA_HOME"] = str(home)
                break
    if "ANDROID_HOME" not in os.environ:
        sdk = os.getenv("ANDROID_SDK_ROOT")
        props = Path("local.properties")
        if not sdk and props.exists():
            sdk = next((s.split("=", 1)[1].strip() for s in props.read_text().splitlines()
                        if s.startswith("sdk.dir=")), None)
        if not sdk and sys.platform == "darwin":
            sdk = str(Path.home() / "Library/Android/sdk")
        if sdk and Path(sdk).is_dir():
            os.environ["ANDROID_HOME"] = sdk
    for key, subdir in [("JAVA_HOME", "bin"), ("ANDROID_HOME", "platform-tools")]:
        if key in os.environ:
            os.environ["PATH"] = os.pathsep.join([str(Path(os.environ[key]) / subdir), os.environ["PATH"]])


def doctor():
    missing = []
    for name in ("java", "javac", "node", "pnpm", "git", "adb"):
        print(name, shutil.which(name) or "missing")
        if not shutil.which(name):
            missing.append(name)
    print("Git hooks:", git("rev-parse", "--git-path", "hooks"))
    print("Android SDK:", os.getenv("ANDROID_HOME") or os.getenv("ANDROID_SDK_ROOT") or "check local.properties")
    for name in ("platforms/android-36/android.jar", "build-tools/36.0.0/apksigner"):
        if not (Path(os.environ.get("ANDROID_HOME", ".")) / name).exists():
            missing.append(name)
    if missing:
        raise SystemExit("Missing: " + ", ".join(missing))
    run("java", "-version")
    node = subprocess.check_output(["node", "--version"], text=True).strip()
    print("Node", node)
    if node.lstrip("v").split(".")[0] != Path(".nvmrc").read_text().strip():
        raise SystemExit("Select the Node major in .nvmrc")
    run("pnpm", "--version", cwd=WEB)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter,
                                     epilog="\n".join(f"  {k:16} {v}" for k, v in COMMANDS.items()))
    parser.add_argument("command", choices=COMMANDS, metavar="COMMAND")
    parser.add_argument("--base", default="main", help="Compare from merge-base with this ref")
    parser.add_argument("--platform", choices=("standard", "legacy"))
    parser.add_argument("--remote", default="origin")
    parser.add_argument("--exceptions-file", default=os.getenv("COVERAGE_EXCEPTIONS"))
    args = parser.parse_args()
    if args.platform and args.command not in {"build", "release", "smoke"}:
        parser.error("--platform applies to build, release and smoke only")
    discover_tools()
    cmd = args.command
    if cmd == "doctor":
        doctor()
    elif cmd == "install-hooks":
        install()
    elif cmd == "pre-push":
        bases = hook_bases(sys.stdin, args.remote)
        if bases and git("status", "--porcelain"):
            raise SystemExit("Pre-push needs a clean checkout so results match the commit being pushed.")
        for base in sorted(bases):
            push(base, args.exceptions_file)
    elif cmd == "web":
        web()
    elif cmd == "upgrade":
        tasks = []
        for task, tests in UPGRADE.items():
            tasks.append(task)
            for name in tests:
                tasks.extend(("--tests", "*." + name))
        gradle(*tasks)
    elif cmd == "build":
        platforms = [args.platform] if args.platform else ["standard", "legacy"]
        gradle(*(f":app:assemble{p.title()}Debug" for p in platforms))
    elif cmd == "smoke":
        smoke(args.platform or "standard")
    elif cmd == "mutation":
        run(sys.executable, "scripts/check_mutations.py")
    elif cmd == "release":
        platforms = [args.platform] if args.platform else ["standard", "legacy"]
        gradle("-PunsignedRelease", *(task for p in platforms for task in
               (f":app:assemble{p.title()}Release", f":app:{p}ReleaseInventory")))
        for p in platforms:
            script("sbom", p)
            marker = "-android5" if p == "legacy" else ""
            apk, = Path("app/build/outputs/apk", p, "release").glob(f"BiliWave_*_release{marker}.apk")
            script("verify_apk", "--platform", p, apk)
    elif cmd == "supply":
        verify(INVENTORY, None, None)
    elif cmd == "lint":
        verify(STATIC, None, None)
    else:
        ref = git("rev-parse", "--verify", "--end-of-options", args.base + "^{commit}")
        base = git("merge-base", ref, "HEAD")
        if cmd == "push":
            push(base, args.exceptions_file)
        elif cmd == "coverage":
            verify(REPORTS, base, args.exceptions_file)
        else:
            fast(base)
            if cmd == "full":
                web()
                verify(STATIC + REPORTS + INVENTORY, base, args.exceptions_file)


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError as error:
        sys.exit(error.returncode)
