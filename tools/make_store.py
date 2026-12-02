"""Play listing art: phone screenshots with captions, and the feature graphic."""
import os, sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

SHOTS, REPO = sys.argv[1], sys.argv[2]
STORE = f"{REPO}/store"
RAW = f"{STORE}/raw"
os.makedirs(RAW, exist_ok=True)

BG_TOP, BG_BOTTOM = (14, 16, 22), (32, 22, 68)
VIOLET = (124, 92, 255)
TEXT = (244, 245, 250)
DIM = (168, 172, 196)

def font(size, bold=True):
    name = "Arial Bold.ttf" if bold else "Arial.ttf"
    try:
        return ImageFont.truetype(f"/System/Library/Fonts/Supplemental/{name}", size)
    except OSError:
        return ImageFont.load_default(size=size)

def backdrop(w, h, glow_at=(0.5, 0.28), glow_r=0.55):
    base = Image.new("RGB", (1, h))
    px = base.load()
    for y in range(h):
        t = y / max(1, h - 1)
        px[0, y] = tuple(round(BG_TOP[i] + (BG_BOTTOM[i] - BG_TOP[i]) * t) for i in range(3))
    img = base.resize((w, h), Image.BILINEAR)

    glow = Image.new("L", (w, h), 0)
    r = round(min(w, h) * glow_r)
    ImageDraw.Draw(glow).ellipse(
        [w * glow_at[0] - r, h * glow_at[1] - r, w * glow_at[0] + r, h * glow_at[1] + r], fill=90)
    glow = glow.filter(ImageFilter.GaussianBlur(round(min(w, h) * 0.18)))
    return Image.composite(Image.new("RGB", (w, h), VIOLET), img, glow)

def rounded(img, radius):
    mask = Image.new("L", img.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, img.size[0] - 1, img.size[1] - 1],
                                           radius=radius, fill=255)
    out = img.convert("RGBA")
    out.putalpha(mask)
    return out

def drop(canvas, img, xy, blur=34, alpha=150):
    shadow = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    solid = Image.new("RGBA", img.size, (0, 0, 0, alpha))
    solid.putalpha(Image.composite(img.split()[3], Image.new("L", img.size, 0), img.split()[3]))
    shadow.paste(solid, (xy[0], xy[1] + 18), solid)
    canvas.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(blur)))
    canvas.alpha_composite(img.convert("RGBA"), xy)

def centred(d, text, y, f, fill=TEXT, width=0):
    d.text((width / 2, y), text, font=f, fill=fill, anchor="ma")

SHOT_CAPTIONS = [
    ("store-raw-2-grid",    "Every photo becomes a page", "Pick them once, in the order you want"),
    ("store-raw-1-empty",   "Gallery or camera",          "No permissions asked, not even one"),
    ("store-raw-3-reorder", "Put the pages in order",     "Move one earlier or later, or drop it"),
    ("store-raw-4-ready",   "One tap, a real PDF",        "A4 pages, sized to each photo"),
    ("store-raw-5-share",   "Share it straight away",     "Mail, chat, cloud, printer, anywhere"),
    ("store-raw-6-open",    "Opens like any other PDF",   "Nothing to unpack on the other end"),
]

W, H = 1080, 1920
print("screenshots:")
for index, (name, headline, sub) in enumerate(SHOT_CAPTIONS, start=1):
    shot = Image.open(f"{SHOTS}/{name}.png").convert("RGB")
    shot.save(f"{RAW}/{index}-{name.replace('store-raw-', '')}.png")

    canvas = backdrop(W, H).convert("RGBA")
    d = ImageDraw.Draw(canvas)
    centred(d, headline, 112, font(62), TEXT, W)
    centred(d, sub, 196, font(38, False), DIM, W)

    target_h = 1460
    scaled = shot.resize((round(shot.width * target_h / shot.height), target_h), Image.LANCZOS)
    framed = rounded(scaled, 40)
    border = Image.new("RGBA", (framed.width + 8, framed.height + 8), (0, 0, 0, 0))
    ImageDraw.Draw(border).rounded_rectangle(
        [0, 0, border.width - 1, border.height - 1], radius=44, fill=(255, 255, 255, 34))
    border.alpha_composite(framed, (4, 4))
    drop(canvas, border, ((W - border.width) // 2, 310))

    out = f"{STORE}/phone-{index}.png"
    canvas.convert("RGB").save(out)
    print(f"  store/phone-{index}.png  {W}x{H}  {headline}")

# --- feature graphic ------------------------------------------------------
# Play crops the edges on some surfaces, so everything that matters stays well
# inside, and nothing is allowed to run past the text column into the artwork.

FW, FH = 1024, 500
TEXT_LEFT, TEXT_RIGHT = 68, 560
canvas = backdrop(FW, FH, glow_at=(0.72, 0.5), glow_r=0.72).convert("RGBA")
d = ImageDraw.Draw(canvas)

def fitted(text, size, bold, limit=TEXT_RIGHT - TEXT_LEFT):
    """Shrink until the line fits the text column."""
    while size > 14:
        f = font(size, bold)
        if d.textlength(text, font=f) <= limit:
            return f
        size -= 2
    return font(size, bold)

title = "PDF Maker"
tagline = "Photos to PDF, on your phone"
claim = "No permissions. No account."
d.text((TEXT_LEFT, 150), title, font=fitted(title, 86, True), fill=TEXT)
d.text((TEXT_LEFT + 4, 262), tagline, font=fitted(tagline, 38, False), fill=DIM)
d.text((TEXT_LEFT + 4, 316), claim, font=fitted(claim, 38, False), fill=VIOLET)

# page cards first, so the icon sits in front of them
cards = []
for name, angle in (("scan-notes", -8), ("photo-sunset", 7)):
    try:
        art = Image.open(f"{sys.argv[3]}/{name}.jpg").convert("RGB")
    except (OSError, IndexError):
        continue
    art = art.resize((148, 196), Image.LANCZOS)
    sheet = Image.new("RGB", (164, 212), (255, 255, 255))
    sheet.paste(art, (8, 8))
    cards.append(rounded(sheet, 10).rotate(angle, expand=True, resample=Image.BICUBIC))

if cards:
    right_edge = 972
    x = right_edge - cards[-1].width
    for card in reversed(cards):
        drop(canvas, card, (x, (FH - card.height) // 2), blur=22)
        x -= 86

icon = Image.open(f"{STORE}/play-icon-512.png").convert("RGBA").resize((236, 236), Image.LANCZOS)
drop(canvas, rounded(icon, 54), (618, (FH - 236) // 2), blur=28)

canvas.convert("RGB").save(f"{STORE}/feature-1024x500.png")
print(f"feature graphic:\n  store/feature-1024x500.png  {FW}x{FH}")
