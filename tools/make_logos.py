"""RePDF brand assets — concept B (file with a PDF label), coral, plus Android exports."""
import os
import re
from fontTools.ttLib import TTFont
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen

ROOT = r"D:\pdf viewer"
OUT = os.path.join(ROOT, "logos")
RES = os.path.join(ROOT, r"app\src\main\res")
FONT_DIR = r"C:\Users\Asus\AppData\Local\Temp\opencode\inter\extras\ttf"
os.makedirs(OUT, exist_ok=True)

BOLD = os.path.join(FONT_DIR, "Inter-Bold.ttf")
SEMIBOLD = os.path.join(FONT_DIR, "Inter-SemiBold.ttf")
REGULAR = os.path.join(FONT_DIR, "Inter-Regular.ttf")

NAME = "RePDF"
TAGLINE = "every PDF, on one shelf"

INK = "#16202B"
CORAL = {
    "base": "#FF5A45",
    "dark": "#D63A26",
    "light": "#FFE4DE",
    "mid": "#FFB3A6",
    "accent_dark": "#FF8E7B",
    "bg": "#FFE4DE",
    "icon_page": "#FFFFFF",
    "icon_fold": "#FFD3CA",
}

# ------------------------------------------------------------------ type
def text_path(font_file, text, size, tracking_em, x, baseline):
    font = TTFont(font_file)
    cmap = font.getBestCmap()
    glyphs = font.getGlyphSet()
    upm = font["head"].unitsPerEm
    hmtx = font["hmtx"]
    scale = size / upm
    pen_x = x
    parts = []
    for ch in text:
        if ch == " ":
            pen_x += size * 0.26 + tracking_em * size
            continue
        name = cmap.get(ord(ch))
        if name is None:
            continue
        pen = SVGPathPen(glyphs, ntos=lambda v: f"{v:.2f}")
        glyphs[name].draw(TransformPen(pen, (scale, 0, 0, -scale, pen_x, baseline)))
        d = pen.getCommands()
        if d:
            parts.append(d)
        pen_x += hmtx[name][0] * scale + tracking_em * size
    return " ".join(parts), pen_x - tracking_em * size


def centre_of(font, text, size, tracking, cx, baseline):
    _, end = text_path(font, text, size, tracking, 0, baseline)
    return text_path(font, text, size, tracking, cx - end / 2, baseline)[0]


def wordmark(x, baseline, size=84, tracking=0.05):
    """Re | PDF in two tones — the name is literally re + PDF."""
    cut = NAME.index("PDF")
    head, end_head = text_path(SEMIBOLD, NAME[:cut], size, tracking, x, baseline)
    tail, end_tail = text_path(SEMIBOLD, NAME[cut:], size, tracking, end_head + tracking * size, baseline)
    return head, tail, end_tail


# ------------------------------------------------------------------ shapes
def page_path(x, y, w, h, r, cut):
    return (
        f"M{x} {y + r} A{r} {r} 0 0 1 {x + r} {y} H{x + w - cut} "
        f"L{x + w} {y + cut} V{y + h - r} A{r} {r} 0 0 1 {x + w - r} {y + h} "
        f"H{x + r} A{r} {r} 0 0 1 {x} {y + h - r} Z"
    )


def pill(x, y, w, h):
    r = h / 2
    return (
        f"M{x + r} {y} H{x + w - r} A{r} {r} 0 0 1 {x + w - r} {y + h} "
        f"H{x + r} A{r} {r} 0 0 1 {x + r} {y} Z"
    )


PAGE = (52, 38, 136, 164, 16, 44)      # x, y, w, h, radius, dog-ear
BAND_TOP = 148
LABEL_SIZE = 36
LABEL_BASE = 188
LABEL_X = 120


def band_path():
    x, y, w, h, r, _ = PAGE
    return (
        f"M{x} {BAND_TOP} H{x + w} V{y + h - r} A{r} {r} 0 0 1 {x + w - r} {y + h} "
        f"H{x + r} A{r} {r} 0 0 1 {x} {y + h - r} Z"
    )


def mark_b(p):
    """The chosen mark: page + text lines + coral label carrying PDF."""
    x, y, w, h, r, cut = PAGE
    lines = "".join(
        f'<path d="{pill(74, yy, ww, 8)}" fill="{p["mid"]}"/>'
        for yy, ww in ((74, 64), (94, 50), (114, 58))
    )
    return (
        f'<path d="{page_path(x, y, w, h, r, cut)}" fill="{p["light"]}"/>'
        f'<path d="M{x + w - cut} {y} L{x + w} {y + cut} H{x + w - cut} Z" fill="{p["mid"]}"/>'
        f"{lines}"
        f'<path d="{band_path()}" fill="{p["base"]}"/>'
        f'<path d="{centre_of(BOLD, "PDF", LABEL_SIZE, 0.02, LABEL_X, LABEL_BASE)}" fill="#FFFFFF"/>'
    )


def file_glyph(p, x, y, w, h, r, cut, size, baseline):
    body = (
        f'<path d="{page_path(x, y, w, h, r, cut)}" fill="{p["base"]}"/>'
        f'<path d="M{x + w - cut} {y} L{x + w} {y + cut} H{x + w - cut} Z" '
        f'fill="#fff" fill-opacity="0.30"/>'
    )
    label = centre_of(BOLD, "PDF", size, 0.02, x + w / 2, baseline)
    return (
        body
        + f'<path d="{label}" fill="#000" fill-opacity="0.17" transform="translate(0 3)"/>'
        + f'<path d="{label}" fill="#fff"/>'
    )


def mark_a(p):
    return file_glyph(p, 52, 26, 136, 182, 16, 46, 44, 138)


def mark_c(p):
    return (
        f'<rect x="66" y="26" width="120" height="158" rx="14" fill="{p["light"]}"/>'
        f'<rect x="59" y="33" width="120" height="158" rx="14" fill="{p["mid"]}"/>'
        + file_glyph(p, 52, 40, 120, 158, 14, 40, 36, 136)
    )


def flatten(svg, ink, head, muted):
    return (
        svg.replace("var(--ink)", ink)
        .replace("var(--accent)", head)
        .replace("var(--muted)", muted)
    )


# ------------------------------------------------------------------ lockups
def lockup(slug, mark, p, wm_size=84):
    head, tail, wm_end = wordmark(282, 206, wm_size)
    tg, tg_end = text_path(REGULAR, TAGLINE, 21, 0.01, 282, 250)
    width = int(max(wm_end, tg_end) + 44)
    for suffix in ("", "-dark"):
        dark = suffix == "-dark"
        svg = (
            f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width} 340" '
            f'role="img" aria-label="{NAME}" '
            f'style="--ink:{INK};--accent:{p["base"]};--muted:#5B6875">\n'
            f'  <g transform="translate(0 50)">{mark}</g>\n'
            f'  <path d="{head}" fill="var(--accent)"/>\n'
            f'  <path d="{tail}" fill="var(--ink)"/>\n'
            f'  <path d="{tg}" fill="var(--muted)"/>\n'
            f"</svg>\n"
        )
        svg = flatten(
            svg,
            "#F4EFE5" if dark else INK,
            p["accent_dark"] if dark else p["base"],
            "#A9B4BE" if dark else "#5B6875",
        )
        with open(os.path.join(OUT, f"{slug}{suffix}.svg"), "w", encoding="utf-8") as f:
            f.write(svg)
    return width


def mark_file(slug, mark, p):
    for suffix, dark in (("", False), ("-dark", True)):
        svg = (
            f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 240 240" role="img" '
            f'aria-label="{NAME}" style="--ink:{INK};--accent:{p["base"]};--muted:#5B6875">\n'
            f"  {mark}\n</svg>\n"
        )
        svg = flatten(
            svg, "#F4EFE5" if dark else INK, p["accent_dark"] if dark else p["base"],
            "#A9B4BE" if dark else "#5B6875",
        )
        with open(os.path.join(OUT, f"{slug}-mark{suffix}.svg"), "w", encoding="utf-8") as f:
            f.write(svg)


# ------------------------------------------------------------------ app icon
def icon_svg(p):
    """Squircle: soft coral field, white file, coral label."""
    x, y, w, h, r, cut = PAGE
    scale = 4.2
    off_x = (1024 - w * scale) / 2 - x * scale
    off_y = (1024 - h * scale) / 2 - y * scale
    lines = "".join(
        f'<path d="{pill(74, yy, ww, 8)}" fill="{p["icon_fold"]}"/>'
        for yy, ww in ((74, 64), (94, 50), (114, 58))
    )
    glyph = (
        f'<path d="{page_path(x, y, w, h, r, cut)}" fill="{p["icon_page"]}"/>'
        f'<path d="M{x + w - cut} {y} L{x + w} {y + cut} H{x + w - cut} Z" fill="{p["icon_fold"]}"/>'
        f"{lines}"
        f'<path d="{band_path()}" fill="{p["base"]}"/>'
        f'<path d="{centre_of(BOLD, "PDF", LABEL_SIZE, 0.02, LABEL_X, LABEL_BASE)}" fill="#FFFFFF"/>'
    )
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1024 1024" role="img" '
        f'aria-label="{NAME} app icon">\n'
        f'  <rect width="1024" height="1024" rx="232" fill="{p["bg"]}"/>\n'
        f'  <g transform="translate({off_x:.2f} {off_y:.2f}) scale({scale})">{glyph}</g>\n'
        f"</svg>\n"
    )


def icon_round_svg(p):
    """Legacy round icon: the same file, on a full-bleed coral disc."""
    x, y, w, h, r, cut = PAGE
    scale = 4.2
    off_x = (1024 - w * scale) / 2 - x * scale
    off_y = (1024 - h * scale) / 2 - y * scale
    lines = "".join(
        f'<path d="{pill(74, yy, ww, 8)}" fill="{p["icon_fold"]}"/>'
        for yy, ww in ((74, 64), (94, 50), (114, 58))
    )
    glyph = (
        f'<path d="{page_path(x, y, w, h, r, cut)}" fill="{p["icon_page"]}"/>'
        f'<path d="M{x + w - cut} {y} L{x + w} {y + cut} H{x + w - cut} Z" fill="{p["icon_fold"]}"/>'
        f"{lines}"
        f'<path d="{band_path()}" fill="{p["base"]}"/>'
        f'<path d="{centre_of(BOLD, "PDF", LABEL_SIZE, 0.02, LABEL_X, LABEL_BASE)}" fill="#FFFFFF"/>'
    )
    return (
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1024 1024" role="img" '
        f'aria-label="{NAME} round icon">\n'
        f'  <circle cx="512" cy="512" r="512" fill="{p["bg"]}"/>\n'
        f'  <g transform="translate({off_x:.2f} {off_y:.2f}) scale({scale})">{glyph}</g>\n'
        f"</svg>\n"
    )


# ------------------------------------------------------------------ android
def export_android(p):
    x, y, w, h, r, cut = PAGE
    # page 136x182 -> 54x72 inside the 108 viewport, centred
    s = 58 / w
    tx = 54 - (x + w / 2) * s
    ty = 54 - (y + h / 2) * s
    pdf = centre_of(BOLD, "PDF", LABEL_SIZE, 0.02, LABEL_X, LABEL_BASE)
    lines = "".join(pill(74, yy, ww, 8) for yy, ww in ((74, 64), (94, 50), (114, 58)))

    def vec(body):
        return (
            '<?xml version="1.0" encoding="utf-8"?>\n'
            '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
            '    android:width="108dp"\n'
            '    android:height="108dp"\n'
            '    android:viewportWidth="108"\n'
            '    android:viewportHeight="108">\n'
            f'    <group\n'
            f'        android:translateX="{tx:.3f}"\n'
            f'        android:translateY="{ty:.3f}"\n'
            f'        android:scaleX="{s:.5f}"\n'
            f'        android:scaleY="{s:.5f}">\n'
            f"{body}"
            "    </group>\n"
            "</vector>\n"
        )

    fg = (
        f'        <path\n            android:fillColor="{p["icon_page"]}"\n'
        f'            android:pathData="{page_path(x, y, w, h, r, cut)}" />\n'
        f'        <path\n            android:fillColor="{p["icon_fold"]}"\n'
        f'            android:pathData="M{x + w - cut},{y} L{x + w},{y + cut} H{x + w - cut} Z" />\n'
        f'        <path\n            android:fillColor="{p["icon_fold"]}"\n'
        f'            android:pathData="{lines}" />\n'
        f'        <path\n            android:fillColor="{p["base"]}"\n'
        f'            android:pathData="{band_path()}" />\n'
        f'        <path\n            android:fillColor="#FFFFFF"\n'
        f'            android:pathData="{pdf}" />\n'
    )
    mono = (
        f'        <path\n            android:fillColor="#FFFFFF"\n'
        f'            android:fillType="evenOdd"\n'
        f'            android:pathData="{page_path(x, y, w, h, r, cut)} {pdf}" />\n'
    )
    with open(os.path.join(RES, r"drawable\ic_launcher_foreground.xml"), "w", encoding="utf-8") as f:
        f.write(vec(fg))
    with open(os.path.join(RES, r"drawable\ic_launcher_monochrome.xml"), "w", encoding="utf-8") as f:
        f.write(vec(mono))

    adaptive = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        '    <background android:drawable="@color/ic_launcher_background" />\n'
        '    <foreground android:drawable="@drawable/ic_launcher_foreground" />\n'
        '    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />\n'
        "</adaptive-icon>\n"
    )
    for name in ("ic_launcher", "ic_launcher_round"):
        with open(os.path.join(RES, rf"mipmap-anydpi-v26\{name}.xml"), "w", encoding="utf-8") as f:
            f.write(adaptive)

    colors_path = os.path.join(RES, r"values\colors.xml")
    with open(colors_path, encoding="utf-8") as f:
        colors = f.read()
    colors = re.sub(
        r'<color name="ic_launcher_background">.*?</color>',
        f'<color name="ic_launcher_background">{p["bg"]}</color>',
        colors,
    )
    with open(colors_path, "w", encoding="utf-8") as f:
        f.write(colors)


# ------------------------------------------------------------------ build
p = CORAL
mark = mark_b(p)
lockup("repdf-logo", mark, p)
mark_file("repdf", mark, p)
lockup("repdf-alt-a-engraved", mark_a(p), p)
lockup("repdf-alt-c-stack", mark_c(p), p)

with open(os.path.join(OUT, "repdf-icon.svg"), "w", encoding="utf-8") as f:
    f.write(icon_svg(p))
with open(os.path.join(OUT, "repdf-icon-round.svg"), "w", encoding="utf-8") as f:
    f.write(icon_round_svg(p))

export_android(p)

# ------------------------------------------------------------------ sheet
small = "".join(
    f'<span class="fav"><img src="repdf-mark.svg" style="width:{px}px;height:{px}px" alt=""></span>'
    for px in (16, 20, 24, 32, 48)
)
html = f'''<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{NAME} — identity</title>
<style>
  :root {{ --bg:#F2EEE7; --card:#fff; --text:#16202B; --muted:#5B6875; --line:rgba(22,32,43,.12); }}
  * {{ box-sizing:border-box; }}
  body {{ margin:0; padding:46px 38px 64px; background:var(--bg); color:var(--text);
    font-family:Inter, ui-sans-serif, system-ui, -apple-system, "Segoe UI", sans-serif;
    -webkit-font-smoothing:antialiased; }}
  header {{ max-width:1080px; margin:0 auto 30px; }}
  h1 {{ font-size:13px; letter-spacing:.2em; text-transform:uppercase; font-weight:600; margin:0 0 10px; }}
  header p {{ margin:0; max-width:66ch; color:var(--muted); font-size:15px; line-height:1.6; }}
  .grid {{ max-width:1080px; margin:0 auto; display:grid; gap:22px; }}
  .card {{ background:var(--card); border:1px solid var(--line); border-radius:18px; overflow:hidden; }}
  .art {{ padding:30px 28px; }}
  .art.light {{ background:#fff; }}
  .art.dark {{ background:#16202B; }}
  .art img {{ width:100%; height:auto; display:block; }}
  .meta {{ padding:16px 24px 20px; border-top:1px solid var(--line); font-size:14px; color:var(--muted); }}
  .meta b {{ color:var(--text); font-weight:600; }}
  .band {{ max-width:1080px; margin:22px auto 0; background:var(--card); border:1px solid var(--line);
           border-radius:18px; padding:24px 28px; display:flex; gap:26px; align-items:center; flex-wrap:wrap; }}
  .band h3 {{ margin:0; font-size:12.5px; letter-spacing:.14em; text-transform:uppercase; font-weight:600;
              width:100%; }}
  .icon img {{ width:128px; height:128px; border-radius:29px; display:block;
               box-shadow:0 14px 30px rgba(22,32,43,.16); }}
  .note {{ max-width:44ch; color:var(--muted); font-size:13.5px; line-height:1.55; }}
  .favrow {{ display:flex; align-items:center; gap:12px; }}
  .fav {{ display:inline-flex; padding:5px; background:#fff; border:1px solid var(--line);
          border-radius:8px; line-height:0; }}
  .alts {{ display:flex; gap:22px; flex-wrap:wrap; width:100%; }}
  .alt {{ flex:1 1 320px; background:#fff; border:1px solid var(--line); border-radius:12px; padding:18px; }}
  .alt img {{ width:100%; height:auto; display:block; }}
  .alt span {{ display:block; margin-top:10px; font-size:12.5px; color:var(--muted); }}
</style>
</head>
<body>
<header>
  <h1>{NAME} · identity</h1>
  <p>Concept B, coral. A file you can open with PDF sitting in a solid label — the band still reads as
     "document" at 16 px, where the letters have already blurred. The wordmark splits at the seam in the
     name: <b>Re</b> in coral, <b>PDF</b> in ink.</p>
</header>
<div class="grid">
  <section class="card">
    <div class="art light"><img src="repdf-logo.svg" alt=""></div>
    <div class="art dark"><img src="repdf-logo-dark.svg" alt=""></div>
    <div class="meta"><b>Primary lockup</b> — horizontal, light and dark. Tagline optional.</div>
  </section>
</div>

<div class="band">
  <h3>App icon</h3>
  <div class="icon"><img src="repdf-icon.svg" alt=""></div>
  <div class="note">White file on a soft coral field so the label still has contrast against the tile.
    The launcher version in the app is the same geometry as a vector, plus a monochrome layer for
    themed icons.</div>
</div>

<div class="band">
  <h3>Small sizes</h3>
  <div class="favrow">{small}</div>
  <div class="note">16, 20, 24, 32, 48 px. The band is what survives; the letters are a bonus.</div>
</div>

<div class="band">
  <h3>Not chosen</h3>
  <div class="alts">
    <div class="alt"><img src="repdf-alt-a-engraved.svg" alt=""><span>A — PDF engraved into the page</span></div>
    <div class="alt"><img src="repdf-alt-c-stack.svg" alt=""><span>C — stack of files</span></div>
  </div>
</div>
</body>
</html>
'''
with open(os.path.join(OUT, "index.html"), "w", encoding="utf-8") as f:
    f.write(html)

print("wrote", sorted(os.listdir(OUT)))
print("android:", os.path.exists(os.path.join(RES, r"drawable\ic_launcher_foreground.xml")))
