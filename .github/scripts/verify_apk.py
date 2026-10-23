#!/usr/bin/env python3
"""Verify font packaging and optionally release signature/update compatibility."""
import argparse
import os
from pathlib import Path
import re
import subprocess
import zipfile


def tool(name: str) -> str:
    sdk = os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT')
    if not sdk:
        properties = Path('local.properties')
        if properties.exists():
            sdk = next((line.partition('=')[2].strip() for line in properties.read_text().splitlines() if line.startswith('sdk.dir=')), None)
    if not sdk:
        raise SystemExit('Set ANDROID_HOME or sdk.dir in local.properties')
    candidates = list((Path(sdk) / 'build-tools').glob(f'*/{name}'))
    if not candidates:
        raise SystemExit(f'Missing Android SDK build tool: {name}')
    return str(sorted(candidates, key=lambda p: [int(n) for n in re.findall(r'\d+', p.parent.name)])[-1])


def certificate(apk: str) -> str:
    result = subprocess.check_output([tool('apksigner'), 'verify', '--print-certs', apk], text=True)
    match = re.search(r'Signer #1 certificate SHA-256 digest: (\S+)', result)
    if not match:
        raise SystemExit('APK must have a verifiable release signature')
    return match.group(1)


def package(apk: str) -> str:
    return subprocess.check_output([tool('aapt'), 'dump', 'badging', apk], text=True).splitlines()[0]


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--fonts', choices=['system', 'apple'], required=True)
    parser.add_argument('--signed', action='store_true')
    parser.add_argument('--compare-apk')
    parser.add_argument('apk')
    args = parser.parse_args()
    with zipfile.ZipFile(args.apk) as archive:
        fonts = {name for name in archive.namelist() if 'private_fonts/' in name}
    if args.fonts == 'system' and fonts:
        raise SystemExit('System APK contains private_fonts')
    required = {f'assets/private_fonts/pingfang_sc_{weight}.otf' for weight in [400, 500, 600]}
    if args.fonts == 'apple' and not required.issubset(fonts):
        raise SystemExit('Apple APK lacks required private font files')
    if args.signed or args.compare_apk:
        own_certificate = certificate(args.apk)
        if args.compare_apk:
            if certificate(args.compare_apk) != own_certificate:
                raise SystemExit('APK signing certificates differ')
            if package(args.compare_apk) != package(args.apk):
                raise SystemExit('APK application ID/version metadata differ')
    print(f'Verified {args.fonts}-fonts APK: {Path(args.apk).name}')


if __name__ == '__main__':
    main()
