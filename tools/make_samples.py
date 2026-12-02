"""Sample photos and page scans for the store screenshots."""
import math, random, sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

OUT = sys.argv[1]
random.seed(7)

def font(size, bold=False):
    name = "Arial Bold.ttf" if bold else "Arial.ttf"
    try:
        return ImageFont.truetype(f"/System/Library/Fonts/Supplemental/{name}", size)
    except OSError:
        return ImageFont.load_default(size=size)

def vgrad(w, h, top, bottom):
    img = Image.new("RGB", (1, h))
    px = img.load()
    for y in range(h):
        t = y / max(1, h - 1)
        px[0, y] = tuple(round(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
    return img.resize((w, h), Image.BILINEAR)

def grain(img, amount=5):
    noise = Image.effect_noise(img.size, 18).convert("L")
    return Image.blend(img, Image.merge("RGB", (noise, noise, noise)), amount / 100)

# --- photos ---------------------------------------------------------------

def sunset(w=2400, h=1600):
    img = vgrad(w, h, (255, 186, 110), (92, 54, 128))
    d = ImageDraw.Draw(img)
    d.ellipse([w * 0.58, h * 0.30, w * 0.58 + h * 0.30, h * 0.60], fill=(255, 238, 190))
    bands = [(0.62, (138, 92, 128)), (0.74, (96, 62, 104)), (0.86, (58, 38, 74))]
    for frac, colour in bands:
        pts = [(0, h)]
        x = 0
        base = h * frac
        while x <= w:
            pts.append((x, base - math.sin(x / w * 7 + frac * 9) * h * 0.06
                        - math.sin(x / w * 2.3) * h * 0.04))
            x += w / 60
        pts.append((w, h))
        d.polygon(pts, fill=colour)
    return grain(img)

def beach(w=2400, h=1600):
    img = vgrad(w, h, (126, 196, 232), (238, 232, 206))
    d = ImageDraw.Draw(img)
    img.paste(vgrad(w, int(h * 0.26), (28, 98, 136), (62, 150, 166)), (0, int(h * 0.46)))
    for i in range(7):                        # swell lines
        y = h * (0.50 + i * 0.028)
        pts = [(x, y + math.sin(x / w * 9 + i) * h * 0.006) for x in range(0, w + 1, 24)]
        d.line(pts, fill=(118, 182, 196), width=max(2, 7 - i))
    d.rectangle([0, h * 0.70, w, h * 0.745], fill=(214, 236, 236))
    img.paste(vgrad(w, int(h * 0.27), (232, 214, 176), (206, 184, 142)), (0, int(h * 0.735)))
    for _ in range(60):
        x, y = random.uniform(0, w), random.uniform(h * 0.74, h)
        r = random.uniform(2, 7)
        d.ellipse([x, y, x + r, y + r], fill=(206, 186, 146))
    d.ellipse([w * 0.12, h * 0.12, w * 0.12 + h * 0.16, h * 0.28], fill=(255, 248, 222))
    return grain(img)

def lake(w=1600, h=2400):
    img = vgrad(w, h, (118, 158, 196), (214, 226, 232))
    d = ImageDraw.Draw(img)
    peaks = [(0.10, 0.30, (74, 92, 124)), (0.45, 0.22, (56, 72, 104)), (0.80, 0.34, (88, 106, 136))]
    for cx, height, colour in peaks:
        d.polygon([(w * (cx - 0.34), h * 0.56), (w * cx, h * (0.56 - height)),
                   (w * (cx + 0.34), h * 0.56)], fill=colour)
    d.polygon([(w * 0.45 - w * 0.09, h * 0.42), (w * 0.45, h * 0.34),
               (w * 0.45 + w * 0.09, h * 0.42)], fill=(238, 242, 248))
    d.rectangle([0, h * 0.56, w, h], fill=(96, 128, 160))
    top, water, bottom = int(h * 0.30), int(h * 0.56), int(h * 0.82)
    mirror = img.crop((0, top, w, water)).transpose(Image.FLIP_TOP_BOTTOM)
    mirror = mirror.filter(ImageFilter.GaussianBlur(6)).resize((w, bottom - water), Image.BILINEAR)
    img.paste(Image.blend(img.crop((0, water, w, bottom)), mirror, 0.55), (0, water))
    return grain(img)

# --- page scans -----------------------------------------------------------

def paper(w, h, tint=(252, 251, 247)):
    img = Image.new("RGB", (w, h), tint)
    d = ImageDraw.Draw(img)
    for _ in range(140):                      # a little paper texture
        x, y = random.uniform(0, w), random.uniform(0, h)
        d.ellipse([x, y, x + random.uniform(1, 3), y + random.uniform(1, 3)],
                  fill=(243, 241, 234))
    return img

def scribble(d, x0, y0, x1, colour, thickness):
    """One line of handwriting."""
    x, y = x0, y0
    pts = []
    while x < x1:
        pts.append((x, y + math.sin(x / 26) * 7 + random.uniform(-3, 3)))
        x += 9
    d.line(pts, fill=colour, width=thickness, joint="curve")

def notes(w=1700, h=2300):
    img = paper(w, h, (250, 249, 243))
    d = ImageDraw.Draw(img)
    for i in range(1, 26):                    # ruled lines
        y = h * 0.10 + i * (h * 0.034)
        d.line([(w * 0.08, y), (w * 0.92, y)], fill=(206, 216, 230), width=3)
    d.line([(w * 0.14, h * 0.05), (w * 0.14, h * 0.95)], fill=(226, 186, 186), width=3)
    d.text((w * 0.18, h * 0.055), "Kitchen rebuild, notes", fill=(38, 48, 74), font=font(66, True))
    ink = (42, 56, 96)
    y = h * 0.135
    for i in range(22):
        if i in (5, 12, 17):
            y += h * 0.034
            continue
        end = w * random.uniform(0.55, 0.90)
        scribble(d, w * 0.18, y, end, ink, 5)
        if i in (3, 8, 14, 19):
            d.ellipse([w * 0.155, y - 8, w * 0.175, y + 12], outline=ink, width=4)
        y += h * 0.034
    return img

def whiteboard(w=2400, h=1700):
    img = Image.new("RGB", (w, h), (247, 248, 250))
    d = ImageDraw.Draw(img)
    d.rectangle([0, 0, w, h], outline=(214, 218, 226), width=14)
    blue, red, green = (44, 86, 186), (198, 62, 62), (34, 134, 94)
    d.text((w * 0.08, h * 0.08), "Release plan", fill=(40, 44, 56), font=font(84, True))
    boxes = [(0.08, 0.26, "Build", blue), (0.40, 0.26, "Test", green), (0.72, 0.26, "Ship", red)]
    for x, y, label, colour in boxes:
        d.rounded_rectangle([w * x, h * y, w * (x + 0.21), h * (y + 0.16)],
                            radius=18, outline=colour, width=9)
        d.text((w * (x + 0.105), h * (y + 0.08)), label, fill=colour,
               font=font(62, True), anchor="mm")
    for x in (0.29, 0.61):
        d.line([(w * x, h * 0.34), (w * (x + 0.11), h * 0.34)], fill=(40, 44, 56), width=8)
        d.polygon([(w * (x + 0.11), h * 0.34), (w * (x + 0.095), h * 0.325),
                   (w * (x + 0.095), h * 0.355)], fill=(40, 44, 56))
    y = h * 0.56
    for i in range(5):
        scribble(d, w * 0.10, y, w * random.uniform(0.45, 0.80), (40, 44, 56), 6)
        y += h * 0.072
    return img

def document(w=1700, h=2300):
    img = paper(w, h)
    d = ImageDraw.Draw(img)
    d.rectangle([w * 0.10, h * 0.08, w * 0.42, h * 0.095], fill=(124, 92, 255))
    d.text((w * 0.10, h * 0.12), "Quarterly summary", fill=(28, 32, 44), font=font(76, True))
    y = h * 0.20
    for block in (6, 5, 7, 4):
        for i in range(block):
            width = random.uniform(0.60, 0.80) if i < block - 1 else random.uniform(0.3, 0.55)
            d.rounded_rectangle([w * 0.10, y, w * (0.10 + width), y + h * 0.011],
                                radius=h * 0.006, fill=(96, 104, 124))
            y += h * 0.027
        y += h * 0.026
    d.rounded_rectangle([w * 0.10, y, w * 0.90, y + h * 0.16], radius=14,
                        fill=(238, 240, 248))
    for i in range(4):
        d.line([(w * 0.10, y + h * 0.032 * (i + 1)), (w * 0.90, y + h * 0.032 * (i + 1))],
               fill=(214, 218, 232), width=3)
    for i in range(3):
        d.rounded_rectangle([w * 0.13, y + h * 0.014 + h * 0.032 * i,
                             w * random.uniform(0.35, 0.6), y + h * 0.024 + h * 0.032 * i],
                            radius=6, fill=(140, 148, 170))
    return img

for name, maker in (("photo-sunset", sunset), ("photo-beach", beach), ("photo-lake", lake),
                    ("scan-notes", notes), ("scan-whiteboard", whiteboard),
                    ("scan-document", document)):
    im = maker()
    im.save(f"{OUT}/{name}.jpg", quality=90)
    print(name, im.size)
