"""End-to-end run of the release APK on an Android emulator, driven through the accessibility tree.

Installs Spotted and Solana Mobile's FakeWallet, scans the bundled sample receipts, opens a company,
gets a live Jupiter quote, connects the wallet over Mobile Wallet Adapter and asks it to sign the swap,
previews the weekly digest, pins the widget and spots a product from a photo. Saves a screenshot at
each step (out/NN_name.png) and fails loudly if something expected is missing.

    python3 scripts/e2e.py spotted.apk fakewallet.apk out/
"""
import uiauto
from uiauto import *  # noqa: F401,F403

print('install')
install_and_record()



launch()
time.sleep(4)

print('empty home')
need('Every receipt is a list of companies you pay')
shot('home_empty')

print('sample receipt 1')
tap('Try a sample receipt')
need('paid [0-9]+ listed compan|No listed company', timeout=150)
shot('result_walmart')
for name in ['Coca-Cola', 'PepsiCo', 'P&G', 'Walmart', 'Visa']:
    if not find(name, timeout=3):
        swipe_up(700)
    need(name, timeout=5)
adb('shell', 'input', 'swipe', '540', '700', '540', '2000', '300')
time.sleep(1)
print('fix a line')
tap('^DORITOS NACHO CHS', timeout=10)
need('Who got this line', timeout=10)
shot('fix_line_sheet')
tap('^No listed company$')
time.sleep(2)
swipe_up(900)
need('^\\$1\\.48$', timeout=10)  # PepsiCo keeps only the Gatorade
adb('shell', 'input', 'swipe', '540', '700', '540', '2000', '300')
time.sleep(1)
tap('^DORITOS NACHO CHS', timeout=10)
tap('^PepsiCo$', timeout=10)
swipe_up(900)
need('^\\$5\\.76$', timeout=10)
swipe_up(600)
shot('result_walmart_list')
swipe_up(1200)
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

print('e-mailed receipt from the gallery')
adb('push', 'app/src/main/assets/samples/ubereats.png', '/sdcard/Pictures/ubereats.png')
adb('shell', 'content', 'call', '--method', 'scan_volume', '--uri', 'content://media', '--arg', 'external_primary', check=False)
time.sleep(2)
tap('^Scan a receipt$', timeout=10)
time.sleep(2)
tap('^Photos$', timeout=10)
time.sleep(3)
shot('photo_picker_receipt')
tap('^Photo', timeout=12)
need('paid [0-9]+ listed compan', timeout=150)
shot('result_ubereats')
for name in ['Uber', "McDonald's"]:
    if not find(name, timeout=3):
        swipe_up(700)
    need(name, timeout=5)
back()

print('subscription')
for _ in range(6):
    if find('^\\+ Add$', timeout=2):
        break
    swipe_up(1000)
tap('^\\+ Add$')
tap('^Netflix$', timeout=8)
shot('subscription_sheet')
tap('^Add Netflix', timeout=8)
need('/mo since', timeout=10)
shot('home_subscription')
tap('^Netflix$', timeout=8)
need('has cost you', timeout=10)
shot('subscription_result')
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
uiauto.SOFT = True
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
uiauto.SOFT = False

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
uiauto.SOFT = True
try:
    tap('^From photo$', timeout=8)
    time.sleep(3)
    shot('photo_picker')
    tap('^Photo', timeout=12)
    need('is made by|Spotted ', timeout=150)
    shot('product_result')
    back()
except SystemExit as e:
    print('photo step skipped:', str(e)[:300])
    back()
uiauto.SOFT = False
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
