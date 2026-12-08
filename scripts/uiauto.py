"""Helpers to drive Spotted on an emulator through the accessibility tree (used by e2e.py and demo.py).

Originally: end-to-end run of the release APK on an Android emulator, driven through the accessibility tree.

Installs Spotted and Solana Mobile's FakeWallet, scans the bundled sample receipts, opens a company,
gets a live Jupiter quote, connects the wallet over Mobile Wallet Adapter and asks it to sign the swap.
Saves a screenshot at each step (out/NN_name.png) and fails loudly if something expected is missing.

    python3 scripts/e2e.py spotted.apk fakewallet.apk out/
"""
import re
import subprocess
import sys
import time
import threading
import xml.etree.ElementTree as ET

APK, WALLET, OUT = sys.argv[1], sys.argv[2], sys.argv[3].rstrip('/')
PKG = 'app.spotted.seeker'
step = 0


def adb(*a, check=True, capture=False):
    r = subprocess.run(['adb', *a], check=check, capture_output=True, text=not capture)
    return r.stdout


def nodes():
    for _ in range(5):
        raw = subprocess.run(['adb', 'exec-out', 'uiautomator', 'dump', '/dev/tty'], capture_output=True).stdout.decode('utf-8', 'ignore')
        s, e = raw.find('<?xml'), raw.rfind('</hierarchy>')
        if s >= 0 and e > 0:
            try:
                return list(ET.fromstring(raw[s:e + 12]).iter('node'))
            except ET.ParseError:
                pass
        time.sleep(0.7)
    return []


def label(n):
    return (n.get('text') or '') + ' ' + (n.get('content-desc') or '')


def find(pattern, timeout=20, exact=False):
    end = time.time() + timeout
    rx = re.compile(pattern, re.I)
    while time.time() < end:
        ns = nodes()
        # The emulator's own launcher sometimes stalls on CI; wave its dialog away.
        anr = [n for n in ns if "isn't responding" in label(n)]
        if anr:
            for n in ns:
                if label(n).strip() in ('Wait', 'Wait Wait'):
                    m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', n.get('bounds', ''))
                    if m:
                        x1, y1, x2, y2 = map(int, m.groups())
                        adb('shell', 'input', 'tap', str((x1 + x2) // 2), str((y1 + y2) // 2))
            time.sleep(1.5)
            adb('shell', 'am', 'start', '-n', f'{PKG}/app.spotted.MainActivity')
            time.sleep(2)
            continue
        for n in ns:
            t = label(n).strip()
            if (t.lower() == pattern.lower()) if exact else rx.search(t):
                m = re.match(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]', n.get('bounds', ''))
                if m:
                    x1, y1, x2, y2 = map(int, m.groups())
                    return (x1 + x2) // 2, (y1 + y2) // 2, t
        time.sleep(0.8)
    return None


def need(pattern, timeout=25, exact=False):
    r = find(pattern, timeout, exact)
    if not r:
        shot('FAILED_' + re.sub(r'\W+', '_', pattern)[:30])
        texts = [label(n).strip() for n in nodes() if label(n).strip()]
        crash = subprocess.run(['adb', 'logcat', '-d', '-t', '400', '*:E'], capture_output=True, text=True).stdout
        print('\n'.join(l for l in crash.splitlines() if 'spotted' in l.lower() or 'AndroidRuntime' in l or 'FATAL' in l)[-6000:])
        if not SOFT:
            finish()
        raise SystemExit(f'Missing on screen: {pattern!r}\nVisible: {texts[:60]}')
    print(f'  saw {r[2][:70]!r}')
    return r


def tap(pattern, timeout=25, exact=False):
    x, y, t = need(pattern, timeout, exact)
    adb('shell', 'input', 'tap', str(x), str(y))
    print(f'  tapped {t[:60]!r}')
    time.sleep(1.2)


T0 = time.time()
marks = []
SOFT = False


def mark(name):
    marks.append((round(time.time() - T0, 1), name))
    open(f'{OUT}/marks.txt', 'w').write('\n'.join(f'{t}\t{n}' for t, n in marks))


def shot(name):
    global step
    step += 1
    mark(name)
    png = subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout
    open(f'{OUT}/{step:02d}_{name}.png', 'wb').write(png)
    print(f'[{step:02d}] {name}')


def swipe_up(px=900):
    adb('shell', 'input', 'swipe', '540', '1800', '540', str(1800 - px), '450')
    time.sleep(1.0)


def back():
    adb('shell', 'input', 'keyevent', '4')
    time.sleep(1.2)



# Record the whole run in back-to-back 170 s pieces (screenrecord's limit is 180 s).
recording = True
pieces = []


def recorder():
    k = 0
    while recording:
        k += 1
        pieces.append((k, round(time.time() - T0, 2)))
        subprocess.run(['adb', 'shell', 'screenrecord', '--bit-rate', '8000000', '--time-limit', '170', f'/sdcard/run_{k}.mp4'])




def finish():
    global recording
    recording = False
    subprocess.run(['adb', 'shell', 'pkill', '-SIGINT', 'screenrecord'])
    time.sleep(4)
    for k, start in pieces:
        subprocess.run(['adb', 'pull', f'/sdcard/run_{k}.mp4', f'{OUT}/run_{k}.mp4'])
    open(f'{OUT}/pieces.txt', 'w').write('\n'.join(f'{k}\t{t}' for k, t in pieces))

def install_and_record():
    global T0
    adb('install', '-r', '-g', WALLET)
    adb('install', '-r', '-g', APK)
    adb('shell', 'settings', 'put', 'global', 'window_animation_scale', '0.5')
    # The emulator's launcher stalls on CI machines; don't let its "isn't responding" dialog cover the app.
    adb('shell', 'settings', 'put', 'global', 'hide_error_dialogs', '1', check=False)
    T0 = time.time()
    threading.Thread(target=recorder, daemon=True).start()
    time.sleep(1)


def launch():
    adb('shell', 'am', 'start', '-W', '-n', f'{PKG}/app.spotted.MainActivity')


def share_image(local_path, name):
    """Puts an image in the emulator's gallery and shares it to Spotted, as a user would from Photos or Gmail."""
    adb('push', local_path, f'/sdcard/Pictures/{name}')
    adb('shell', 'content', 'call', '--method', 'scan_volume', '--uri', 'content://media', '--arg', 'external_primary', check=False)
    time.sleep(2)
    out = subprocess.run(['adb', 'shell', 'content', 'query', '--uri', 'content://media/external/images/media',
                          '--projection', '_id:_display_name'], capture_output=True, text=True).stdout
    ids = [re.search(r'_id=(\d+)', l).group(1) for l in out.splitlines() if name in l and re.search(r'_id=(\d+)', l)]
    if not ids:
        raise SystemExit(f'{name} not in MediaStore: {out[:300]}')
    adb('shell', 'am', 'start', '-a', 'android.intent.action.SEND', '-t', 'image/png',
        '--eu', 'android.intent.extra.STREAM', f'content://media/external/images/media/{ids[-1]}',
        '--grant-read-uri-permission', '-n', f'{PKG}/app.spotted.MainActivity')
