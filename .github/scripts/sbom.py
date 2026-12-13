"""Validate release dependency licenses and emit a CycloneDX runtime inventory."""
import argparse
import json
from pathlib import Path
import re
from urllib.parse import quote

ROOT = Path(__file__).resolve().parents[2]
LEGACY_ONLY = {"org.jellyfin.media3:media3-ffmpeg-decoder", "org.conscrypt:conscrypt-android"}
COMMON = {"MIT", "Apache-2.0", "BSD-3-Clause"}
# Exceptions are deliberately scoped by module. Versions require separate review in the ledger.
RESTRICTED = {
    "org.jellyfin.media3:media3-ffmpeg-decoder": "GPL-3.0-only",
    "com.android.tools:desugar_jdk_libs": "GPL-2.0-only WITH Classpath-exception-2.0",
    "javax.annotation:javax.annotation-api": "CDDL-1.0 OR (GPL-2.0-only WITH Classpath-exception-2.0)",
}


def check_web(package):
    # The phone remote is compiled with tsc and copied as static assets, without a bundler.
    for key in ("dependencies", "optionalDependencies", "peerDependencies", "bundledDependencies", "bundleDependencies"):
        if package.get(key):
            raise ValueError(f"Web {key} requires runtime packaging and license inventory support")


def component(coordinate, digest, expression):
    group, name, version = coordinate.split(":")
    module = f"{group}:{name}"
    allowed = {RESTRICTED[module]} if module in RESTRICTED else COMMON
    if expression not in allowed:
        raise ValueError(f"Unapproved license for {coordinate}: {expression}")
    if not re.fullmatch(r"[a-f0-9]{64}", digest):
        raise ValueError(f"Invalid SHA-256 for {coordinate}")
    purl = "pkg:maven/{}/{}@{}".format(*(quote(s, safe="") for s in (group, name, version)))
    return {
        "type": "library", "group": group, "name": name, "version": version,
        "bom-ref": purl, "purl": purl,
        "licenses": [{"expression": expression}],
        "hashes": [{"alg": "SHA-256", "content": digest}],
    }


def generate(platform, inventory, licenses):
    artifacts = inventory["artifacts"]
    if inventory["platform"] != platform or not artifacts:
        raise ValueError(f"Expected nonempty {platform} release inventory")
    missing = artifacts.keys() - licenses.keys()
    if missing:
        raise ValueError("Review and register in config/release-licenses.json: " + ", ".join(sorted(missing)))
    modules = {key.rsplit(":", 1)[0] for key in artifacts}
    expected = LEGACY_ONLY if platform == "legacy" else set()
    if modules & LEGACY_ONLY != expected:
        raise ValueError(f"Unexpected decoder or TLS dependencies for {platform}")
    libraries = [component(key, digest, licenses[key]) for key, digest in sorted(artifacts.items())]
    return {
        "bomFormat": "CycloneDX", "specVersion": "1.5", "version": 1,
        "metadata": {"component": {
            "type": "application", "name": f"BiliWave-{platform}", "version": inventory["version"],
        }},
        "components": libraries,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("platform", choices=("standard", "legacy"))
    platform = parser.parse_args().platform
    output = ROOT / f"build/reports/sbom/{platform}.cdx.json"
    output.unlink(missing_ok=True)
    try:
        check_web(json.loads((ROOT / "tools/remote-input-web/package.json").read_text()))
        inventory = json.loads((ROOT / f"app/build/reports/inventory/{platform}.json").read_text())
        licenses = json.loads((ROOT / "config/release-licenses.json").read_text())
        report = generate(platform, inventory, licenses)
    except ValueError as exc:
        raise SystemExit(str(exc)) from exc
    output.parent.mkdir(parents=True, exist_ok=True)
    output.write_text(json.dumps(report, indent=2) + "\n")
    print(f"Verified {len(report['components'])} {platform} components in {output.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
