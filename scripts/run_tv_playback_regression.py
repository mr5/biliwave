#!/usr/bin/env python3
"""Bounded TV playback checks; standby is explicit opt-in, never the default."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import struct
import subprocess
import time
import xml.etree.ElementTree as ET
from PIL import Image


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--serial', required=True)
    parser.add_argument('--output', type=Path, required=True)
    parser.add_argument('--ocr', type=Path, required=True)
    parser.add_argument('--sleep-on-exit', action='store_true', help='Only with explicit user authorization for this run.')
    args = parser.parse_args()
    adb = [str(Path.home() / 'Library/Android/sdk/platform-tools/adb'), '-s', args.serial]
    args.output.mkdir(parents=True, exist_ok=False)
    events = []
    result = {'schemaVersion': 1, 'scriptSha256': hashlib.sha256(Path(__file__).read_bytes()).hexdigest(), 'cases': [], 'events': events}

    def save():
        (args.output / 'result.json').write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')

    def run(*items):
        return subprocess.check_output([*adb, *items], text=True, stderr=subprocess.STDOUT, timeout=20)

    def key(code):
        run('shell', 'input', 'keyevent', str(code))
        time.sleep(.4)

    def tree():
        for _ in range(3):
            if 'dumped to' in run('shell', 'uiautomator', 'dump', '/sdcard/biliwave-e2e.xml'):
                return ET.fromstring(run('shell', 'cat', '/sdcard/biliwave-e2e.xml'))
            time.sleep(.5)
        raise RuntimeError('No fresh accessibility root after 3 attempts')

    def norm(text):
        return re.sub(r'\s+', '', text or '')

    def click(label, scrolls=0):
        for attempt in range(scrolls + 1):
            nodes = list(tree().iter('node'))
            found = [n for n in nodes if norm(label) in [norm(n.get('text')), norm(n.get('content-desc'))]]
            if not found:
                found = [n for n in nodes if norm(label) in norm(n.get('text')) or norm(label) in norm(n.get('content-desc'))]
            if found:
                n = found[0]
                x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
                run('shell', 'input', 'tap', str((x1 + x2) // 2), str((y1 + y2) // 2))
                events.append({'action': 'click', 'label': label, 'bounds': n.get('bounds')})
                save()
                time.sleep(.5)
                return
            if attempt < scrolls:
                run('shell', 'input', 'swipe', '1600', '900', '1600', '350', '400')
                time.sleep(.5)
        raise RuntimeError(f'UI target not found within {scrolls + 1} snapshots: {label}')

    def shot(name):
        run('shell', 'screencap', '/sdcard/biliwave-e2e-frame')
        raw = args.output / (name + '.raw')
        run('pull', '/sdcard/biliwave-e2e-frame', str(raw))
        data = raw.read_bytes()
        width, height, fmt, _ = struct.unpack('<4I', data[:16])
        if fmt != 1 or len(data) != 16 + width * height * 4:
            raise RuntimeError('Unsupported screenshot format')
        path = args.output / (name + '.png')
        Image.frombytes('RGBA', (width, height), data[16:]).save(path)
        raw.unlink()
        words = json.loads(subprocess.check_output([str(args.ocr), str(path)], text=True, timeout=20))
        (args.output / (name + '-ocr.json')).write_text(json.dumps(words, ensure_ascii=False, indent=2) + '\n')
        return '\n'.join(words)

    try:
        if 'mWakefulness=Awake' not in run('shell', 'dumpsys', 'power'):
            raise RuntimeError('TV is not already awake')
        if not Path('docs/performance/runs/2026-10-24-tv/after/complete.json').exists():
            raise RuntimeError('UI benchmark must finish before playback automation')
        click('我的')
        click('历史记录')
        for name, title, expected in [('landscape', '价格离谱！999元', (3840, 2160)), ('pps-portrait', '极为先进的双向', (1080, 1920))]:
            current = {'name': name, 'titleContains': title, 'expectedResolution': list(expected), 'status': 'running'}
            result['cases'].append(current)
            save()
            click(title, scrolls=4)
            click('播放')
            time.sleep(3)
            key(20)
            click('简介')
            click('从头开始')
            time.sleep(20)
            text = shot(name)
            size = re.search(r'resolution\s*:\s*(\d+)\s*[x×]\s*(\d+)', text, re.I)
            avg = re.search(r'Avg\s*=\s*(\d+(?:\.\d+)?)', text, re.I)
            low = re.search(r'Low\s*=\s*(\d+(?:\.\d+)?)', text, re.I)
            current['ocrText'] = text
            current['resolution'] = list(map(int, size.groups())) if size else None
            current['avgFps'] = float(avg.group(1)) if avg else None
            current['onePercentLowFps'] = float(low.group(1)) if low else None
            current['status'] = 'pass' if current['resolution'] == list(expected) and avg and low else 'fail'
            save()
            key(127)
            # Pause does not open controls; two Back presses exit playback, third returns to history.
            for _ in range(3):
                key(4)
            if current['status'] != 'pass':
                raise RuntimeError(f'{name}: required resolution/FPS missing; no manual retry')
        result['complete'] = True
    except Exception as error:
        result['complete'] = False
        result['failure'] = str(error)
    finally:
        # Restore the known original diagnostic preference through the last played video.
        try:
            click('价格离谱！999元', scrolls=4)
            click('播放')
            time.sleep(2)
            key(127)
            key(20)
            click('调试设置')
            click('显示调试信息')
            result['originalDebugOffRestored'] = True
        except Exception as error:
            result['originalDebugOffRestored'] = False
            result['cleanupFailure'] = str(error)
        if args.sleep_on_exit:
            key(3)
            key(223)
        result['sleepRequested'] = args.sleep_on_exit
        result['tvAsleep'] = 'mWakefulness=Asleep' in run('shell', 'dumpsys', 'power')
        save()
        print(json.dumps({k: v for k, v in result.items() if k != 'events' and k != 'cases'}, ensure_ascii=False))
        if not result.get('complete') or (args.sleep_on_exit and not result['tvAsleep']):
            raise SystemExit(1)


if __name__ == '__main__':
    main()
