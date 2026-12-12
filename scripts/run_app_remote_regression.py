#!/usr/bin/env python3
"""Exercise the packaged app's local remote portal on an emulator, without ADB key injection for remote actions."""
import argparse
import hashlib
from http.client import HTTPResponse
import io
import json
from pathlib import Path
import re
import statistics
import subprocess
import time
import urllib.parse
import xml.etree.ElementTree as ET


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--adb', default='adb', help='Path to adb (defaults to PATH)')
    parser.add_argument('--serial', default='emulator-5554')
    parser.add_argument('--output', required=True, type=Path)
    args = parser.parse_args()
    if not args.serial.startswith('emulator-'):
        parser.error('This navigation regression is limited to an emulator; never drive a user TV.')
    args.output.mkdir(parents=True, exist_ok=True)
    adb = [args.adb, '-s', args.serial]
    package = 'io.github.mr5.biliwave.debug'
    activity = package + '/dev.frost819.newbv.app.MainActivity'
    cookie = ''
    host = ''
    latencies = []
    result = {'scriptSha256': hashlib.sha256(Path(__file__).read_bytes()).hexdigest(), 'serial': args.serial,
              'cases': [], 'latencyScope': 'emulator loopback HTTP including adb shell transport; not a TV or iPhone performance claim'}

    def save():
        (args.output / 'result.json').write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')

    def run(*parts):
        return subprocess.check_output([*adb, *parts], text=True, stderr=subprocess.STDOUT, timeout=15)

    def passed(name):
        result['cases'].append({'name': name, 'passed': True})
        save()
        print('PASS:', name, flush=True)

    def tree():
        run('shell', 'uiautomator', 'dump', '/sdcard/biliwave-remote-regression.xml')
        return ET.fromstring(run('shell', 'cat', '/sdcard/biliwave-remote-regression.xml'))

    def click(label):
        nodes = list(tree().iter('node'))
        matches = [n for n in nodes if label in (n.get('text'), n.get('content-desc'))]
        if not matches:
            raise AssertionError('UI entry not found: ' + label)
        left, top, right, bottom = map(int, re.findall(r'\d+', matches[0].get('bounds')))
        run('shell', 'input', 'tap', str((left + right) // 2), str((top + bottom) // 2))

    def has_text(text):
        return any(text in n.get('text', '') for n in tree().iter('node'))

    def wait_for(check, timeout=6):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            if check():
                return
            time.sleep(.2)
        raise AssertionError('Timed out waiting for app state')

    class SocketBytes:
        def __init__(self, data):
            self.data = data

        def makefile(self, *_args):
            return io.BytesIO(self.data)

    def http(path, method='GET', text=None, command=None, name=None, revision=None, with_cookie=True):
        payload = b''
        if text is not None:
            fields = {'text': text}
            if revision is not None:
                fields['revision'] = str(revision)
            payload = urllib.parse.urlencode(fields).encode()
        if command is not None:
            payload = urllib.parse.urlencode({'command': command}).encode()
        if name is not None:
            payload = urllib.parse.urlencode({'name': name}).encode()
        headers = {'Host': host + ':8278', 'Connection': 'close', 'Accept': 'application/json',
                   'Origin': 'http://' + host + ':8278'}
        if with_cookie and cookie:
            headers['Cookie'] = cookie
        if method == 'POST':
            headers['Content-Type'] = 'application/x-www-form-urlencoded'
            headers['Content-Length'] = str(len(payload))
        wire = (f'{method} {path} HTTP/1.1\r\n' + ''.join(f'{k}: {v}\r\n' for k, v in headers.items()) + '\r\n').encode() + payload
        started = time.perf_counter()
        response = subprocess.run([*adb, 'shell', 'toybox', 'nc', '-w', '2', '-W', '3', host, '8278'],
                                  input=wire, capture_output=True, timeout=8)
        if not response.stdout.startswith(b'HTTP/'):
            raise ConnectionError('No app HTTP response')
        parsed = HTTPResponse(SocketBytes(response.stdout))
        parsed.begin()
        body = parsed.read()
        if method == 'POST' and path in ('/input', '/api/control') and parsed.status == 200:
            latencies.append((time.perf_counter() - started) * 1000)
        return parsed.status, dict(parsed.getheaders()), body

    def status():
        code, _headers, body = http('/api/input/status')
        assert code == 200, code
        return json.loads(body)

    def control(command):
        code, _headers, body = http('/api/control', method='POST', command=command)
        assert code == 200 and json.loads(body)['ok'] is True, (command, code)

    try:
        run('shell', 'am', 'force-stop', package)
        run('shell', 'am', 'start', '-n', activity)
        time.sleep(1)
        click('搜索')
        time.sleep(.4)
        click('手机')
        time.sleep(.4)
        nodes = list(tree().iter('node'))
        url = next(n.get('text') for n in nodes if re.fullmatch(r'http://[\d.]+:8278/input', n.get('text', '')))
        host = urllib.parse.urlparse(url).hostname
        # Pair with the temporary QR URL displayed in app private UI state, read only for this emulator run.
        # The visible six-digit code supports the standalone iOS container too.
        pairing_code = next(n.get('text').split()[-1] for n in nodes if n.get('text', '').startswith('配对码 '))
        # Form pairing uses its own code field; keep credentials out of files and command arguments.
        pair_wire = urllib.parse.urlencode({'code': pairing_code}).encode()
        raw = (f'POST /pair HTTP/1.1\r\nHost: {host}:8278\r\nOrigin: http://{host}:8278\r\n'
               'Content-Type: application/x-www-form-urlencoded\r\nConnection: close\r\n'
               f'Content-Length: {len(pair_wire)}\r\n\r\n').encode() + pair_wire
        raw_response = subprocess.run([*adb, 'shell', 'toybox', 'nc', '-w', '2', '-W', '3', host, '8278'],
                                      input=raw, capture_output=True, check=True, timeout=8)
        parsed = HTTPResponse(SocketBytes(raw_response.stdout)); parsed.begin(); parsed.read()
        assert parsed.status == 303, parsed.status
        cookie = parsed.getheader('Set-Cookie').split(';', 1)[0]
        assert status()['ready'] is False and status()['controlReady'] is True
        passed('six_digit_pairing_and_live_ready_state')
        code, _headers, body = http('/input')
        assert code == 200 and b'apple-mobile-web-app-capable' in body and b'/input/manifest.webmanifest' in body
        for path in ('app.js', 'style.css', 'manifest.webmanifest', 'icon-180.png', 'icon-192.png', 'icon-512.png'):
            code, _headers, asset = http('/input/' + path, with_cookie=not path.startswith('icon-'))
            assert code == 200 and asset, path
        passed('packaged_web_assets_and_home_screen_metadata')
        model_name = '我的 iPhone 16 Pro'
        assert http('/api/pairing/name', method='POST', name=model_name)[0] == 200
        assert json.loads(http('/api/pairing/device')[2])['name'] == model_name
        passed('current_device_name_is_saved_and_returned')
        control('ok')
        wait_for(lambda: not has_text('刷新二维码'))
        passed('web_confirm_closes_focused_native_dialog')
        click('手机')
        time.sleep(.3)
        control('back')
        wait_for(lambda: not has_text('刷新二维码'))
        passed('web_back_closes_focused_native_dialog')
        click('手机')
        time.sleep(.3)
        click('管理配对')
        assert has_text(model_name), 'Custom model missing from native pairing list'
        control('back')
        wait_for(lambda: has_text('刷新二维码'))
        control('back')
        wait_for(lambda: not has_text('刷新二维码'))
        passed('native_pairing_manager_shows_model_and_returns_one_level')
        # A visible search page is not sufficient: only the focused editor accepts text.
        assert status()['ready'] is False
        assert http('/input', method='POST', text='未聚焦拒绝')[0] == 409
        control('up')
        wait_for(lambda: status()['ready'] is True)
        passed('web_up_enters_editor_and_enables_live_input')
        for text in ('手机测试 中文 😀', '手机测试 中文 😀', ''):
            code, _headers, body = http('/input', method='POST', text=text, revision=status()['revision'])
            assert code == 200 and json.loads(body)['ok'] is True, code
            if text:
                assert has_text(text), 'Acknowledged text missing from input UI'
        assert status()['text'] == '' and status()['revision'] >= 2
        passed('real_search_ui_updates_repeated_unicode_and_empty_text')
        control('cancelInput')
        wait_for(lambda: status()['ready'] is False)
        assert http('/input', method='POST', text='取消后拒绝')[0] == 409
        passed('web_cancel_blurs_editor_and_returns_remote_mode')
        control('up')
        wait_for(lambda: status()['ready'] is True)
        control('down')
        wait_for(lambda: status()['ready'] is False)
        passed('web_down_leaves_focused_editor')
        click('A')
        wait_for(lambda: status()['text'] == 'A')
        passed('native_keyboard_edit_is_published_to_web_status')
        # Emulator-only volume round trip: save and restore system media volume.
        before = int(re.search(r'volume is (\d+)', run('shell', 'cmd', 'media_session', 'volume', '--stream', '3', '--get')).group(1))
        base = before
        try:
            control('volumeUp')
            volume = run('shell', 'cmd', 'media_session', 'volume', '--stream', '3', '--get')
            wait_for(lambda: f'volume is {base + 1} ' in run('shell', 'cmd', 'media_session', 'volume', '--stream', '3', '--get'))
            control('volumeDown')
            volume = run('shell', 'cmd', 'media_session', 'volume', '--stream', '3', '--get')
            wait_for(lambda: f'volume is {base} ' in run('shell', 'cmd', 'media_session', 'volume', '--stream', '3', '--get'))
            control('mute')
            control('mute')
        finally:
            run('shell', 'cmd', 'media_session', 'volume', '--stream', '3', '--set', str(before))
        passed('web_volume_changes_system_media_stream_and_restores_level')
        for command in ('up', 'down', 'left', 'right', 'playPause'):
            control(command)
        passed('web_direction_and_media_keys_reach_current_app_window')
        click('我的')
        wait_for(lambda: status()['ready'] is False and status()['controlReady'] is True)
        assert http('/input', method='POST', text='不可输入')[0] == 409
        control('left')
        passed('outside_search_text_is_rejected_remote_remains_available')
        run('shell', 'input', 'keyevent', '3')  # Emulator harness only; this key is never offered by the web API.
        time.sleep(.6)
        try:
            http('/api/input/status')
        except ConnectionError:
            passed('activity_background_closes_listener')
        else:
            raise AssertionError('Listener still reachable while app is in background')
        run('shell', 'am', 'start', '-n', activity)
        time.sleep(.8)
        wait_for(lambda: status()['controlReady'] is True, timeout=8)
        passed('foreground_reuses_bookmark_and_browser_pairing')
        run('shell', 'am', 'force-stop', package)
        run('shell', 'am', 'start', '-n', activity)
        time.sleep(1)
        wait_for(lambda: status()['controlReady'] is True, timeout=8)
        assert json.loads(http('/api/pairing/device')[2])['name'] == model_name
        passed('process_restart_preserves_browser_pairing')
        result['version'] = next(line.strip() for line in run('shell', 'dumpsys', 'package', package).splitlines() if 'versionName=' in line)
        result['acknowledgedRequests'] = len(latencies)
        result['ackRoundTripMs'] = {'median': round(statistics.median(latencies), 2),
                                    'max': round(max(latencies), 2), 'samples': [round(x, 2) for x in latencies]}
        result['passed'] = True
        save()
    except Exception as error:
        result['passed'] = False
        result['failure'] = type(error).__name__ + ': ' + str(error)
        save()
        raise


if __name__ == '__main__':
    main()
