#!/usr/bin/env python3
"""Verify APK assets, platform libraries and release signature/update compatibility."""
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
    version = os.environ.get('ANDROID_BUILD_TOOLS_VERSION')
    if version:
        exact = Path(sdk) / 'build-tools' / version / name
        if not exact.is_file():
            raise SystemExit(f'Missing Android SDK build tool: {exact}')
        return str(exact)
    candidates = list((Path(sdk) / 'build-tools').glob(f'*/{name}'))
    if not candidates:
        raise SystemExit(f'Missing Android SDK build tool: {name}')
    return str(sorted(candidates, key=lambda p: [int(n) for n in re.findall(r'\d+', p.parent.name)])[-1])


def certificate_digest(output: str) -> str:
    """Read the certificate fingerprint independently of SDK signer-label formatting."""
    match = re.search(r'certificate SHA-256 digest(?: \(hex\))?:\s*([0-9a-f]{64})', output, re.IGNORECASE)
    if not match:
        raise SystemExit('Could not parse verified APK certificate output:\n' + output)
    return match.group(1).lower()


def certificate(apk: str) -> str:
    result = subprocess.check_output([tool('apksigner'), 'verify', '--print-certs', apk], text=True)
    return certificate_digest(result)


def verify_platform(platform: str, filename: str, entries: set[str], badging: str) -> None:
    legacy = platform == 'legacy'
    marker = '-android5' if legacy else ''
    if not re.search(rf'_(debug|release){marker}-system-fonts\.apk$', filename):
        raise SystemExit(f'Unexpected {platform} APK filename: {filename}')
    sdk = 21 if legacy else 23
    if f"sdkVersion:'{sdk}'" not in badging.splitlines():
        raise SystemExit(f'{platform} APK must require API {sdk}')
    libraries = {'libffmpegJNI.so', 'libconscrypt_jni.so'}
    abis = {'arm64-v8a', 'armeabi-v7a', 'x86', 'x86_64'}
    expected = {f'lib/{abi}/{lib}' for abi in abis for lib in libraries} if legacy else set()
    actual = {name for name in entries if Path(name).name in libraries}
    if actual != expected:
        raise SystemExit(f'{platform} APK has missing or unexpected libraries: {sorted(expected ^ actual)}')


def verify_notices(platform: str, archive: zipfile.ZipFile) -> None:
    """Compare packaged licenses with this checkout, including the platform-specific decoder."""
    root = Path(__file__).resolve().parents[2]
    shared = root / 'app/src/main/assets/licenses'
    files = {
        'BiliWave.txt': root / 'LICENSE',
        'AkDanmaku.txt': root / 'danmaku-engine/LICENSE',
        'THIRD_PARTY_NOTICES.md': root / 'THIRD_PARTY_NOTICES.md',
        'mdui.txt': shared / 'mdui.txt',
        'Apache-2.0.txt': shared / 'Apache-2.0.txt',
    }
    for name in ('GPL-3.0.txt', 'Conscrypt.txt'):
        if platform == 'legacy':
            files[name] = root / 'app/src/legacy/assets/licenses' / name
        elif f'assets/licenses/{name}' in archive.namelist():
            raise SystemExit(f'Unexpected legacy notice in standard APK: {name}')
    for name, source in files.items():
        entry = f'assets/licenses/{name}'
        if entry not in archive.namelist() or archive.read(entry) != source.read_bytes():
            raise SystemExit(f'Missing or changed notice: {entry}')


def badging(apk: str) -> str:
    return subprocess.check_output([tool('aapt'), 'dump', 'badging', apk], text=True)


def verify_fonts(entries: set[str]) -> None:
    for entry in entries:
        name = entry.lower()
        if 'private_fonts/' in name or Path(name).name.startswith(('pingfang', 'sfns.')):
            raise SystemExit(f'Unexpected private font asset: {entry}')


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--platform', choices=['standard', 'legacy'])
    parser.add_argument('--signed', action='store_true')
    parser.add_argument('--compare-apk')
    parser.add_argument('apk')
    args = parser.parse_args()
    with zipfile.ZipFile(args.apk) as archive:
        entries = set(archive.namelist())
        if args.platform:
            verify_notices(args.platform, archive)
    if args.platform:
        verify_platform(args.platform, Path(args.apk).name, entries, badging(args.apk))
    verify_fonts(entries)
    if args.signed or args.compare_apk:
        own_certificate = certificate(args.apk)
        if args.compare_apk:
            if certificate(args.compare_apk) != own_certificate:
                raise SystemExit('APK signing certificates differ')
            if badging(args.compare_apk).splitlines()[0] != badging(args.apk).splitlines()[0]:
                raise SystemExit('APK application ID/version metadata differ')
    print(f'Verified system-fonts APK: {Path(args.apk).name}')


if __name__ == '__main__':
    main()
