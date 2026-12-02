"""Render the PDF Maker launcher icon: a white page with a photo glyph, on violet."""
import os, sys
from PIL import Image, ImageDraw

REPO = sys.argv[1]
SS = 4  # supersample

VIOLET_DEEP = (42, 28, 104)
VIOLET = (124, 92, 255)
VIOLET_LIGHT = (154, 128, 255)
PAPER = (255, 255, 255)
INK = (108, 78, 240)

def gradient(size):
    """Diagonal violet gradient."""
    w = h = size
    img = Image.new("RGB", (w, h))
    px = img.load()
    for y in range(h):
        for x in range(w):
            t = (x / w * 0.45 + y / h * 0.55)
            px[x, y] = tuple(
                round(VIOLET_DEEP[i] + (VIOLET[i] - VIOLET_DEEP[i]) * t) for i in range(3))
    return img

def glyph(size, paper=PAPER, ink=INK, flat=False):
    """A page with a folded corner and a photo (sun + mountains) on it."""
    s = size * SS
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    # page, slightly taller than wide, with the top-right corner folded away
    pw, ph = s * 0.78, s * 0.96
    x0, y0 = (s - pw) / 2, (s - ph) / 2
    x1, y1 = x0 + pw, y0 + ph
    fold = pw * 0.30
    r = s * 0.055

    page = [(x0, y0), (x1 - fold, y0), (x1, y0 + fold), (x1, y1), (x0, y1)]
    d.polygon(page, fill=paper)
    # round the outer corners by overdrawing a rounded rect on the safe part
    d.rounded_rectangle([x0, y0, x1 - fold * 0.55, y1], radius=r, fill=paper)
    d.rounded_rectangle([x0, y0 + fold * 0.55, x1, y1], radius=r, fill=paper)

    if not flat:
        # the folded corner, a darker triangle
        d.polygon([(x1 - fold, y0), (x1 - fold, y0 + fold), (x1, y0 + fold)],
                  fill=(222, 215, 255))

    # the photo inside the page
    m = pw * 0.14
    px0, py0 = x0 + m, y0 + ph * 0.30
    px1, py1 = x1 - m, y1 - ph * 0.16
    d.rounded_rectangle([px0, py0, px1, py1], radius=s * 0.028, fill=ink)

    inner = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    di = ImageDraw.Draw(inner)
    iw, ih = px1 - px0, py1 - py0
    sun_r = ih * 0.16
    di.ellipse([px0 + iw * 0.20 - sun_r, py0 + ih * 0.26 - sun_r,
                px0 + iw * 0.20 + sun_r, py0 + ih * 0.26 + sun_r], fill=paper)
    di.polygon([(px0 + iw * 0.06, py1), (px0 + iw * 0.42, py0 + ih * 0.42),
                (px0 + iw * 0.78, py1)], fill=paper)
    di.polygon([(px0 + iw * 0.52, py1), (px0 + iw * 0.76, py0 + ih * 0.58),
                (px1 - iw * 0.02, py1)], fill=paper)
    # keep the picture inside its rounded frame
    mask = Image.new("L", (s, s), 0)
    ImageDraw.Draw(mask).rounded_rectangle([px0, py0, px1, py1], radius=s * 0.028, fill=255)
    img.paste(inner, (0, 0), Image.composite(inner.split()[3], Image.new("L", (s, s), 0), mask))

    return img.resize((size, size), Image.LANCZOS)

def adaptive_foreground(size):
    """108dp canvas. The page is taller than it is wide, so its diagonal, not its
    width, has to fit the 72dp circle a round mask leaves visible."""
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    g = round(size * 0.50)
    img.paste(glyph(g), ((size - g) // 2, (size - g) // 2), glyph(g))
    return img

def monochrome_foreground(size):
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    g = round(size * 0.50)
    piece = glyph(g, paper=(255, 255, 255), ink=(0, 0, 0, 0), flat=True)
    # a solid silhouette: the system tints whatever is opaque
    solid = Image.new("RGBA", (g, g), (0, 0, 0, 0))
    solid.paste((255, 255, 255, 255), (0, 0, g, g), piece.split()[3])
    img.paste(solid, ((size - g) // 2, (size - g) // 2), solid)
    return img

def masked(size, radius_ratio, circle=False):
    """Legacy icon: gradient square (or circle) with the glyph on top."""
    base = gradient(size * SS).convert("RGBA")
    mask = Image.new("L", (size * SS, size * SS), 0)
    dm = ImageDraw.Draw(mask)
    if circle:
        dm.ellipse([0, 0, size * SS - 1, size * SS - 1], fill=255)
    else:
        dm.rounded_rectangle([0, 0, size * SS - 1, size * SS - 1],
                             radius=size * SS * radius_ratio, fill=255)
    base.putalpha(mask)
    g = round(size * SS * 0.60)
    piece = glyph(g)
    base.paste(piece, ((size * SS - g) // 2, (size * SS - g) // 2), piece)
    return base.resize((size, size), Image.LANCZOS)

def save(img, path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    img.save(path)
    print(f"  {path.replace(REPO + '/', '')}  {img.size[0]}x{img.size[1]}")

DENSITIES = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}

print("launcher icons:")
for name, scale in DENSITIES.items():
    d = f"{REPO}/res/mipmap-{name}"
    save(masked(round(48 * scale), 0.22), f"{d}/ic_launcher.png")
    save(masked(round(48 * scale), 0, circle=True), f"{d}/ic_launcher_round.png")
    save(adaptive_foreground(round(108 * scale)), f"{d}/ic_launcher_foreground.png")
    save(gradient(round(108 * scale)), f"{d}/ic_launcher_background.png")
    save(monochrome_foreground(round(108 * scale)), f"{d}/ic_launcher_monochrome.png")

print("store icon:")
play = gradient(512 * 2).convert("RGB")
g = round(512 * 2 * 0.60)
piece = glyph(g)
play.paste(piece, ((512 * 2 - g) // 2, (512 * 2 - g) // 2), piece)
save(play.resize((512, 512), Image.LANCZOS), f"{REPO}/store/play-icon-512.png")

print("preview sheet:")
sheet = Image.new("RGB", (900, 260), (236, 236, 242))
x = 40
for size in (192, 144, 96, 72, 48):
    ic = masked(size, 0.22)
    sheet.paste(ic, (x, 40 + (192 - size) // 2), ic)
    x += size + 30
rnd = masked(192, 0, circle=True)
sheet.paste(rnd, (x + 10, 40), rnd)
save(sheet, f"{REPO}/../pdf-maker-icon-preview.png")
