#!/usr/bin/env python3
"""Draws Gradey Android's Christmas launcher icons from the hand-drawn icon.

The source, scripts/christmas-icon-1024.png, is the paper in a Santa hat on a
snowy red gradient, the same drawing as the iOS app's Christmas icon
(Gradely `Scripts/make-app-icons.py`). It is split into the paper and hat with
their black outline and the snowy gradient behind them, which become the
adaptive icon's layers:

  mipmap-*/ic_launcher_christmas_foreground.png  paper and hat, 108 dp layer
  mipmap-*/ic_launcher_christmas_background.png  gradient and snow, 108 dp layer
  mipmap-*/ic_launcher_christmas_monochrome.png  themed-icon silhouette
  mipmap-*/ic_launcher_christmas(_round).png      48 dp legacy icons

The foreground fills its layer edge to edge; the adaptive icon XML insets it
by 20 % so the hat's pompom stays inside the 66 dp safe zone.

Needs Pillow and NumPy. Run from anywhere: python3 scripts/make-christmas-icon.py
"""

import random
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
SOURCE = ROOT / "scripts" / "christmas-icon-1024.png"
RES = ROOT / "app" / "src" / "main" / "res"
DENSITIES = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}

# An adaptive icon layer is 108 dp, of which a launcher shows the middle 72 dp.
LAYER_DP = 108
VISIBLE_DP = 72
LEGACY_DP = 48
MASTER = 1536

class Layers:
    """Splits the Christmas drawing into the paper and hat (with their black
    outline) and the snowy gradient behind them.

    Everything reachable from the corners without crossing a black line is
    background. The gradient is linear, so it is refitted to fill the space
    under the paper, and the soft outer edge of the outline is kept as black
    with partial alpha.
    """

    def __init__(self, art: Image.Image):
        pixels = np.asarray(art.convert("RGB")).astype(float)
        height, width, _ = pixels.shape
        luminance = pixels[..., 0] * 0.299 + pixels[..., 1] * 0.587 + pixels[..., 2] * 0.114
        walls = Image.fromarray(np.where(luminance > 70, 255, 0).astype(np.uint8)).copy()
        for corner in [(0, 0), (width - 1, 0), (0, height - 1), (width - 1, height - 1)]:
            if walls.getpixel(corner) == 255:
                ImageDraw.floodfill(walls, corner, 128)
        outside = np.array(walls) == 128

        ys, xs = np.mgrid[0:height, 0:width]
        plain = outside & (pixels[..., 1] < 140)
        basis = np.stack([np.ones(plain.sum()), xs[plain], ys[plain]], 1)
        gradient = np.stack(
            [self._plane(basis, pixels[..., k][plain], xs, ys) for k in range(3)], -1
        )

        drawing = Image.fromarray((~outside * 255).astype(np.uint8))
        ring = np.array(drawing.filter(ImageFilter.MaxFilter(7))) > 0
        edge = ring & outside
        coverage = np.clip(1 - (pixels / np.maximum(gradient, 1)).mean(-1), 0, 1)
        alpha = np.where(~outside, 1.0, np.where(edge, coverage, 0.0))
        colour = np.where(edge[..., None], 0.0, pixels)

        self.size = width
        self.gradient = gradient
        self.open_sky = outside & ~ring
        self.pixels = pixels
        self.foreground = Image.fromarray(
            np.dstack([colour, alpha * 255]).round().astype(np.uint8)
        )
        self.background = Image.fromarray(
            np.clip(np.where(ring[..., None], gradient, pixels), 0, 255).round().astype(np.uint8)
        )

    @staticmethod
    def _plane(basis, values, xs, ys):
        c = np.linalg.lstsq(basis, values, rcond=None)[0]
        return c[0] + c[1] * xs + c[2] * ys

    def snowflakes(self):
        """Cut-outs of the snowflakes in the open sky: (x, y, RGBA image)."""
        lift = (self.pixels - self.gradient).mean(-1) / np.maximum(255 - self.gradient, 1).mean(-1)
        whiteness = np.clip(lift, 0, 1)
        whiteness[~self.open_sky] = 0
        spots = Image.fromarray((whiteness > 0.25).astype(np.uint8) * 255)
        flakes, seen = [], np.zeros(whiteness.shape, bool)
        for y, x in zip(*np.nonzero(np.asarray(spots))):
            if seen[y, x]:
                continue
            probe = spots.copy()
            ImageDraw.floodfill(probe, (int(x), int(y)), 100)
            blob = np.asarray(probe) == 100
            seen |= blob
            by, bx = np.nonzero(blob)
            x0, y0, x1, y1 = bx.min() - 2, by.min() - 2, bx.max() + 3, by.max() + 3
            cut = np.dstack([np.full((y1 - y0, x1 - x0, 3), 255.0), whiteness[y0:y1, x0:x1] * 255])
            flakes.append(((x0 + x1) / 2, (y0 + y1) / 2, Image.fromarray(cut.round().astype(np.uint8))))
        return flakes

    def fitted_in_circle(self, fill: float) -> Image.Image:
        """The drawing shrunk so all of it shows inside a circular mask, with
        snow scattered over the sky the paper no longer covers."""
        size = self.size
        drawn = np.asarray(self.foreground.getchannel("A")) > 8
        (cx, cy), radius = enclosing_circle(drawn)
        scale = fill * size / 2 / radius
        small = self.foreground.resize((round(size * scale),) * 2, Image.LANCZOS)
        placed = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        placed.alpha_composite(small, (round(size / 2 - cx * scale), round(size / 2 - cy * scale)))

        def grown(mask, by):
            return np.array(Image.fromarray(mask.astype(np.uint8) * 255).filter(ImageFilter.MaxFilter(by))) > 0

        covered = grown(np.asarray(placed.getchannel("A")) > 0, 31)
        ys, xs = np.mgrid[0:size, 0:size]
        uncovered = grown(drawn, 9) & ((xs - size / 2) ** 2 + (ys - size / 2) ** 2 < (0.92 * size / 2) ** 2)
        canvas = self.background.convert("RGBA")
        scatter_snow(canvas, self.snowflakes(), covered, uncovered)
        canvas.alpha_composite(placed)
        return canvas.convert("RGB")


def scatter_snow(canvas, flakes, covered, region, gap=52, seed=7):
    rng = random.Random(seed)
    taken = [(x, y) for x, y, _ in flakes]
    height, width = region.shape
    for _ in range(4000):
        x, y = rng.uniform(0, width), rng.uniform(0, height)
        if not region[int(y), int(x)] or covered[int(y), int(x)]:
            continue
        if any((x - tx) ** 2 + (y - ty) ** 2 < gap ** 2 for tx, ty in taken):
            continue
        _, _, flake = rng.choice(flakes)
        fw, fh = flake.size
        if covered[max(0, int(y) - fh): int(y) + fh, max(0, int(x) - fw): int(x) + fw].any():
            continue
        canvas.alpha_composite(flake, (int(x - fw / 2), int(y - fh / 2)))
        taken.append((x, y))


def enclosing_circle(mask):
    """The smallest circle around the true pixels of `mask` (Welzl)."""
    ys, xs = np.nonzero(mask)
    points = set()
    for y in np.unique(ys):
        row = xs[ys == y]
        for px in (row.min(), row.max() + 1):
            points.update({(int(px), int(y)), (int(px), int(y) + 1)})
    hull = convex_hull(sorted(points))
    random.Random(1).shuffle(hull)
    centre, radius = hull[0], 0.0
    for i, p in enumerate(hull):
        if distance(p, centre) <= radius + 1e-7:
            continue
        centre, radius = p, 0.0
        for j, q in enumerate(hull[:i]):
            if distance(q, centre) <= radius + 1e-7:
                continue
            centre = ((p[0] + q[0]) / 2, (p[1] + q[1]) / 2)
            radius = distance(p, centre)
            for k in hull[:j]:
                if distance(k, centre) > radius + 1e-7:
                    centre = circumcentre(p, q, k)
                    radius = distance(p, centre)
    return centre, radius


def distance(p, q):
    return ((p[0] - q[0]) ** 2 + (p[1] - q[1]) ** 2) ** 0.5


def circumcentre(a, b, c):
    d = 2 * (a[0] * (b[1] - c[1]) + b[0] * (c[1] - a[1]) + c[0] * (a[1] - b[1]))
    sa, sb, sc = a[0] ** 2 + a[1] ** 2, b[0] ** 2 + b[1] ** 2, c[0] ** 2 + c[1] ** 2
    return (
        (sa * (b[1] - c[1]) + sb * (c[1] - a[1]) + sc * (a[1] - b[1])) / d,
        (sa * (c[0] - b[0]) + sb * (a[0] - c[0]) + sc * (b[0] - a[0])) / d,
    )


def convex_hull(points):
    def cross(o, a, b):
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])

    lower, upper = [], []
    for p in points:
        while len(lower) >= 2 and cross(lower[-2], lower[-1], p) <= 0:
            lower.pop()
        lower.append(p)
    for p in reversed(points):
        while len(upper) >= 2 and cross(upper[-2], upper[-1], p) <= 0:
            upper.pop()
        upper.append(p)
    return lower[:-1] + upper[:-1]


def scatter_snow(canvas, flakes, covered, region, gap=52, seed=7):
    rng = random.Random(seed)
    taken = [(x, y) for x, y, _ in flakes]
    height, width = region.shape
    for _ in range(4000):
        x, y = rng.uniform(0, width), rng.uniform(0, height)
        if not region[int(y), int(x)] or covered[int(y), int(x)]:
            continue
        if any((x - tx) ** 2 + (y - ty) ** 2 < gap ** 2 for tx, ty in taken):
            continue
        _, _, flake = rng.choice(flakes)
        fw, fh = flake.size
        if covered[max(0, int(y) - fh): int(y) + fh, max(0, int(x) - fw): int(x) + fw].any():
            continue
        canvas.alpha_composite(flake, (int(x - fw / 2), int(y - fh / 2)))
        taken.append((x, y))


def enclosing_circle(mask):
    """The smallest circle around the true pixels of `mask` (Welzl)."""
    ys, xs = np.nonzero(mask)
    points = set()
    for y in np.unique(ys):
        row = xs[ys == y]
        for px in (row.min(), row.max() + 1):
            points.update({(int(px), int(y)), (int(px), int(y) + 1)})
    hull = convex_hull(sorted(points))
    random.Random(1).shuffle(hull)
    centre, radius = hull[0], 0.0
    for i, p in enumerate(hull):
        if distance(p, centre) <= radius + 1e-7:
            continue
        centre, radius = p, 0.0
        for j, q in enumerate(hull[:i]):
            if distance(q, centre) <= radius + 1e-7:
                continue
            centre = ((p[0] + q[0]) / 2, (p[1] + q[1]) / 2)
            radius = distance(p, centre)
            for k in hull[:j]:
                if distance(k, centre) > radius + 1e-7:
                    centre = circumcentre(p, q, k)
                    radius = distance(p, centre)
    return centre, radius


def distance(p, q):
    return ((p[0] - q[0]) ** 2 + (p[1] - q[1]) ** 2) ** 0.5


def circumcentre(a, b, c):
    d = 2 * (a[0] * (b[1] - c[1]) + b[0] * (c[1] - a[1]) + c[0] * (a[1] - b[1]))
    sa, sb, sc = a[0] ** 2 + a[1] ** 2, b[0] ** 2 + b[1] ** 2, c[0] ** 2 + c[1] ** 2
    return (
        (sa * (b[1] - c[1]) + sb * (c[1] - a[1]) + sc * (a[1] - b[1])) / d,
        (sa * (c[0] - b[0]) + sb * (a[0] - c[0]) + sc * (b[0] - a[0])) / d,
    )


def convex_hull(points):
    def cross(o, a, b):
        return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0])

    lower, upper = [], []
    for p in points:
        while len(lower) >= 2 and cross(lower[-2], lower[-1], p) <= 0:
            lower.pop()
        lower.append(p)
    for p in reversed(points):
        while len(upper) >= 2 and cross(upper[-2], upper[-1], p) <= 0:
            upper.pop()
        upper.append(p)
    return lower[:-1] + upper[:-1]


def layer_transform(layers: Layers):
    """Scale and offset that fit the paper and hat edge to edge in a MASTER-px layer."""
    drawn = np.asarray(layers.foreground.getchannel("A")) > 8
    (cx, cy), radius = enclosing_circle(drawn)
    scale = MASTER / 2 / radius
    return scale, (round(MASTER / 2 - cx * scale), round(MASTER / 2 - cy * scale))


def placed(image: Image.Image, scale, offset) -> Image.Image:
    layer = Image.new("RGBA", (MASTER, MASTER), (0, 0, 0, 0))
    layer.alpha_composite(image.resize((round(image.size[0] * scale),) * 2, Image.LANCZOS), offset)
    return layer


def background_layer(layers: Layers) -> Image.Image:
    """The snowy gradient, stretched so the visible 72 dp match the drawing."""
    size = layers.size
    margin = (MASTER - size) // 2
    ys, xs = np.mgrid[0:MASTER, 0:MASTER] - margin
    corner = layers.gradient
    gx = (corner[0, -1] - corner[0, 0]) / (size - 1)
    gy = (corner[-1, 0] - corner[0, 0]) / (size - 1)
    plane = corner[0, 0] + xs[..., None] * gx + ys[..., None] * gy
    canvas = Image.fromarray(np.clip(plane, 0, 255).round().astype(np.uint8)).convert("RGBA")
    canvas.paste(layers.background, (margin, margin))

    drawn = np.asarray(layers.foreground.getchannel("A")) > 8
    bare = np.ones((MASTER, MASTER), bool)
    bare[margin:margin + size, margin:margin + size] = np.array(
        Image.fromarray(drawn.astype(np.uint8) * 255).filter(ImageFilter.MaxFilter(9))
    ) > 0
    flakes = [(x + margin, y + margin, flake) for x, y, flake in layers.snowflakes()]
    scatter_snow(canvas, flakes, np.zeros((MASTER, MASTER), bool), bare, gap=60)
    return canvas.convert("RGB")


def monochrome(layers: Layers) -> Image.Image:
    """White silhouette with the inner lines and the A+ cut out, like ic_launcher_monochrome."""
    pixels = layers.pixels
    alpha = np.asarray(layers.foreground.getchannel("A")).astype(float) / 255
    luminance = pixels[..., 0] * 0.299 + pixels[..., 1] * 0.587 + pixels[..., 2] * 0.114
    ink = np.clip((85 - luminance) / 60, 0, 1)

    red = (pixels[..., 0] > 150) & (pixels[..., 1] < 110) & (alpha > 0.99)
    marks = Image.fromarray(red.astype(np.uint8) * 255)
    hat = np.zeros(red.shape, bool)
    for y, x in zip(*np.nonzero(red)):
        if hat[y, x] or marks.getpixel((int(x), int(y))) != 255:
            continue
        probe = marks.copy()
        ImageDraw.floodfill(probe, (int(x), int(y)), 100)
        blob = np.asarray(probe) == 100
        if blob.sum() > 20000:
            hat |= blob
        marks = Image.fromarray(np.where(blob, 0, np.asarray(marks)).astype(np.uint8))
    a_plus = red & ~hat
    ink = np.maximum(ink, np.array(Image.fromarray(a_plus.astype(np.uint8) * 255).filter(ImageFilter.MaxFilter(3))) / 255)

    silhouette = Image.fromarray((alpha > 0.5).astype(np.uint8) * 255)
    inner = np.array(silhouette.filter(ImageFilter.MinFilter(25))) > 0
    holes = np.where(inner, ink, 0)
    mono = np.clip(alpha * (1 - holes), 0, 1)
    white = np.full(alpha.shape + (3,), 255.0)
    return Image.fromarray(np.dstack([white, mono * 255]).round().astype(np.uint8))


def write(image: Image.Image, dp: int, name: str) -> None:
    for density, factor in DENSITIES.items():
        px = round(dp * factor)
        image.resize((px, px), Image.LANCZOS).save(RES / f"mipmap-{density}" / name, optimize=True)


def main() -> None:
    art = Image.open(SOURCE).convert("RGB")
    layers = Layers(art)
    scale, offset = layer_transform(layers)

    write(placed(layers.foreground, scale, offset), LAYER_DP, "ic_launcher_christmas_foreground.png")
    write(placed(monochrome(layers), scale, offset), LAYER_DP, "ic_launcher_christmas_monochrome.png")
    write(background_layer(layers), LAYER_DP, "ic_launcher_christmas_background.png")

    write(art, LEGACY_DP, "ic_launcher_christmas.png")
    circle = Image.new("L", (art.size[0] * 4,) * 2, 0)
    ImageDraw.Draw(circle).ellipse((0, 0, circle.size[0] - 1, circle.size[1] - 1), fill=255)
    round_icon = layers.fitted_in_circle(0.86).convert("RGBA")
    round_icon.putalpha(circle.resize(art.size, Image.LANCZOS))
    write(round_icon, LEGACY_DP, "ic_launcher_christmas_round.png")
    print("Wrote the Christmas launcher icon layers and legacy icons for", ", ".join(DENSITIES))


if __name__ == "__main__":
    main()
