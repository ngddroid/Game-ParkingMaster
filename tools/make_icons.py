#!/usr/bin/env python3
"""Builds every icon of Car Parking Master: Drive from one square artwork (Pillow only).

Source: docs/store/icon-source.png (square, at least 1024 px). Writes:
  app/src/main/res/mipmap-*/ic_launcher_foreground.webp  adaptive-icon layer (108 dp, full bleed)
  app/src/main/res/mipmap-*/ic_launcher.webp             legacy square icon (48 dp, rounded corners)
  app/src/main/res/mipmap-*/ic_launcher_round.webp       legacy round icon (48 dp)
  app/src/main/res/drawable-*/ic_splash_icon.webp        Android 12+ system splash icon (288 dp, art in a 192 dp circle)
  app/src/main/assets/legal/app_logo.png                 logo and favicon of the website / legal pages (384 px)
  docs/store/icon-512.png                               Google Play icon (512 x 512, no alpha)
  docs/store/feature-graphic.png                        Google Play feature graphic (1024 x 500)
The themed (monochrome) icon is a vector: app/src/main/res/drawable/ic_launcher_mono.xml.
"""
import os, sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app/src/main/res")
SRC = os.path.join(ROOT, "docs/store/icon-source.png")
BUNGEE = os.path.join(RES, "font/bungee.ttf")
EXO = os.path.join(RES, "font/exo2.ttf")
DENSITIES = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}
CYAN, ORANGE, WHITE = (25, 227, 255), (255, 122, 26), (255, 255, 255)

# Fraction of the 108-unit adaptive canvas the artwork covers. Launchers show the middle 72 units,
# so 76 units shows ~95% of the artwork; the rest of the canvas is a blurred bleed for parallax effects.
ART_UNITS = 76


def save(im, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    im.save(path, optimize=True)


def save_res(im, path_no_ext):
    """Android resources are written as lossy WebP (with alpha) to keep the APK small. A PNG with the
    same name would clash with it, so a stale one is removed."""
    os.makedirs(os.path.dirname(path_no_ext), exist_ok=True)
    im.save(path_no_ext + ".webp", "WEBP", quality=90, method=6)
    if os.path.exists(path_no_ext + ".png"):
        os.remove(path_no_ext + ".png")


def fit(img, size):
    return img.resize((size, size), Image.LANCZOS)


def mask(size, shape):
    m = Image.new("L", (size * 4, size * 4), 0)
    d = ImageDraw.Draw(m)
    if shape == "circle":
        d.ellipse([0, 0, size * 4 - 1, size * 4 - 1], fill=255)
    else:
        d.rounded_rectangle([0, 0, size * 4 - 1, size * 4 - 1], radius=int(size * 4 * 0.22), fill=255)
    return m.resize((size, size), Image.LANCZOS)


def adaptive_layer(art, size):
    """Full-bleed 108 dp layer: blurred art behind, sharp art over the middle ART_UNITS."""
    bleed = fit(art, size).filter(ImageFilter.GaussianBlur(size * 0.03))
    inner = round(size * ART_UNITS / 108)
    o = (size - inner) // 2
    bleed.paste(fit(art, inner), (o, o))
    return bleed.convert("RGBA")


def shaped(art, size, shape):
    im = fit(art, size).convert("RGBA")
    im.putalpha(mask(size, shape))
    return im


def splash_icon(art, size):
    """288 dp canvas, artwork as a 192 dp circle in the middle, transparent outside."""
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    inner = round(size * 192 / 288)
    o = (size - inner) // 2
    canvas.alpha_composite(shaped(art, inner, "circle"), (o, o))
    return canvas


# Promo banner (Play "feature graphic", 1024 x 500). Play crops and overlays its edges in some places,
# so every title, icon and badge stays inside SAFE: 10% empty space left and right, 8% top and bottom.
# Only background decoration runs to the edges.
FG_W, FG_H = 1024, 500
SAFE = (102, 40, 1024 - 102, 500 - 40)   # x0, y0, x1, y1
NIGHT = (7, 10, 26)


def rounded(img, size, radius):
    im = fit(img, size).convert("RGBA")
    m = Image.new("L", (size * 4, size * 4), 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, size * 4 - 1, size * 4 - 1], radius=radius * 4, fill=255)
    im.putalpha(m.resize((size, size), Image.LANCZOS))
    return im


def fit_font(d, text, path, start, max_w):
    size = start
    while size > 10:
        f = ImageFont.truetype(path, size)
        if d.textlength(text, font=f) <= max_w:
            return f
        size -= 1
    return ImageFont.truetype(path, size)


def feature_graphic(art):
    W, H = FG_W, FG_H
    x0, y0, x1, y1 = SAFE
    # background: the artwork blown up, blurred and darkened (runs to every edge, safe to crop)
    bg = art.resize((W, W), Image.LANCZOS).crop((0, 300, W, 300 + H)).filter(ImageFilter.GaussianBlur(16))
    bg = Image.blend(bg.convert("RGB"), Image.new("RGB", (W, H), NIGHT), 0.58).convert("RGBA")
    shade = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    sd = ImageDraw.Draw(shade)
    for x in range(W):  # darker behind the text, lighter behind the icon
        t = max(0.0, 1 - x / (W * 0.62))
        sd.line([(x, 0), (x, H)], fill=NIGHT + (int(150 * t),))
    bg.alpha_composite(shade)
    deco = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    dd = ImageDraw.Draw(deco)
    for x in range(-40, W + 40, 120):  # road lane dashes along the bottom edge
        dd.rounded_rectangle([x, H - 26, x + 64, H - 18], radius=4, fill=(255, 255, 255, 70))
    for i in range(0, W, 28):          # parking-bay tick strip along the top edge
        dd.line([(i, 0), (i, 10 if i % 140 else 18)], fill=CYAN + (110,), width=3)
    bg.alpha_composite(deco)

    # icon, right side of the safe area
    S = 316
    ix, iy = x1 - S - 14, (H - S) // 2  # 14 px keeps the white frame and shadow inside SAFE too
    glow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(glow).ellipse([ix - 70, iy - 60, ix + S + 70, iy + S + 60], fill=CYAN + (110,))
    bg.alpha_composite(glow.filter(ImageFilter.GaussianBlur(46)))
    sh = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(sh).rounded_rectangle([ix + 6, iy + 14, ix + S + 6, iy + S + 14], radius=70, fill=(0, 0, 0, 190))
    bg.alpha_composite(sh.filter(ImageFilter.GaussianBlur(14)))
    frame = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(frame).rounded_rectangle([ix - 7, iy - 7, ix + S + 7, iy + S + 7], radius=76, fill=WHITE + (255,))
    bg.alpha_composite(frame)
    bg.alpha_composite(rounded(art, S, 68), (ix, iy))

    # sparkles around the icon (inside the safe area)
    d = ImageDraw.Draw(bg)
    for cx, cy, r, col in ((ix - 22, iy + 36, 13, (155, 255, 60)), (ix + S - 14, iy + S + 4, 9, WHITE), (ix + 30, iy + S + 6, 7, CYAN)):
        k = r * 0.28
        d.polygon([(cx, cy - r), (cx + k, cy - k), (cx + r, cy), (cx + k, cy + k), (cx, cy + r), (cx - k, cy + k), (cx - r, cy), (cx - k, cy - k)], fill=col + (255,))

    # text block, left side of the safe area
    tx = x0 + 8                      # 8 px keeps the 4 px title outline inside SAFE
    max_w = ix - 40 - tx
    f_title = fit_font(d, "CAR PARKING", BUNGEE, 62, max_w)
    ink = NIGHT + (255,)
    d.text((tx, 92), "CAR PARKING", font=f_title, fill=WHITE + (255,), stroke_width=4, stroke_fill=ink)
    d.text((tx, 92 + f_title.size + 12), "MASTER", font=f_title, fill=CYAN + (255,), stroke_width=4, stroke_fill=ink)
    py = 92 + 2 * (f_title.size + 12) + 10
    f_pill = ImageFont.truetype(BUNGEE, 30)
    pw = int(d.textlength("DRIVE", font=f_pill)) + 48
    d.rounded_rectangle([tx, py + 5, tx + pw, py + 55], radius=16, fill=(196, 86, 10, 255))
    d.rounded_rectangle([tx, py, tx + pw, py + 50], radius=16, fill=ORANGE + (255,))
    d.text((tx + pw / 2, py + 26), "DRIVE", font=f_pill, fill=ink, anchor="mm")
    f_tag = ImageFont.truetype(EXO, 25)
    d.text((tx + pw + 18, py + 25), "Steer. Reverse. Park!", font=f_tag, fill=(230, 238, 255, 255), anchor="lm")
    # feature chips
    cy = py + 76
    f_chip = ImageFont.truetype(BUNGEE, 14)
    cx = tx
    for label in ("10,000 LEVELS", "58 CARS", "PLAYS OFFLINE"):
        w = int(d.textlength(label, font=f_chip)) + 26
        d.rounded_rectangle([cx, cy, cx + w, cy + 34], radius=17, fill=(11, 16, 38, 200), outline=CYAN + (255,), width=2)
        d.text((cx + w / 2, cy + 18), label, font=f_chip, fill=WHITE + (255,), anchor="mm")
        cx += w + 10
    assert cx - 10 <= ix - 20, "feature chips run into the icon"
    return bg.convert("RGB")


def safe_area_preview(fg):
    """Same banner with the safe area drawn on, for checking (not uploaded)."""
    im = fg.convert("RGBA")
    ov = Image.new("RGBA", im.size, (0, 0, 0, 0))
    od = ImageDraw.Draw(ov)
    x0, y0, x1, y1 = SAFE
    for box in ((0, 0, x0, FG_H), (x1, 0, FG_W, FG_H)):
        od.rectangle(box, fill=(255, 40, 80, 70))
    od.rectangle([x0, y0, x1, y1], outline=(255, 40, 80, 255), width=2)
    im.alpha_composite(ov)
    return im.convert("RGB")


def main():
    art = Image.open(SRC).convert("RGB")
    if art.width != art.height:
        s = min(art.size)
        art = art.crop(((art.width - s) // 2, (art.height - s) // 2, (art.width + s) // 2, (art.height + s) // 2))
    for name, k in DENSITIES.items():
        save_res(adaptive_layer(art, round(108 * k)), f"{RES}/mipmap-{name}/ic_launcher_foreground")
        save_res(shaped(art, round(48 * k), "rounded"), f"{RES}/mipmap-{name}/ic_launcher")
        save_res(shaped(art, round(48 * k), "circle"), f"{RES}/mipmap-{name}/ic_launcher_round")
        save_res(splash_icon(art, round(288 * k)), f"{RES}/drawable-{name}/ic_splash_icon")
        old_bg = f"{RES}/mipmap-{name}/ic_launcher_background.png"  # the previous icon's background layer, now unused
        if os.path.exists(old_bg):
            os.remove(old_bg)
    save(fit(art, 384), os.path.join(ROOT, "app/src/main/assets/legal/app_logo.png"))  # shown at 168 px; 384 covers 2x screens
    save(fit(art, 512), os.path.join(ROOT, "docs/store/icon-512.png"))
    fg = feature_graphic(art)
    save(fg, os.path.join(ROOT, "docs/store/feature-graphic.png"))
    if "--preview" in sys.argv:  # --preview <file.png>: also write the banner with the safe area marked
        save(safe_area_preview(fg), sys.argv[sys.argv.index("--preview") + 1])
    print("icons done")


if __name__ == "__main__":
    main()
