"""Make the wrapped page render Cairo offline without downloading anything.

The subsets come from the Cairo TTFs already installed under C:/Windows/Fonts,
trimmed with fontTools down to the glyphs index.html actually uses (plus the
Arabic/ASCII ranges, so future rows still render). Each subset is inlined as a
data: URI, so the WebView never touches the network for text.
"""

import base64
import os
import re
from fontTools import subset

FAMILY = "Cairo"
WEIGHTS = {
    300: "Cairo-Light",
    400: "Cairo-Regular",
    600: "Cairo-SemiBold",
    700: "Cairo-Bold",
    900: "Cairo-Black",
}
SAFETY_RANGES = (
    (0x20, 0x7F),      # printable ASCII
    (0x600, 0x700),    # Arabic
    (0x750, 0x780),    # Arabic supplement
    (0x2000, 0x2070),  # general punctuation
    (0xFB80, 0xFBC0),  # Arabic presentation forms B
)
FONT_LINK_RE = re.compile(
    r'[ \t]*<link\b[^>]*href="https://fonts\.(googleapis|gstatic)\.com[^"]*"[^>]*>\r?\n?')


def _glyph_set(html):
    chars = set(html)
    for lo, hi in SAFETY_RANGES:
        chars.update(chr(c) for c in range(lo, hi + 1))
    return chars


def _subset(ttf_path, chars, out_path):
    codes = ",".join("%04X" % ord(c) for c in sorted(chars))
    subset.main(["--unicodes=" + codes, "--no-hinting", "--desubroutinize",
                 "--layout-features=*", "--flavor=woff",
                 "--output-file=" + out_path, ttf_path])
    with open(out_path, "rb") as fh:
        return fh.read()


def face_css(blob, weight):
    b64 = base64.b64encode(blob).decode("ascii")
    return ("@font-face{font-family:'%s';font-style:normal;font-weight:%d;"
            "font-display:block;"
            "src:url(data:font/woff;base64,%s) format('woff');}" % (FAMILY, weight, b64))


def inline(html, font_dir, work_dir):
    """Return (html_with_embedded_fonts, {font_base: subset_bytes}, note).

    If no Cairo TTF is found the input is returned untouched, so the page keeps
    its original Google Fonts link instead of losing the family entirely.
    """
    os.makedirs(work_dir, exist_ok=True)
    chars = _glyph_set(html)
    faces = {}
    sizes = {}
    for weight, base in sorted(WEIGHTS.items()):
        src = os.path.join(font_dir, base + ".ttf")
        if not os.path.exists(src):
            continue
        blob = _subset(src, chars, os.path.join(work_dir, base + ".woff"))
        sizes[base] = len(blob)
        faces[weight] = blob
    if not faces:
        return html, {}

    css = "<style>\n" + "\n".join(face_css(b, w) for w, b in sorted(faces.items())) + "\n</style>"
    out, removed = FONT_LINK_RE.subn("", html)
    if not removed:
        note = "(no Google Fonts link found; block added anyway)"
    else:
        note = "removed %d remote font link(s)" % removed
    anchor = out.find("</head>")
    if anchor < 0:
        anchor = len(out)
    out = out[:anchor] + css + "\n" + out[anchor:]
    return out, sizes, note
