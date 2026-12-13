"""Use a pinned, checksum-verified scanner on committed history only."""
import hashlib
from pathlib import Path
import platform
import shutil
import subprocess
import sys
import tarfile
import tempfile
import urllib.request

VERSION = "8.30.1"
DIGESTS = {
    ("Linux", "x86_64"): ("linux_x64", "551f6fc83ea457d62a0d98237cbad105af8d557003051f41f3e7ca7b3f2470eb"),
    ("Darwin", "arm64"): ("darwin_arm64", "b40ab0ae55c505963e365f271a8d3846efbc170aa17f2607f13df610a9aeb6a5"),
}


def scanner():
    target = DIGESTS.get((platform.system(), platform.machine()))
    if not target:
        return shutil.which("gitleaks") or sys.exit("Install gitleaks on this platform first")
    arch, checksum = target
    name = f"gitleaks_{VERSION}_{arch}.tar.gz"
    cache = Path(subprocess.check_output(["git", "rev-parse", "--git-path", "quality"], text=True).strip())
    cache.mkdir(exist_ok=True)
    archive = cache / name
    if not archive.exists():
        url = f"https://github.com/gitleaks/gitleaks/releases/download/v{VERSION}/{name}"
        with urllib.request.urlopen(url, timeout=45) as response:
            data = response.read()
        if hashlib.sha256(data).hexdigest() != checksum:
            raise SystemExit("Untrusted gitleaks download")
        archive.write_bytes(data)
    if hashlib.sha256(archive.read_bytes()).hexdigest() != checksum:
        raise SystemExit(f"Invalid cached scanner checksum: {archive}")
    return archive


def scan(revision):
    source = scanner()
    with tempfile.TemporaryDirectory() as tmp:
        if isinstance(source, Path):
            binary = Path(tmp) / "gitleaks"
            with tarfile.open(source) as archive:
                with archive.extractfile("gitleaks") as data:
                    binary.write_bytes(data.read())
            binary.chmod(0o700)
        else:
            binary = source
        subprocess.run([binary, "git", "--redact", "--no-banner", "--verbose", "--log-opts=" + revision, "."], check=True)


if __name__ == "__main__":
    scan(sys.argv[1])
