"""Gathers photos of real receipts from public GitHub repositories for the OCR corpus run.

The pictures are not copied into this repository: CI clones the sources, straightens and resizes
each photo, and pushes it to the emulator, where CorpusTest reads it with the app's own pipeline.
  python3 scripts/corpus.py <out_dir>
"""
import pathlib, subprocess, sys, tempfile
from PIL import Image, ImageOps

# repo -> files (photos of printed receipts from US stores; screenshots and non-receipts left out)
SOURCES = {
    "Esther556/receipt-digitization-data-entry": [f"{i}.jpg" for i in (0, 1, 2, 3, 4, 5, 7, 8, 9, 11, 12, 13, 14, 15, 16, 17, 18, 19)],
    "BasilBeirouti/OCR": ["FullSizeRender.jpg", "IMG_1259.JPG", "FullSizeRender2.jpg"],
    "Braunson/halfsies-receipt-splitter": [f"test/fixtures/{n}.jpg" for n in ("costco-us", "costco-ca", "sams-us", "walmart-us", "walmart-ca", "walmart-bc")],
}


def main(out: str):
    out_dir = pathlib.Path(out); out_dir.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as tmp:
        for repo, files in SOURCES.items():
            d = pathlib.Path(tmp) / repo.replace("/", "_")
            subprocess.run(["git", "clone", "-q", "--depth", "1", f"https://github.com/{repo}.git", str(d)], check=True)
            for f in files:
                p = d / f
                if not p.exists():
                    print("missing", repo, f); continue
                im = ImageOps.exif_transpose(Image.open(p)).convert("RGB")
                im.thumbnail((2400, 2400))
                name = f"{repo.split('/')[0].lower()}_{pathlib.Path(f).stem.lower()}.jpg"
                im.save(out_dir / name, quality=92)
    print(len(list(out_dir.glob("*.jpg"))), "pictures in", out_dir)


if __name__ == "__main__":
    main(sys.argv[1] if len(sys.argv) > 1 else "corpus")
