#!/usr/bin/env python3
"""Paints Gradey Android's legacy Christmas launcher icons from the regular mipmaps.

Adaptive icons share a transparent foreground and define their own backgrounds.

Matches iOS `Scripts/make-christmas-icon.py`: every green background pixel is
repainted on a light-to-deep red gradient using its saturation, while keeping
the pixel's brightness so anti-aliased edges stay clean. The paper, the black
lines and the red A+ are left alone.

Needs Pillow. Run from anywhere: python3 scripts/make-christmas-icon.py
"""

import colorsys
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app" / "src" / "main" / "res"
DENSITIES = ("mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi")
VARIANTS = (
    ("ic_launcher.png", "ic_launcher_christmas.png"),
    ("ic_launcher_round.png", "ic_launcher_christmas_round.png"),
)

LIGHT_RED = (0xFF, 0x5A, 0x6A)
DEEP_RED = (0xD0, 0x10, 0x2C)


def repaint(image: Image.Image) -> Image.Image:
    has_alpha = image.mode == "RGBA"
    work = image.convert("RGBA" if has_alpha else "RGB")
    pixels = work.load()
    width, height = work.size
    for y in range(height):
        for x in range(width):
            if has_alpha:
                r, g, b, a = pixels[x, y]
                if a == 0:
                    continue
            else:
                r, g, b = pixels[x, y]
                a = 255
            hue, saturation, value = colorsys.rgb_to_hsv(r / 255, g / 255, b / 255)
            if saturation < 0.12 or not 100 / 360 <= hue <= 190 / 360:
                continue
            t = min(max((saturation - 0.48) / 0.52, 0), 1)
            nr, ng, nb = (
                round((light + (deep - light) * t) * value)
                for light, deep in zip(LIGHT_RED, DEEP_RED)
            )
            pixels[x, y] = (nr, ng, nb, a) if has_alpha else (nr, ng, nb)
    return work


def main() -> None:
    written = 0
    for density in DENSITIES:
        folder = RES / f"mipmap-{density}"
        for src_name, dst_name in VARIANTS:
            src = folder / src_name
            dst = folder / dst_name
            repaint(Image.open(src)).save(dst, optimize=True)
            written += 1
    print(f"Wrote {written} Christmas launcher icon assets.")


if __name__ == "__main__":
    main()
