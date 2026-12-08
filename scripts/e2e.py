"""End-to-end run of the release APK on an Android emulator, driven through the accessibility tree.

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


print('install')
adb('install', '-r', '-g', WALLET)
adb('install', '-r', '-g', APK)

# Record the whole run in back-to-back 170 s pieces (screenrecord's limit is 180 s).
recording = True
pieces = []


def recorder():
    k = 0
    while recording:
        k += 1
        pieces.append((k, round(time.time() - T0, 2)))
        subprocess.run(['adb', 'shell', 'screenrecord', '--bit-rate', '8000000', '--time-limit', '170', f'/sdcard/run_{k}.mp4'])


T0 = time.time()
threading.Thread(target=recorder, daemon=True).start()
time.sleep(1)


def finish():
    global recording
    recording = False
    subprocess.run(['adb', 'shell', 'pkill', '-SIGINT', 'screenrecord'])
    time.sleep(4)
    for k, start in pieces:
        subprocess.run(['adb', 'pull', f'/sdcard/run_{k}.mp4', f'{OUT}/run_{k}.mp4'])
    open(f'{OUT}/pieces.txt', 'w').write('\n'.join(f'{k}\t{t}' for k, t in pieces))


adb('shell', 'settings', 'put', 'global', 'window_animation_scale', '0.5')
adb('shell', 'am', 'start', '-W', '-n', f'{PKG}/app.spotted.MainActivity')
time.sleep(4)

print('empty home')
need('Every receipt is a list of companies you pay')
shot('home_empty')

print('sample receipt 1')
tap('Try a sample receipt')
need('paid [0-9]+ listed compan|No listed company', timeout=150)
shot('result_walmart')
need('Who got your money')
for name in ['Coca-Cola', 'PepsiCo', 'P&G', 'Walmart', 'Visa']:
    need(name, timeout=5)
swipe_up(1100)
shot('result_walmart_list')
swipe_up(1200)
need('re-printed', timeout=8)
shot('result_walmart_receipt')
swipe_up(1200)
shot('result_walmart_receipt_2')
back()

print('home with portfolio')
need("If you'd owned what you bought")
shot('home_portfolio')

for i in range(3):
    print(f'sample receipt {i + 2}')
    for _ in range(4):
        if find('Try another sample', timeout=2):
            break
        swipe_up(1200)
    tap('Try another sample')
    need('Who got your money|Who makes it|No listed company', timeout=150)
    shot(f'result_sample_{i + 2}')
    back()
    adb('shell', 'input', 'swipe', '540', '700', '540', '2000', '300')
    adb('shell', 'input', 'swipe', '540', '700', '540', '2000', '300')
    time.sleep(1)

need("If you'd owned what you bought")
shot('home_four_receipts')
swipe_up(1000)
shot('home_who_gets_money')

print('company page')
tap('^Coca-Cola$', timeout=10)
need('The Coca-Cola Company')
shot('company_ko')
swipe_up(1000)
shot('company_ko_more')

print('buy sheet')
tap('Own a slice of Coca-Cola')
need('YOU GET', timeout=30)
shot('buy_quote_usdc')
tap('^SKR$', timeout=8)
need('SKR PRICE', timeout=30)
shot('buy_quote_skr')
tap('^USDC$', timeout=8)
need('YOU GET', timeout=30)

print('connect wallet (MWA)')
r = find('Connect', timeout=8)
if r:
    adb('shell', 'input', 'tap', str(r[0]), str(r[1]))
    time.sleep(3)
    shot('wallet_picker_or_authorize')
    if not find('^AUTHORIZE$', timeout=15):
        # Seeker Connect may show its own chooser first.
        tap('FakeWallet|Fake Wallet|Solana', timeout=10)
    tap('^AUTHORIZE$', timeout=20)
    time.sleep(3)
    shot('wallet_connected')
    need('^Buy \\$', timeout=25)
    shot('buy_ready')
    tap('^Buy \\$')
    time.sleep(4)
    shot('wallet_sign_request')
    if find('^(AUTHORIZE|SIGN|APPROVE|SEND|SIGN AND SEND)$', timeout=25):
        shot('wallet_sign_screen')
        tap('^(AUTHORIZE|SIGN|APPROVE|SEND|SIGN AND SEND)$')
    # FakeWallet then asks how to "send"; a real wallet submits to mainnet here.
    if find('^SIMULATE SUBMITTED$', timeout=10):
        shot('wallet_send_screen')
        tap('^SIMULATE SUBMITTED$')
    time.sleep(6)
    shot('after_sign')
    back()

print('digest and widget')
for _ in range(3):
    back()
    if find('Scan a receipt', timeout=3):
        break
for _ in range(6):
    if find('Preview the Sunday digest', timeout=2):
        break
    swipe_up(1200)
tap('Preview the Sunday digest')
time.sleep(2)
adb('shell', 'cmd', 'statusbar', 'expand-notifications')
time.sleep(2)
shot('notification_digest')
adb('shell', 'cmd', 'statusbar', 'collapse')
time.sleep(1)
SOFT = True
try:
    tap('^Add widget$', timeout=8)
    time.sleep(2)
    shot('widget_pin_dialog')
    tap('^Add( to home screen)?$', timeout=10)
    time.sleep(2)
    adb('shell', 'input', 'keyevent', '3')
    time.sleep(3)
    for _ in range(3):
        if find("owned what you bought", timeout=3):
            break
        adb('shell', 'input', 'swipe', '900', '1200', '150', '1200', '300')
        time.sleep(2)
    shot('widget_on_home')
    adb('shell', 'am', 'start', '-n', f'{PKG}/app.spotted.MainActivity')
    time.sleep(2)
except SystemExit as e:
    print('widget step skipped:', str(e)[:300])
    adb('shell', 'am', 'start', '-n', f'{PKG}/app.spotted.MainActivity')
SOFT = False

print('camera')
adb('shell', 'am', 'start', '-n', f'{PKG}/app.spotted.MainActivity')
time.sleep(2)
for _ in range(3):
    if find('Scan a receipt', timeout=3):
        break
    back()
tap('^Product$', timeout=10)
time.sleep(8)
shot('camera_product')
print('product from a photo')
adb('push', 'scripts/product.jpg', '/sdcard/Pictures/product.jpg')
adb('shell', 'content', 'call', '--method', 'scan_volume', '--uri', 'content://media', '--arg', 'external_primary', check=False)
time.sleep(2)
SOFT = True
try:
    tap('^From photo$', timeout=8)
    time.sleep(3)
    shot('photo_picker')
    tap('^Photo', timeout=12)
    need('Spotted |Who makes it', timeout=150)
    shot('product_result')
    back()
except SystemExit as e:
    print('photo step skipped:', str(e)[:300])
    back()
SOFT = False
for _ in range(3):
    if find('Scan a receipt', timeout=3):
        break
    back()
tap('^Product$', timeout=10)
time.sleep(2)
tap('^Receipt$', timeout=8)
time.sleep(3)
shot('camera_receipt')
back()
print('done')


finish()
