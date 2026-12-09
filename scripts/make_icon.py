"""Draws the Spotted mark: a lowercase "s" under a highlighter swipe.

Writes the adaptive launcher icon (vector drawables), the notification icon and the PNG icons
for the web page and the dApp Store from one geometry, so they always match.
  python3 scripts/make_icon.py
"""
import math, pathlib, subprocess
from fontTools.ttLib import TTFont
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.boundsPen import BoundsPen

ROOT = pathlib.Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"
FONT = RES / "font/schibsted_800.ttf"
INK, MARKER, PAPER = "#16181D", "#FFE45C", "#F2F3EE"

# Geometry in the 108-unit adaptive-icon canvas. Everything sits inside the 66-unit safe circle.
BAND_W, BAND_H, BAND_CX, BAND_CY, BAND_TILT = 55.0, 30.0, 54.0, 58.5, -3.0  # degrees, right end up
GLYPH_H, GLYPH_CX, GLYPH_CY = 35.0, 54.0, 53.5


def glyph_path(scale_to: float, cx: float, cy: float) -> str:
    font = TTFont(FONT)
    gs = font.getGlyphSet()
    name = font.getBestCmap()[ord("s")]
    bp = BoundsPen(gs); gs[name].draw(bp)
    x0, y0, x1, y1 = bp.bounds
    k = scale_to / (y1 - y0)
    # font units are y-up; flip and centre on (cx, cy)
    t = (k, 0, 0, -k, cx - (x0 + x1) / 2 * k, cy + (y0 + y1) / 2 * k)
    sp = SVGPathPen(gs, ntos=lambda v: f"{v:.2f}".rstrip("0").rstrip("."))
    gs[name].draw(TransformPen(sp, t))
    return sp.getCommands()


def band_path(r: float = 2.2) -> str:
    """Rounded rectangle, rotated, as absolute path commands."""
    a = math.radians(BAND_TILT)
    ca, sa = math.cos(a), math.sin(a)
    def p(x, y):
        return (BAND_CX + x * ca - y * sa, BAND_CY + x * sa + y * ca)
    w, h = BAND_W / 2, BAND_H / 2
    pts = []
    corners = [(w, -h, -90), (w, h, 0), (-w, h, 90), (-w, -h, 180)]
    for (x, y, start) in corners:
        ox = x - r if x > 0 else x + r
        oy = y - r if y > 0 else y + r
        for i in range(7):
            t = math.radians(start + i * 15)
            pts.append(p(ox + r * math.cos(t), oy + r * math.sin(t)))
    return "M" + " L".join(f"{x:.2f},{y:.2f}" for x, y in pts) + " Z"


def vector(paths, size=108, dp=108):
    body = "\n".join(f'    <path android:fillColor="{c}"{" android:fillType=\"evenOdd\"" if eo else ""} android:pathData="{d}" />' for c, d, eo in paths)
    return (f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="{dp}dp" android:height="{dp}dp" '
            f'android:viewportWidth="{size}" android:viewportHeight="{size}">\n{body}\n</vector>\n')


def main():
    s = glyph_path(GLYPH_H, GLYPH_CX, GLYPH_CY)
    band = band_path()
    (RES / "drawable/ic_launcher_background.xml").write_text(vector([(PAPER, "M0,0h108v108h-108z", False)]))
    (RES / "drawable/ic_launcher_foreground.xml").write_text(vector([(MARKER, band, False), (INK, s, False)]))
    # Themed (monochrome) icon: the swipe with the letter cut out of it, plus the letter's top above it.
    (RES / "drawable/ic_launcher_monochrome.xml").write_text(vector([("#FFFFFF", band + " " + s, True)]))
    # Status-bar icon: same idea on a 24-unit canvas.
    k = 24 / 66
    def scaled(d):  # reuse geometry: map the 66-unit safe area onto 24 units
        import re
        nums = iter(re.findall(r"-?\d+\.?\d*", d))
        out, toks = [], re.findall(r"[A-Za-z]|-?\d+\.?\d*", d)
        xy = 0
        for tkn in toks:
            if tkn.isalpha():
                out.append(tkn); xy = 0
            else:
                v = float(tkn) - 21
                out.append(f"{v * k:.2f}"); xy ^= 1
        return " ".join(out)
    (RES / "drawable/ic_stat_spotted.xml").write_text(vector([("#FFFFFF", scaled(band) + " " + scaled(s), True)], size=24, dp=24))

    # PNGs for the web page and the store, from an SVG of the same paths.
    svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 108 108">'
           f'<rect width="108" height="108" fill="{PAPER}"/>'
           f'<g transform="translate(54 54) scale(1.32) translate(-54 -55)"><path d="{band}" fill="{MARKER}"/><path d="{s}" fill="{INK}"/></g></svg>')
    out = ROOT / "build-icon"; out.mkdir(exist_ok=True)
    (out / "icon.svg").write_text(svg)
    for target, px in [(ROOT / "docs/icon.png", 512), (ROOT / "docs/apple-touch-icon.png", 180), (ROOT / "dapp-store/icon-512.png", 512)]:
        subprocess.run(["rsvg-convert", "-w", str(px), "-h", str(px), "-o", str(target), str(out / "icon.svg")], check=True)
    print("icons written")


if __name__ == "__main__":
    main()
