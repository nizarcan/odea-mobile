# /// script
# requires-python = ">=3.11"
# dependencies = [
#     "pillow>=11",
#     "resvg-py>=0.6",
# ]
# ///
"""Export the icon studies to launcher resources.

Usage:
    uv run design/icon-study/export_launcher_icons.py
"""

from __future__ import annotations

import io
from pathlib import Path

import resvg_py
from PIL import Image, ImageDraw

STUDY_DIR = Path(__file__).resolve().parent
REPO_DIR = STUDY_DIR.parents[1]
ART_DIR = STUDY_DIR / "art"
RES_DIR = REPO_DIR / "app/src/main/res"

ICONS = [
    ("01", "knurl"),
    ("02", "hifi"),
    ("03", "ember"),
    ("04", "brass"),
    ("05", "cobalt"),
    ("06", "frost"),
    ("07", "neon"),
    ("08", "solar"),
    ("09", "gilt"),
    ("10", "papercut"),
    ("11", "stitch"),
    ("12", "walnut"),
    ("13", "fuzz"),
    ("14", "mylar"),
    ("15", "confetti"),
    ("16", "gummy"),
    ("17", "riso"),
    ("18", "arcade"),
    ("19", "pop"),
    ("20", "spectrum"),
    ("21", "prism"),
    ("22", "kintsugi"),
    ("23", "pearl"),
    ("24", "magma"),
    ("25", "waveform"),
    ("26", "vinyl"),
    ("27", "matrix"),
    ("28", "tuner"),
    ("29", "nightfall"),
    ("30", "bookmark"),
    ("31", "sunset"),
    ("32", "seigaiha"),
    ("33", "bauhaus"),
    ("34", "fold"),
    ("35", "coil"),
    ("36", "scanline"),
    ("37", "blueprint"),
]

ADAPTIVE_XML = """<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
\t<background android:drawable="@drawable/ic_launcher_{slug}_background" />
\t<foreground android:drawable="@android:color/transparent" />
\t<monochrome android:drawable="@drawable/ic_launcher_monochrome" />
</adaptive-icon>
"""

ADAPTIVE_SIZE = 432
ARTWORK_SIZE = 288
LEGACY_SIZE = 192
CORNER_RADIUS = 0.20
MASK_SCALE = 10
WEBP_QUALITY = 92
WEBP_METHOD = 6

RESAMPLING = Image.Resampling.LANCZOS


def load_art(number: str) -> Image.Image:
    webp = ART_DIR / f"{number}.webp"
    if webp.exists():
        return Image.open(webp).convert("RGB")
    png = resvg_py.svg_to_bytes(
        svg_path=str(ART_DIR / f"{number}.svg"),
        width=1024,
        height=1024,
    )
    return Image.open(io.BytesIO(png)).convert("RGB")


def make_background(art: Image.Image) -> Image.Image:
    center = art.resize((ARTWORK_SIZE, ARTWORK_SIZE), RESAMPLING)
    pad = (ADAPTIVE_SIZE - ARTWORK_SIZE) // 2
    edge = ARTWORK_SIZE - 1
    far = pad + ARTWORK_SIZE
    out = Image.new("RGB", (ADAPTIVE_SIZE, ADAPTIVE_SIZE))
    out.paste(center, (pad, pad))
    nearest = Image.Resampling.NEAREST
    strips = (
        ((0, 0, 1, ARTWORK_SIZE), (pad, ARTWORK_SIZE), (0, pad)),
        ((edge, 0, ARTWORK_SIZE, ARTWORK_SIZE), (pad, ARTWORK_SIZE), (far, pad)),
        ((0, 0, ARTWORK_SIZE, 1), (ARTWORK_SIZE, pad), (pad, 0)),
        ((0, edge, ARTWORK_SIZE, ARTWORK_SIZE), (ARTWORK_SIZE, pad), (pad, far)),
    )
    for box, size, position in strips:
        out.paste(center.crop(box).resize(size, nearest), position)
    corners = (
        ((0, 0), (0, 0)),
        ((edge, 0), (far, 0)),
        ((0, edge), (0, far)),
        ((edge, edge), (far, far)),
    )
    for pixel, position in corners:
        out.paste(Image.new("RGB", (pad, pad), center.getpixel(pixel)), position)
    return out


def make_legacy(art: Image.Image) -> Image.Image:
    out = art.resize((LEGACY_SIZE, LEGACY_SIZE), RESAMPLING).convert("RGBA")
    mask_size = LEGACY_SIZE * MASK_SCALE
    mask = Image.new("L", (mask_size, mask_size), 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        (0, 0, mask_size - 1, mask_size - 1),
        radius=round(CORNER_RADIUS * mask_size),
        fill=255,
    )
    out.putalpha(mask.resize((LEGACY_SIZE, LEGACY_SIZE), Image.Resampling.BOX))
    return out


def main() -> None:
    xml_dir = RES_DIR / "mipmap-anydpi-v26"
    background_dir = RES_DIR / "drawable-nodpi"
    legacy_dir = RES_DIR / "mipmap-xxxhdpi"
    for directory in (xml_dir, background_dir, legacy_dir):
        directory.mkdir(parents=True, exist_ok=True)

    totals = {"xml": 0, "background": 0, "legacy": 0}
    for number, slug in ICONS:
        art = load_art(number)

        xml_path = xml_dir / f"ic_launcher_{slug}.xml"
        xml_path.write_text(ADAPTIVE_XML.format(slug=slug), encoding="utf-8")

        background_path = background_dir / f"ic_launcher_{slug}_background.webp"
        make_background(art).save(
            background_path,
            "WEBP",
            quality=WEBP_QUALITY,
            method=WEBP_METHOD,
        )

        legacy_path = legacy_dir / f"ic_launcher_{slug}.webp"
        make_legacy(art).save(
            legacy_path,
            "WEBP",
            quality=WEBP_QUALITY,
            method=WEBP_METHOD,
            alpha_quality=100,
        )

        totals["xml"] += xml_path.stat().st_size
        totals["background"] += background_path.stat().st_size
        totals["legacy"] += legacy_path.stat().st_size

    print(f"{len(ICONS)} adaptive XML, {totals['xml'] / 1024:.1f} KiB")
    print(f"{len(ICONS)} background WebP, {totals['background'] / 1024:.1f} KiB")
    print(f"{len(ICONS)} legacy WebP, {totals['legacy'] / 1024:.1f} KiB")
    print(f"Total: {sum(totals.values()) / 1024:.1f} KiB")


if __name__ == "__main__":
    main()
