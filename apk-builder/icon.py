"""Generate the launcher icon PNG (scales of justice on the app's navy/gold)."""

import os

from PIL import Image, ImageDraw, ImageFont

GOLD = (232, 201, 110, 255)
GOLD_DARK = (201, 168, 76, 255)
NAVY = (10, 22, 40, 255)

EMOJI_FONT = "C:/Windows/Fonts/seguiemj.ttf"


def _rounded_plate(size):
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    r = int(size * 0.22)
    d.rounded_rectangle([0, 0, size - 1, size - 1], radius=r, fill=NAVY,
                        outline=GOLD_DARK, width=max(2, size // 48))
    return img, d


def _draw_glyph(img, d, size):
    """Try the font glyph first, fall back to a procedural balance scale."""
    try:
        font = ImageFont.truetype(EMOJI_FONT, int(size * 0.62))
        bbox = d.textbbox((0, 0), "\u2696", font=font)
        if bbox[2] - bbox[0] > 4:
            w = bbox[2] - bbox[0]
            h = bbox[3] - bbox[1]
            d.text(((size - w) / 2 - bbox[0], (size - h) / 2 - bbox[1]),
                   "\u2696", font=font, fill=GOLD)
            return img
    except OSError:
        pass
    return _procedural(d, size)


def _procedural(d, size):
    cx = size / 2
    top = size * 0.22
    bottom = size * 0.78
    arm = size * 0.28
    lw = max(3, size // 40)
    d.line([cx, top, cx, bottom], fill=GOLD, width=lw)
    d.line([cx - arm, top, cx + arm, top], fill=GOLD, width=lw)
    d.line([cx - size * 0.16, bottom, cx + size * 0.16, bottom], fill=GOLD, width=lw)
    for sx in (-1, 1):
        x = cx + sx * arm
        d.line([x, top, x, top + size * 0.16], fill=GOLD, width=lw)
        d.arc([x - size * 0.12, top + size * 0.13, x + size * 0.12,
               top + size * 0.28], 0, 180, fill=GOLD, width=lw)
    return d


def make_icon(path, size=192):
    img, d = _rounded_plate(size)
    _draw_glyph(img, d, size)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path, "PNG", optimize=True)
    with open(path, "rb") as fh:
        return fh.read()


if __name__ == "__main__":
    blob = make_icon("out/ic_launcher.png")
    print("wrote out/ic_launcher.png", len(blob), "bytes")
