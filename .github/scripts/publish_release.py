"""Publish exactly the attested bytes. Never replace an existing release asset."""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile


def gh(*args):
    return subprocess.check_output(["gh", "release", *args, "--repo", os.environ["GITHUB_REPOSITORY"]], text=True)


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def publish(tag, assets):
    try:
        existing = json.loads(gh("view", tag, "--json", "assets"))
    except subprocess.CalledProcessError:
        # Creation fails safely for an existing release even if the lookup failed transiently.
        gh("create", tag, *assets, "--verify-tag", "--title", "BiliWave " + tag[1:], "--notes-file", "release_body.md")
        return
    names = {a["name"] for a in existing["assets"]}
    missing = []
    with tempfile.TemporaryDirectory() as tmp:
        for asset in assets:
            if asset.name not in names:
                missing.append(asset)
                continue
            gh("download", tag, "--pattern", asset.name, "--dir", tmp)
            if digest(Path(tmp) / asset.name) != digest(asset):
                raise SystemExit(f"Existing asset differs: {asset.name}. Publish a new version.")
    if missing:
        gh("upload", tag, *missing)


def verified_assets(dist):
    assets = []
    for variant in ("", "-android5"):
        files = list(dist.glob(f"BiliWave_*_release{variant}-system-fonts.apk"))
        if len(files) != 1:
            raise SystemExit("Expected one signed APK per platform")
        assets.extend(files)
    assets.extend(dist / name for name in ("standard.cdx.json", "legacy.cdx.json", "SHA256SUMS"))
    expected = "".join(f"{digest(p)}  {p.name}\n" for p in sorted(assets[:-1]))
    if assets[-1].read_text() != expected:
        raise SystemExit("Signed artifact set or checksums changed")
    return assets


if __name__ == "__main__":
    publish(os.environ["RELEASE_TAG"], verified_assets(Path("dist")))
