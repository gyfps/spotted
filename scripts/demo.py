"""Records the demo walkthrough on an emulator, at a pace a person can follow.

Same helpers as e2e.py, but it lingers on each screen and scrolls slowly. Writes the screen
recording (run_N.mp4), the time of each step (marks.txt) and screenshots to OUT.

    python3 scripts/demo.py spotted.apk fakewallet.apk out/
"""
import time

import uiauto
from uiauto import adb, back, find, install_and_record, launch, mark, need, shot, tap, finish


def scroll(px=700, ms=1400):
    adb('shell', 'input', 'swipe', '540', '1700', '540', str(1700 - px), str(ms))
    time.sleep(0.8)


def scroll_top():
    for _ in range(3):
        adb('shell', 'input', 'swipe', '540', '600', '540', '2100', '250')
    time.sleep(0.8)


def pause(s):
    time.sleep(s)


install_and_record()
launch()
pause(3)

need('Every receipt is a list of companies you pay')
shot('intro')
pause(4)

# 1. Scan a receipt (the camera, then the bundled sample so the run is reproducible).
tap('^Scan a receipt$')
pause(3)
shot('camera')
pause(2)
mark('tap_sample')
tap('^Sample$')
need('paid [0-9]+ listed compan', timeout=180)
shot('result')
pause(5)
mark('fix_open')
tap('^DORITOS NACHO CHS', timeout=10)
need('Who got this line', timeout=10)
shot('fix_line')
pause(3)
back()
pause(1)
scroll(650, 1800)
pause(2)
scroll(700, 1800)
shot('who_got_money')
pause(4)
back()

# 2. The shadow portfolio.
need("If you'd owned what you bought")
shot('home_first')
pause(4)

# More receipts, quickly.
for i in range(3):
    for _ in range(5):
        if find('Try another sample', timeout=2):
            break
        scroll(1100, 400)
    mark(f'sample_{i + 2}')
    tap('Try another sample')
    need('Who got your money|paid [0-9]+ listed', timeout=180)
    shot(f'result_{i + 2}')
    pause(3)
    back()
    scroll_top()

# An e-mailed receipt, from the gallery.
adb('push', 'app/src/main/assets/samples/ubereats.png', '/sdcard/Pictures/ubereats.png')
adb('shell', 'content', 'call', '--method', 'scan_volume', '--uri', 'content://media', '--arg', 'external_primary', check=False)
pause(1)
tap('^Scan a receipt$', timeout=10)
pause(1)
mark('photos')
tap('^Photos$', timeout=10)
pause(2)
tap('^Photo', timeout=12)
need('paid [0-9]+ listed compan', timeout=180)
shot('ubereats')
pause(4)
scroll(900, 1800)
pause(3)
back()
scroll_top()

# A subscription.
for _ in range(6):
    if find('^\\+ Add$', timeout=2):
        break
    scroll(1000, 600)
mark('sub_open')
tap('^\\+ Add$')
pause(1)
tap('^Netflix$', timeout=8)
pause(2)
shot('sub_sheet')
tap('^Add Netflix', timeout=8)
pause(1)
tap('^Netflix$', timeout=8)
need('has cost you', timeout=10)
shot('sub_result')
pause(4)
back()
scroll_top()

need("If you'd owned what you bought")
shot('home_portfolio')
pause(5)
scroll(800, 2000)
pause(2)
scroll(700, 2000)
shot('who_gets_money')
pause(4)

# 3. A company, and buying a slice of it.
tap('^Coca-Cola$', timeout=10)
need('The Coca-Cola Company')
shot('company')
pause(4)
scroll(700, 2000)
pause(3)
tap('Own a slice of Coca-Cola')
need('YOU GET', timeout=40)
shot('quote_usdc')
pause(3)
tap('^SKR$', timeout=8)
need('SKR PRICE', timeout=40)
shot('quote_skr')
pause(2)
scroll(500, 1200)
pause(3)
tap('^SOL$', timeout=8)
need('SOL PRICE', timeout=40)
shot('quote_sol')
pause(3)
tap('^USDC$', timeout=8)
need('YOU GET', timeout=40)
pause(1)
r = find('Connect', timeout=8)
if r:
    adb('shell', 'input', 'tap', str(r[0]), str(r[1]))
    need('^AUTHORIZE$', timeout=20)
    shot('wallet_authorize')
    pause(2)
    tap('^AUTHORIZE$')
need('^Buy \\$', timeout=25)
shot('buy_ready')
pause(2)
tap('^Buy \\$')
need('^AUTHORIZE$', timeout=40)
shot('wallet_sign')
pause(2)
tap('^AUTHORIZE$')
if find('^SIMULATE SUBMITTED$', timeout=12):
    pause(1)
    tap('^SIMULATE SUBMITTED$')
need('Sent to Solana|You own a slice', timeout=90)
shot('bought')
pause(4)
back()
back()

# 4. Spot a product.
scroll_top()
tap('^Product$', timeout=10)
pause(3)
shot('product_camera')
adb('push', 'scripts/product.jpg', '/sdcard/Pictures/product.jpg')
adb('shell', 'content', 'call', '--method', 'scan_volume', '--uri', 'content://media', '--arg', 'external_primary', check=False)
pause(1)
tap('^From photo$')
pause(2)
tap('^Photo', timeout=12)
need('is made by|Spotted ', timeout=180)
shot('product')
pause(5)
back()

# 5. The weekly digest and the widget.
for _ in range(6):
    if find('Preview the Sunday digest', timeout=2):
        break
    scroll(1100, 500)
tap('Preview the Sunday digest')
pause(1)
adb('shell', 'cmd', 'statusbar', 'expand-notifications')
pause(3)
shot('digest')
pause(2)
adb('shell', 'cmd', 'statusbar', 'collapse')
pause(1)
uiauto.SOFT = True
try:
    tap('^Add widget$', timeout=8)
    pause(2)
    tap('^Add( to home screen)?$', timeout=10)
    pause(1)
    adb('shell', 'input', 'keyevent', '3')
    pause(3)
    shot('widget')
    pause(4)
except SystemExit as e:
    print('widget skipped', e)
uiauto.SOFT = False
mark('end')
finish()
print('done')
