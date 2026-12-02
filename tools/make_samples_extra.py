"""Six more sample pages, so the grid in the store shot fills out."""
import math, random, sys
from PIL import Image, ImageDraw, ImageFont

OUT = sys.argv[1]
random.seed(19)

def font(size, bold=False):
    name = "Arial Bold.ttf" if bold else "Arial.ttf"
    try:
        return ImageFont.truetype(f"/System/Library/Fonts/Supplemental/{name}", size)
    except OSError:
        return ImageFont.load_default(size=size)

def vgrad(w, h, top, bottom):
    strip = Image.new("RGB", (1, h))
    px = strip.load()
    for y in range(h):
        t = y / max(1, h - 1)
        px[0, y] = tuple(round(top[i] + (bottom[i] - top[i]) * t) for i in range(3))
    return strip.resize((w, h), Image.BILINEAR)

def grain(img, amount=5):
    noise = Image.effect_noise(img.size, 18).convert("L")
    return Image.blend(img, Image.merge("RGB", (noise, noise, noise)), amount / 100)

def paper(w, h, tint=(252, 251, 247)):
    img = Image.new("RGB", (w, h), tint)
    d = ImageDraw.Draw(img)
    for _ in range(140):
        x, y = random.uniform(0, w), random.uniform(0, h)
        d.ellipse([x, y, x + random.uniform(1, 3), y + random.uniform(1, 3)], fill=(243, 241, 234))
    return img

def lines(d, x, y, w, h, count, colour=(96, 104, 124), last_short=True):
    for i in range(count):
        frac = random.uniform(0.55, 1.0) if not (last_short and i == count - 1) else random.uniform(0.25, 0.5)
        d.rounded_rectangle([x, y, x + w * frac, y + h * 0.011], radius=h * 0.006, fill=colour)
        y += h * 0.027
    return y

def forest(w=2400, h=1600):
    img = vgrad(w, h, (168, 206, 198), (56, 96, 72))
    d = ImageDraw.Draw(img)
    for layer, (base, colour) in enumerate([(0.56, (92, 134, 102)), (0.70, (58, 102, 76)), (0.86, (34, 70, 54))]):
        x = -w * 0.05
        while x < w * 1.05:
            th = h * random.uniform(0.18, 0.30) * (1 + layer * 0.25)
            d.polygon([(x - w * 0.035, h * base), (x, h * base - th), (x + w * 0.035, h * base)], fill=colour)
            x += w * random.uniform(0.028, 0.05)
        d.rectangle([0, h * base, w, h], fill=colour)
    return grain(img)

def city(w=2400, h=1600):
    img = vgrad(w, h, (46, 54, 102), (226, 136, 112))
    d = ImageDraw.Draw(img)
    d.ellipse([w * 0.70, h * 0.46, w * 0.70 + h * 0.18, h * 0.64], fill=(255, 216, 160))
    x = 0
    while x < w:
        bw = w * random.uniform(0.04, 0.085)
        bh = h * random.uniform(0.18, 0.48)
        d.rectangle([x, h - bh, x + bw, h], fill=(34, 36, 62))
        for row in range(int(bh / (h * 0.045))):
            for col in range(int(bw / (w * 0.022))):
                if random.random() < 0.45:
                    wx = x + w * 0.008 + col * w * 0.022
                    wy = h - bh + h * 0.02 + row * h * 0.045
                    d.rectangle([wx, wy, wx + w * 0.009, wy + h * 0.022], fill=(250, 214, 140))
        x += bw + w * 0.006
    return grain(img)

def desert(w=1600, h=2400):
    img = vgrad(w, h, (248, 206, 158), (182, 120, 86))
    d = ImageDraw.Draw(img)
    d.ellipse([w * 0.58, h * 0.16, w * 0.58 + w * 0.22, h * 0.16 + w * 0.22], fill=(255, 242, 206))
    for base, colour in [(0.52, (226, 176, 126)), (0.66, (198, 142, 100)), (0.82, (156, 102, 72))]:
        pts = [(0, h)]
        x = 0
        while x <= w:
            pts.append((x, h * base + math.sin(x / w * 4 + base * 7) * h * 0.05))
            x += w / 50
        pts.append((w, h))
        d.polygon(pts, fill=colour)
    return grain(img)

def letter(w=1700, h=2300):
    img = paper(w, h)
    d = ImageDraw.Draw(img)
    d.ellipse([w * 0.10, h * 0.07, w * 0.175, h * 0.125], fill=(124, 92, 255))
    d.text((w * 0.20, h * 0.082), "Harbour Works", fill=(28, 32, 44), font=font(58, True))
    d.text((w * 0.20, h * 0.105), "Fitting and repairs", fill=(130, 138, 158), font=font(34))
    y = lines(d, w * 0.10, h * 0.20, w * 0.80, h, 3)
    y = lines(d, w * 0.10, y + h * 0.02, w * 0.80, h, 7)
    y = lines(d, w * 0.10, y + h * 0.02, w * 0.80, h, 5)
    d.rounded_rectangle([w * 0.10, y + h * 0.05, w * 0.36, y + h * 0.075],
                        radius=10, fill=(206, 212, 228))
    return img

def table(w=1700, h=2300):
    img = paper(w, h)
    d = ImageDraw.Draw(img)
    d.text((w * 0.10, h * 0.08), "Stock count", fill=(28, 32, 44), font=font(72, True))
    top, rows, rh = h * 0.18, 13, h * 0.045
    cols = [0.10, 0.44, 0.62, 0.78, 0.90]
    d.rectangle([w * 0.10, top, w * 0.90, top + rh], fill=(124, 92, 255))
    for i in range(rows):
        y = top + rh * (i + 1)
        if i % 2 == 0:
            d.rectangle([w * 0.10, y, w * 0.90, y + rh], fill=(243, 243, 249))
        d.line([(w * 0.10, y + rh), (w * 0.90, y + rh)], fill=(222, 224, 234), width=2)
        for c in cols[:-1]:
            wide = random.uniform(0.08, 0.22) if c == 0.10 else random.uniform(0.05, 0.11)
            d.rounded_rectangle([w * (c + 0.015), y + rh * 0.34, w * (c + 0.015 + wide), y + rh * 0.62],
                                radius=6, fill=(110, 118, 140))
    for c in cols[1:]:
        d.line([(w * c, top), (w * c, top + rh * (rows + 1))], fill=(222, 224, 234), width=2)
    return img

def chart(w=1700, h=2300):
    img = paper(w, h)
    d = ImageDraw.Draw(img)
    d.text((w * 0.10, h * 0.08), "Hours per week", fill=(28, 32, 44), font=font(72, True))
    base, left, right = h * 0.58, w * 0.14, w * 0.88
    d.line([(left, base), (right, base)], fill=(150, 156, 176), width=4)
    d.line([(left, h * 0.20), (left, base)], fill=(150, 156, 176), width=4)
    bars = [0.42, 0.68, 0.55, 0.84, 0.47, 0.73, 0.62]
    bw = (right - left) / (len(bars) * 1.6)
    for i, value in enumerate(bars):
        x = left + bw * 0.6 + i * bw * 1.6
        top_y = base - (base - h * 0.22) * value
        d.rounded_rectangle([x, top_y, x + bw, base], radius=10,
                            fill=(124, 92, 255) if i != 3 else (82, 56, 210))
    lines(d, w * 0.14, h * 0.66, w * 0.74, h, 8)
    return img

for name, maker in (("photo-forest", forest), ("photo-city", city), ("photo-desert", desert),
                    ("scan-letter", letter), ("scan-table", table), ("scan-chart", chart)):
    im = maker()
    im.save(f"{OUT}/{name}.jpg", quality=90)
    print(name, im.size)
