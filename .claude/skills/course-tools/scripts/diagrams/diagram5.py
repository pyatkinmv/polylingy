"""The three movements, drawn by code: transparent background, neutral grey free text, meaning colours in chips and cards.
python -X utf8 diagram5.py  ->  images/motion.png (1200 wide)"""
import math
import os
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
S = 2
W, H = 1200, 400
NEUTRAL_TEXT = (124, 124, 124)
WHITE = (255, 255, 255)
ORANGE, ORANGEBG = (217, 119, 6), (254, 243, 199)
GREEN, GREENBG = (22, 128, 61), (220, 252, 231)
BLUE, BLUEBG = (37, 99, 235), (219, 234, 254)
import sys
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
from fonts import FB, FP  # noqa: E402


def font(size, bold=False):
    return ImageFont.truetype(FB if bold else FP, size * S)


im = Image.new("RGBA", (W * S, H * S), (0, 0, 0, 0))
d = ImageDraw.Draw(im)


def p(x, y):
    return (x * S, y * S)


def arrowhead(x, y, angle, color, size=20, width=6):
    for s in (-1, 1):
        a = angle + math.pi + s * 0.5
        d.line([p(x, y), p(x + size * math.cos(a), y + size * math.sin(a))], fill=color, width=width * S)


def card(x0, name, fg, bg, caption, sub):
    d.rounded_rectangle([p(x0, 20), p(x0 + 360, 380)], radius=24 * S, fill=WHITE, outline=fg, width=3 * S)
    d.rounded_rectangle([p(x0 + 110, 40), p(x0 + 250, 92)], radius=16 * S, fill=bg, outline=fg, width=3 * S)
    d.text(p(x0 + 180, 66), name, font=font(30, True), fill=fg, anchor="mm")
    d.text(p(x0 + 180, 310), caption, font=font(28, True), fill=(31, 29, 26), anchor="mm")
    d.text(p(x0 + 180, 346), sub, font=font(21), fill=NEUTRAL_TEXT, anchor="mm")


# stir: round and round
x0 = 30
card(x0, "stir", ORANGE, ORANGEBG, "round and round", "a spoon in a mixture")
cx, cy, r = x0 + 180, 195, 62
d.arc([p(cx - r, cy - r), p(cx + r, cy + r)], 40, 330, fill=ORANGE, width=8 * S)
ang = math.radians(330)
ex_, ey_ = cx + r * math.cos(ang), cy + r * math.sin(ang)
arrowhead(ex_, ey_, ang + math.pi / 2 + 0.2, ORANGE)
d.ellipse([p(cx - 6, cy - 6), p(cx + 6, cy + 6)], fill=ORANGE)

# whisk: quick and light
x0 = 420
card(x0, "whisk", GREEN, GREENBG, "quick and light", "a whisk or a fork, adds air")
pts = []
n = 7
for i in range(n + 1):
    xx = x0 + 70 + i * (220 / n)
    yy = 150 + (50 if i % 2 else -10)
    pts.append(p(xx, yy))
d.line(pts, fill=GREEN, width=7 * S, joint="curve")
arrowhead(x0 + 290, 150 + 50, 0.0, GREEN, size=18, width=6)
for k in range(5):
    d.ellipse([p(x0 + 95 + k * 40, 235 + (k % 2) * 14), p(x0 + 111 + k * 40, 251 + (k % 2) * 14)], outline=GREEN, width=3 * S)

# beat: hard and fast
x0 = 810
card(x0, "beat", BLUE, BLUEBG, "hard and fast", "strokes that hit")
for k, xx in enumerate((x0 + 100, x0 + 180, x0 + 260)):
    d.line([p(xx, 125), p(xx, 215)], fill=BLUE, width=10 * S)
    arrowhead(xx, 223, math.pi / 2, BLUE, size=26, width=9)
d.line([p(x0 + 70, 252), p(x0 + 290, 252)], fill=(138, 138, 138), width=5 * S)

out = im.resize((W, H), Image.LANCZOS)
os.makedirs(os.path.join(HERE, "images"), exist_ok=True)
out.save(os.path.join(HERE, "images", "motion.png"))
bg = Image.new("RGBA", (W, H), (251, 248, 241, 255))
bg.alpha_composite(out)
bg.convert("RGB").save(os.path.join(HERE, "motion_preview.png"))
print("ok")
