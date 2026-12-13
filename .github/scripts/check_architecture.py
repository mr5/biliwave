"""Guard module directions and platform boundaries without resolving dependencies."""
from pathlib import Path
import re
import subprocess

EDGES = {
    "app": {"core", "bili-api", "bili-subtitle", "danmaku", "danmaku-engine", "player", "data"},
    "bili-api": {"bili-api-grpc"},
    "player": {"bili-api"},
    "danmaku": {"bili-api", "core", "danmaku-engine"},
}


def violations(path, text):
    if path.name == "build.gradle.kts":
        targets = set(re.findall(r'\bproject\(\s*(?:path\s*=\s*)?":([^"]+)"', text))
        for name in sorted(targets - EDGES.get(path.parent.name, set())):
            yield f"unapproved module dependency :{name}"
        return
    imports = re.findall(r'^\s*import\s+([\w.*]+)', text, re.M)
    for symbol in imports:
        if symbol == "kotlinx.coroutines.GlobalScope":
            yield "launch in an owned scope"
        if "/app/ui/" in path.as_posix() and re.search(r"^androidx\.room\.|\.data\.db\..*(?:Dao|Database)$", symbol):
            yield f"UI needs a repository instead of {symbol}"
        if path.stem.endswith("ViewModel") and symbol in {"okhttp3.OkHttpClient", "io.ktor.client.HttpClient"}:
            yield "inject a repository instead of an HTTP client"


def main():
    paths = subprocess.check_output(["git", "ls-files", "-z", "*/build.gradle.kts",
                                     "*/src/*/*.kt", "*/src/*/*.java"]).decode().split("\0")
    errors = []
    for name in paths:
        path = Path(name)
        if not name or not path.is_file() or (len(path.parts) > 2 and "test" in path.parts[2].lower()):
            continue
        errors.extend(f"{name}: {error}" for error in violations(path, path.read_text()))
    if errors:
        raise SystemExit("\n".join(errors))


if __name__ == "__main__":
    main()
