#!/usr/bin/env python3
"""Verify the actual system IME opens from both search action rows on an emulator."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import subprocess
import time
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--adb', default='adb', help='Path to adb (defaults to PATH)')
parser.add_argument('--serial', default='emulator-5554')
parser.add_argument('--output', required=True, type=Path)
args = parser.parse_args()
if not args.serial.startswith('emulator-'):
    parser.error('Only emulator navigation is allowed; do not drive a user TV.')
adb = [args.adb, '-s', args.serial]
args.output.mkdir(parents=True, exist_ok=True)
record = {'serial': args.serial, 'scriptSha256': hashlib.sha256(Path(__file__).read_bytes()).hexdigest(), 'cases': [], 'scope': 'Real emulator InputMethodManager/service state, not TV hardware verification'}

def run(*parts):
    return subprocess.check_output([*adb, *parts], text=True, stderr=subprocess.STDOUT, timeout=15)

def tree():
    run('shell', 'uiautomator', 'dump', '/sdcard/biliwave-ime-smoke.xml')
    return ET.fromstring(run('shell', 'cat', '/sdcard/biliwave-ime-smoke.xml'))

def tap_node(node):
    left, top, right, bottom = map(int, re.findall(r'\d+', node.get('bounds')))
    run('shell', 'input', 'tap', str((left + right) // 2), str((top + bottom) // 2))

def ime():
    text = run('shell', 'dumpsys', 'input_method')
    return {'inputShown': bool(re.search(r'\bmInputShown=true\b', text)),
            'inputViewShown': bool(re.search(r'\bmIsInputViewShown=true\b', text))}

def wait_for(shown):
    deadline = time.monotonic() + 6
    while time.monotonic() < deadline:
        state = ime()
        if state['inputShown'] == shown and (not shown or state['inputViewShown']):
            return state
        time.sleep(.15)
    raise AssertionError('IME visibility did not become ' + str(shown) + ': ' + str(ime()))

original = run('shell', 'settings', 'get', 'secure', 'show_ime_with_hard_keyboard').strip()
try:
    run('shell', 'am', 'force-stop', 'io.github.mr5.biliwave.debug')
    run('shell', 'am', 'start', '-n', 'io.github.mr5.biliwave.debug/dev.frost819.newbv.app.MainActivity')
    deadline = time.monotonic() + 12
    while True:
        nodes = list(tree().iter('node'))
        search = next((n for n in nodes if n.get('text') == '搜索' or n.get('content-desc') == '搜索'), None)
        if search is not None:
            tap_node(search)
            break
        if time.monotonic() >= deadline:
            raise AssertionError('Search navigation did not become available after launch')
        time.sleep(.2)
    # This is an emulator-only compatibility check; restore the setting even on failure.
    run('shell', 'settings', 'put', 'secure', 'show_ime_with_hard_keyboard', '0')
    for label, index in [('top_system_action', 0), ('bottom_system_action', -1)]:
        buttons = [n for n in tree().iter('node') if n.get('text') == '键盘' or n.get('content-desc') == '键盘']
        assert len(buttons) == 2, 'Both system input actions must be present'
        tap_node(buttons[index])
        state = wait_for(True)
        record['cases'].append({'name': label, 'hardwareKeyboardImeSetting': 0, **state, 'passed': True})
        print('PASS:', label, state, flush=True)
        run('shell', 'input', 'keyevent', 'KEYCODE_BACK')
        wait_for(False)
        time.sleep(.3)
    record['passed'] = True
except Exception as error:
    record['passed'] = False
    record['failure'] = type(error).__name__ + ': ' + str(error)
    raise
finally:
    if original == 'null':
        run('shell', 'settings', 'delete', 'secure', 'show_ime_with_hard_keyboard')
    else:
        run('shell', 'settings', 'put', 'secure', 'show_ime_with_hard_keyboard', original)
    record['originalSettingRestored'] = run('shell', 'settings', 'get', 'secure', 'show_ime_with_hard_keyboard').strip() == original
    (args.output / 'system-ime.json').write_text(json.dumps(record, ensure_ascii=False, indent=2) + '\n')
