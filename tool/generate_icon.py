#!/usr/bin/env python3
"""Generate FetchDeck's logo and Android adaptive/legacy launcher icons.

Mark concept: stacked horizontal "deck" lanes receiving a crisp downward
download arrow — representing both parallel multi-segment fetching and a
structured download queue.

Outputs:
  - android/app/src/main/res/mipmap-<dpi>/ic_launcher.png            (legacy, rounded)
  - android/app/src/main/res/mipmap-<dpi>/ic_launcher_foreground.png (adaptive foreground)
  - android/app/src/main/res/mipmap-<dpi>/ic_launcher_background.png (adaptive background)
  - android/app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml       (adaptive + monochrome)
  - assets/icon/fetchdeck_mark.png                                   (512px in-app mark)
  - assets/icon/fetchdeck_icon_preview.png                           (512px rounded preview)

Run: python3 tool/generate_icon.py
"""
import os
from PIL import Image, ImageDraw

# Deep slate-indigo -> vibrant electric blue/cyan (harmonizes with #3B82F6 default seed).
BG_TOP = (15, 23, 42)      # #0F172A
BG_MID = (30, 58, 138)     # #1E3A8A
BG_BOT = (14, 165, 233)    # #0EA5E9
WHITE = (255, 255, 255, 255)
CYAN_SOFT = (186, 230, 253, 255)  # #BAE6FD subtle accent for side split lanes

ROOT = os.path.join(os.path.dirname(__file__), "..")
RES = os.path.join(ROOT, "android", "app", "src", "main", "res")
ASSETS_ICON = os.path.join(ROOT, "assets", "icon")

DPI = {
    "mdpi": 1.0,
    "hdpi": 1.5,
    "xhdpi": 2.0,
    "xxhdpi": 3.0,
    "xxxhdpi": 4.0,
}

SS = 4  # supersampling for razor-sharp edges


def lerp(a, b, t):
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def gradient(size):
    n = 256
    base = Image.new("RGB", (n, n))
    px = base.load()
    for y in range(n):
        for x in range(n):
            t = (0.35 * x + 0.65 * y) / (n - 1)
            if t < 0.55:
                c = lerp(BG_TOP, BG_MID, t / 0.55)
            else:
                c = lerp(BG_MID, BG_BOT, (t - 0.55) / 0.45)
            px[x, y] = c
    return base.resize((size, size), Image.LANCZOS)


def draw_mark(draw: ImageDraw.ImageDraw, cx: float, cy: float, scale: float, monochrome: bool = False):
    """Draw the FetchDeck glyph centered at (cx, cy) with bounding width/height ~ scale."""
    accent = WHITE if monochrome else CYAN_SOFT
    bar_h = scale * 0.135
    r = bar_h * 0.48

    # 1. Crisp downward arrow above the deck (clean rounded-corner polygon via vector offsets).
    stem_w = scale * 0.16
    stem_top = cy - scale * 0.46
    stem_bot = cy - scale * 0.08
    draw.rounded_rectangle(
        [cx - stem_w / 2, stem_top, cx + stem_w / 2, stem_bot],
        radius=stem_w * 0.30,
        fill=WHITE,
    )

    head_w = scale * 0.54
    head_top = cy - scale * 0.13
    head_tip = cy + scale * 0.115
    # Thick rounded-join chevron/arrow head drawn cleanly with zero knob protrusion.
    draw.polygon(
        [
            (cx - head_w / 2, head_top),
            (cx + head_w / 2, head_top),
            (cx, head_tip),
        ],
        fill=WHITE,
    )

    # 2. Split upper deck bar (3 segments hinting at parallel multi-segment downloads).
    top_y = cy + scale * 0.21
    bar_h = scale * 0.105
    r = bar_h * 0.48
    deck_w = scale * 0.84
    left = cx - deck_w / 2
    right = cx + deck_w / 2
    gap = scale * 0.06
    seg_outer = deck_w * 0.22
    seg_mid_l = left + seg_outer + gap
    seg_mid_r = right - seg_outer - gap

    draw.rounded_rectangle([left, top_y, left + seg_outer, top_y + bar_h], radius=r, fill=accent)
    draw.rounded_rectangle([seg_mid_l, top_y, seg_mid_r, top_y + bar_h], radius=r, fill=WHITE)
    draw.rounded_rectangle([right - seg_outer, top_y, right, top_y + bar_h], radius=r, fill=accent)

    # 3. Solid bottom deck bar (anchored base tray / completed deck).
    bot_y = cy + scale * 0.375
    bot_w = scale * 0.58
    bot_h = bar_h * 0.86
    draw.rounded_rectangle(
        [cx - bot_w / 2, bot_y, cx + bot_w / 2, bot_y + bot_h],
        radius=bot_h * 0.48,
        fill=WHITE,
    )


def render_legacy(size: int) -> Image.Image:
    big = size * SS
    icon = gradient(big).convert("RGBA")
    mask = Image.new("L", (big, big), 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        [0, 0, big - 1, big - 1], radius=int(big * 0.22), fill=255
    )
    icon.putalpha(mask)
    d = ImageDraw.Draw(icon)
    draw_mark(d, big / 2, big / 2, big * 0.62, monochrome=False)
    return icon.resize((size, size), Image.LANCZOS)


def render_foreground(size: int) -> Image.Image:
    big = size * SS
    fg = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    d = ImageDraw.Draw(fg)
    # Fits strictly within Android adaptive icon 66% inner safe zone.
    draw_mark(d, big / 2, big / 2, big * 0.46, monochrome=False)
    return fg.resize((size, size), Image.LANCZOS)


def render_mark_png(size: int) -> Image.Image:
    big = size * SS
    img = Image.new("RGBA", (big, big), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    draw_mark(d, big / 2, big / 2, big * 0.84, monochrome=True)
    return img.resize((size, size), Image.LANCZOS)


def main():
    os.makedirs(ASSETS_ICON, exist_ok=True)

    for bucket, scale in DPI.items():
        out_dir = os.path.join(RES, f"mipmap-{bucket}")
        os.makedirs(out_dir, exist_ok=True)

        legacy = int(48 * scale)
        render_legacy(legacy).save(os.path.join(out_dir, "ic_launcher.png"))

        layer = int(108 * scale)
        render_foreground(layer).save(os.path.join(out_dir, "ic_launcher_foreground.png"))
        gradient(layer).convert("RGBA").save(os.path.join(out_dir, "ic_launcher_background.png"))
        print(f"wrote mipmap-{bucket} (legacy {legacy}px, layers {layer}px)")

    anydpi = os.path.join(RES, "mipmap-anydpi-v26")
    os.makedirs(anydpi, exist_ok=True)
    with open(os.path.join(anydpi, "ic_launcher.xml"), "w") as f:
        f.write(
            '<?xml version="1.0" encoding="utf-8"?>\n'
            '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
            '    <background android:drawable="@mipmap/ic_launcher_background" />\n'
            '    <foreground android:drawable="@mipmap/ic_launcher_foreground" />\n'
            '    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n'
            '</adaptive-icon>\n'
        )
    print("wrote mipmap-anydpi-v26/ic_launcher.xml")

    render_mark_png(512).save(os.path.join(ASSETS_ICON, "fetchdeck_mark.png"))
    render_legacy(512).save(os.path.join(ASSETS_ICON, "fetchdeck_icon_preview.png"))
    print("wrote assets/icon/fetchdeck_mark.png and fetchdeck_icon_preview.png")


if __name__ == "__main__":
    main()
