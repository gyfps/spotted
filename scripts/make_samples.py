"""Renders the sample receipts bundled in the app (assets/samples), so anyone can try Spotted without a receipt.
They go through the same on-device OCR and parser as a photo would."""
import sys
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import random, os

FONT = sys.argv[1] if len(sys.argv) > 1 else 'app/src/main/res/font/martian_400.ttf'
BOLD = FONT.replace('400', '600')
OUT = 'app/src/main/assets/samples'
os.makedirs(OUT, exist_ok=True)
W, SIZE, PAD, LH = 820, 26, 46, 40

def receipt(name, header, items, footer, seed):
    random.seed(seed)
    f = ImageFont.truetype(FONT, SIZE); fb = ImageFont.truetype(BOLD, SIZE + 6)
    lines = []
    for h in header: lines.append(('c', h, fb if h == header[0] else f))
    lines.append(('gap', '', f))
    for label, amt in items: lines.append(('lr', (label, amt), f))
    for label, amt in footer: lines.append(('lr', (label, amt), fb if label.startswith(('TOTAL', 'TOTAL ')) else f) if amt is not None else ('c', label, f))
    H = PAD * 2 + LH * len(lines) + 20
    img = Image.new('RGB', (W, H), (252, 252, 249))
    d = ImageDraw.Draw(img)
    y = PAD
    for kind, val, font in lines:
        if kind == 'c':
            w = d.textlength(val, font=font); d.text(((W - w) / 2, y), val, fill=(28, 28, 32), font=font)
        elif kind == 'lr':
            label, amt = val
            d.text((PAD, y), label, fill=(28, 28, 32), font=font)
            w = d.textlength(amt, font=font); d.text((W - PAD - w, y), amt, fill=(28, 28, 32), font=font)
        y += LH
    # a little thermal-print softness
    img = img.filter(ImageFilter.GaussianBlur(0.4))
    img.save(f'{OUT}/{name}', optimize=True)
    print(name, img.size)

receipt('walmart.png',
    ['WALMART', 'SUPERCENTER #2481', '1200 RANCH RD, AUSTIN TX', '08/14/2026  18:42'],
    [('COKE ZERO 12PK', '7.98'), ('DORITOS NACHO CHS', '4.28'), ('TIDE PODS 42CT', '13.97'),
     ('GV WHOLE MILK GAL', '3.42'), ('BANANAS 2.1 LB', '1.14'), ('GATORADE COOL BLUE', '1.48'),
     ('CHARMIN ULTRA 12', '12.97'), ('GREAT VALUE EGGS', '2.86')],
    [('SUBTOTAL', '48.10'), ('TAX', '3.97'), ('TOTAL', '52.07'), ('VISA TEND', '52.07'),
     ('THANK YOU FOR SHOPPING', None)], 1)

receipt('mcdonalds.png',
    ["McDonald's", 'Restaurant #11730', 'Order 87   Drive-thru', '10/03/2026 12:14'],
    [('1 Big Mac Meal', '10.89'), ('1 McFlurry Oreo', '4.79'), ('1 Coca-Cola Med', '2.39'),
     ('1 6pc McNuggets', '5.49')],
    [('Subtotal', '23.56'), ('Tax', '1.94'), ('Total', '25.50'), ('MASTERCARD', '25.50'), ("I'm lovin' it", None)], 2)

receipt('pharmacy.png',
    ['NEIGHBORHOOD PHARMACY', '88 MAIN ST, PORTLAND OR', '11/09/2026 09:03'],
    [('ENSURE PLUS 6PK', '11.99'), ('CREST 3D WHITE', '5.49'), ('NYQUIL LIQUICAPS', '9.99'),
     ('ORAL-B FLOSS', '3.29'), ('OZEMPIC COPAY', '25.00'), ('HAND SOAP STORE BRAND', '2.19')],
    [('SUBTOTAL', '57.95'), ('TAX', '2.10'), ('TOTAL', '60.05'), ('VISA DEBIT', '60.05')], 3)

receipt('homedepot.png',
    ['THE HOME DEPOT', 'STORE 0627  SEATTLE WA', '07/19/2026 15:27'],
    [('HUSKY 25FT TAPE MEASURE', '12.97'), ('EVERBILT WOOD SCREWS', '8.48'), ('DURACELL AA 20PK', '17.98'),
     ('2X4X8 STUD', '4.12'), ('HAMPTON BAY LED BULB', '9.97')],
    [('SUBTOTAL', '53.52'), ('SALES TAX', '5.46'), ('TOTAL', '58.98'), ('MASTERCARD', '58.98')], 4)

receipt('costco.png',
    ['COSTCO', 'WHOLESALE', 'BURBANK #479', '11/22/2026 11:08'],
    [('E 1534 KIRKLAND PAPER TOWEL', '22.99'), ('E 9481 TIDE PODS 104CT', '27.99'), ('E 3311 COKE 35PK', '15.99'),
     ('E 7702 DORITOS VARIETY 30', '17.49'), ('E 1129 KIRKLAND ORGANIC EGGS', '7.79'), ('E 4418 DURACELL AA 40CT', '19.99'),
     ('E 2290 ROTISSERIE CHICKEN', '4.99')],
    [('SUBTOTAL', '117.23'), ('TAX', '6.74'), ('TOTAL', '123.97'), ('VISA', '123.97'), ('MEMBER 111 868 5520', None)], 5)
