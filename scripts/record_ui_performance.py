#!/usr/bin/env python3
"""Record a fixed UI workload on one explicitly selected Android emulator."""
import argparse
import datetime
import hashlib
import json
import os
from pathlib import Path
import platform
import subprocess

ROOT = Path(__file__).resolve().parents[1]


def command(*args: str) -> str:
    return subprocess.check_output(args, cwd=ROOT, text=True, stderr=subprocess.STDOUT)


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def apk(directory: str) -> tuple[Path, dict]:
    folder = ROOT / directory
    metadata = json.loads((folder / 'output-metadata.json').read_text())
    element, = metadata['elements']
    return folder / element['outputFile'], element


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', required=True)
    parser.add_argument('--label', required=True)
    parser.add_argument('--output', required=True, type=Path)
    parser.add_argument('--adb', default=os.path.expanduser('~/Library/Android/sdk/platform-tools/adb'))
    args = parser.parse_args()
    if not args.serial.startswith('emulator-'):
        parser.error('This synthetic benchmark runner only operates on emulators; it never wakes the TV.')
    args.output.mkdir(parents=True, exist_ok=False)
    app_apk, app_metadata = apk('app/build/outputs/apk/standard/debug')
    test_apk, _ = apk('app/build/outputs/apk/androidTest/standard/debug')
    adb = [args.adb, '-s', args.serial]
    digest = hashlib.sha256()
    for name in sorted(command('git', 'ls-files', 'app/src/main', 'core/src/main', 'player/src/main', 'danmaku/src/main').splitlines()):
        digest.update(name.encode())
        digest.update((ROOT / name).read_bytes())
    properties = {}
    for key in ['ro.product.model', 'ro.build.fingerprint', 'ro.build.version.sdk', 'ro.product.cpu.abi']:
        properties[key] = command(*adb, 'shell', 'getprop', key).strip()
    metadata = {
        'schemaVersion': 1,
        'createdAtUtc': datetime.datetime.now(datetime.timezone.utc).isoformat(),
        'label': args.label,
        'gitCommit': command('git', 'rev-parse', 'HEAD').strip(),
        'gitStatus': command('git', 'status', '--short').splitlines(),
        'productionSourceSha256': digest.hexdigest(),
        'benchmarkSourceSha256': sha256(ROOT / 'app/src/androidTest/kotlin/dev/frost819/newbv/app/performance/FocusPerformanceBenchmark.kt'),
        'appApkSha256': sha256(app_apk),
        'testApkSha256': sha256(test_apk),
        'appVersion': app_metadata,
        'buildType': 'debug',
        'fonts': 'system fonts, synthetic workload draws no text',
        'deviceSerial': args.serial,
        'deviceProperties': properties,
        'resolution': command(*adb, 'shell', 'wm', 'size').strip(),
        'density': command(*adb, 'shell', 'wm', 'density').strip(),
        'host': {'os': platform.system(), 'release': platform.release(), 'machine': platform.machine()},
        'workload': {'cards': 24, 'warmupMs': 5000, 'sampleMs': 3000, 'repetitions': 3, 'focusIntervalMs': 100},
        'limitations': ['Synthetic focus workload, not full page or video playback.', 'Debug emulator results cannot establish release or physical TV performance.', 'Process PSS includes instrumentation and JIT warmup; no heap leak conclusion from one run.'],
    }
    (args.output / 'metadata.json').write_text(json.dumps(metadata, ensure_ascii=False, indent=2) + '\n')
    for path in [app_apk, test_apk]:
        command(*adb, 'install', '-r', str(path))
    completed = subprocess.run([*adb, 'shell', 'am', 'instrument', '-w', '-r', '-e', 'class',
                     'dev.frost819.newbv.app.performance.FocusPerformanceBenchmark',
                     '-e', 'benchmarkLabel', args.label,
                     'io.github.mr5.biliwave.debug.test/dev.frost819.newbv.app.CustomTestRunner'],
                     cwd=ROOT, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    result = completed.stdout
    (args.output / 'instrumentation.txt').write_text(result)
    samples = []
    for line in result.splitlines():
        if 'PERF_JSON=' in line:
            samples.append(json.loads(line.split('PERF_JSON=', 1)[1]))
    (args.output / 'samples.json').write_text(json.dumps(samples, ensure_ascii=False, indent=2) + '\n')
    if completed.returncode != 0 or len(samples) != 9 or 'OK (1 test)' not in result:
        raise RuntimeError(f'Incomplete benchmark: {len(samples)} samples; see instrumentation.txt')
    print(f'{args.label}: saved {len(samples)} samples to {args.output}')


if __name__ == '__main__':
    main()
