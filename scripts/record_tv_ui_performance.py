#!/usr/bin/env python3
"""Record release-only dynamic-author UI samples on an already awake TV."""
import argparse
import datetime
import hashlib
import json
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

PACKAGE = 'io.github.mr5.biliwave'


def parse_frames(raw: str) -> list[dict]:
    frames = []
    header = None
    inside = False
    for line in raw.splitlines():
        if line.strip() == '---PROFILEDATA---':
            inside = not inside
            header = None
            continue
        if not inside:
            continue
        values = line.strip().strip(',').split(',')
        if values[0] == 'Flags':
            header = values
        elif header and len(values) == len(header):
            try:
                frames.append(dict(zip(header, map(int, values))))
            except ValueError:
                pass
    return frames


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', required=True)
    parser.add_argument('--label', required=True)
    parser.add_argument('--apk', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--expected-authors', type=int, default=2)
    parser.add_argument('--adb', default=str(Path.home() / 'Library/Android/sdk/platform-tools/adb'))
    args = parser.parse_args()
    adb = [args.adb, '-s', args.serial]

    def run(*items: str) -> str:
        return subprocess.check_output([*adb, *items], text=True, stderr=subprocess.STDOUT)

    if 'mWakefulness=Awake' not in run('shell', 'dumpsys', 'power'):
        raise RuntimeError('TV is not awake; benchmark refuses to wake it.')
    activity = run('shell', 'dumpsys', 'activity', 'activities')
    if not any(PACKAGE in row and 'mResumedActivity' in row for row in activity.splitlines()):
        raise RuntimeError('Expected BiliWave in foreground; no navigation is attempted.')
    package = run('shell', 'dumpsys', 'package', PACKAGE)
    installed_path = run('shell', 'pm', 'path', PACKAGE).strip().removeprefix('package:')
    installed_sha = run('shell', 'sha256sum', installed_path).split()[0]
    if installed_sha != hashlib.sha256(args.apk.read_bytes()).hexdigest():
        raise RuntimeError('Supplied local APK does not match the installed APK.')
    run('shell', 'uiautomator', 'dump', '/sdcard/biliwave-perf-ui.xml')
    tree = ET.fromstring(run('shell', 'cat', '/sdcard/biliwave-perf-ui.xml'))
    authors = [n for n in tree.iter('node') if n.get('content-desc', '').endswith('有更新')]
    focused = [n for n in tree.iter('node') if n.get('focused') == 'true']
    def bounds(node):
        return list(map(int, re.findall(r'\d+', node.get('bounds', ''))))

    def contains(parent, child):
        a, b = bounds(parent), bounds(child)
        return len(a) == len(b) == 4 and a[0] <= b[0] and a[1] <= b[1] and a[2] >= b[2] and a[3] >= b[3]

    focused_author = len(focused) == 1 and any(contains(focused[0], author) for author in authors)
    if len(authors) != args.expected_authors or not focused_author:
        raise RuntimeError('Expected author count or author focus differs; refusing incomparable scene.')
    args.output.mkdir(parents=True, exist_ok=False)
    pid = run('shell', 'pidof', PACKAGE).strip().split()[0]
    ticks = int(run('shell', 'getconf', 'CLK_TCK').strip())
    metadata = {
        'schemaVersion': 1,
        'createdAtUtc': datetime.datetime.now(datetime.timezone.utc).isoformat(),
        'label': args.label,
        'deviceSerial': args.serial,
        'installedApkSha256': installed_sha,
        'installedVersionName': re.search(r'versionName=(\S+)', package).group(1),
        'installedVersionCode': int(re.search(r'versionCode=(\d+)', package).group(1)),
        'buildType': 'signed release, system fonts',
        'device': {k: run('shell', 'getprop', k).strip() for k in ['ro.product.model', 'ro.build.version.sdk', 'ro.build.fingerprint', 'ro.product.cpu.abi']},
        'resolution': run('shell', 'wm', 'size').strip(),
        'density': run('shell', 'wm', 'density').strip(),
        'clockTicksPerSecond': ticks,
        'mainThreadCpuResolutionMs': 1000 / ticks,
        'scene': {'name': 'dynamic_updated_authors', 'authorCount': len(authors), 'initialFocusedBounds': focused[0].get('bounds')},
        'workload': {'warmupMs': 5000, 'staticSampleMs': 5000, 'navigationChunks': 2, 'keysPerChunk': [22, 21, 22, 21], 'keyDelayMs': 200, 'repetitions': 3},
        'scriptSha256': hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
        'limitations': ['Main-thread CPU has kernel tick resolution; no sub-tick precision.', 'Online feed content below the author row may differ; no full-feed image equality claim.', 'ADB command timing is not physical remote input latency.', 'gfxinfo ring buffer and system diagnostics have overhead; this is separate from emulator FrameMetrics.', 'Temperature, GPU time, power and ART compilation state are not controlled.'],
    }
    (args.output / 'metadata.json').write_text(json.dumps(metadata, ensure_ascii=False, indent=2) + '\n')

    def snapshot() -> tuple[int, float]:
        rows = run('shell', 'cat', f'/proc/{pid}/task/{pid}/stat', '/proc/uptime').splitlines()
        stats = rows[0].rsplit(') ', 1)[1].split()
        return int(stats[11]) + int(stats[12]), float(rows[1].split()[0])

    samples = []
    for scenario in ['static', 'navigation']:
        for iteration in range(1, 4):
            time.sleep(5)
            chunks = []
            for chunk in range(1 if scenario == 'static' else 2):
                prefix = f'{scenario}-{iteration}-{chunk + 1}'
                old_raw = run('shell', 'dumpsys', 'gfxinfo', PACKAGE, 'framestats')
                (args.output / f'{prefix}-pre-frames.txt').write_text(old_raw)
                old_ids = {f.get('IntendedVsync') for f in parse_frames(old_raw)}
                run('shell', 'dumpsys', 'gfxinfo', PACKAGE, 'reset')
                start_cpu, start_wall = snapshot()
                if scenario == 'static':
                    time.sleep(5)
                else:
                    for key in [22, 21, 22, 21]:
                        run('shell', 'input', 'keyevent', str(key))
                        time.sleep(.2)
                end_cpu, end_wall = snapshot()
                raw = run('shell', 'dumpsys', 'gfxinfo', PACKAGE, 'framestats')
                (args.output / f'{prefix}-frames.txt').write_text(raw)
                frames = [f for f in parse_frames(raw) if f.get('IntendedVsync') not in old_ids]
                elapsed = (end_wall - start_wall) * 1000
                if elapsed <= 0 or end_cpu < start_cpu:
                    raise RuntimeError('Invalid monotonic window or process restarted.')
                chunks.append({'elapsedMs': elapsed, 'mainThreadCpuMs': (end_cpu - start_cpu) / ticks * 1000, 'frames': frames})
            mem = run('shell', 'dumpsys', 'meminfo', PACKAGE)
            (args.output / f'{scenario}-{iteration}-meminfo.txt').write_text(mem)
            samples.append({'scenario': scenario, 'iteration': iteration, 'chunks': chunks})
            (args.output / 'samples.json').write_text(json.dumps(samples, ensure_ascii=False, indent=2) + '\n')
            print(f'{args.label}: {scenario} iteration {iteration} saved', flush=True)
    run('shell', 'uiautomator', 'dump', '/sdcard/biliwave-perf-ui.xml')
    ending = ET.fromstring(run('shell', 'cat', '/sdcard/biliwave-perf-ui.xml'))
    ending_focus = [n for n in ending.iter('node') if n.get('focused') == 'true']
    if len(ending_focus) != 1 or ending_focus[0].get('bounds') != metadata['scene']['initialFocusedBounds']:
        raise RuntimeError('Focus did not return to the initial author; keep samples as failed run.')
    (args.output / 'complete.json').write_text(json.dumps({'complete': True, 'samples': len(samples)}, indent=2) + '\n')


if __name__ == '__main__':
    main()
