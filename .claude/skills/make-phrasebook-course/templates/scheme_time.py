"""Scheme of topic 1: which greeting at which time, by code (transparent, neutral grey text, meaning colours in chips). python -X utf8 scheme_time.py -> images/sch_time.png"""
import math, os, sys
from PIL import Image, ImageDraw, ImageFont
sys.path.insert(0, os.environ["COURSE_TOOLS"])
from fonts import FB, FP  # noqa: E402

S, W, H = 2, 1200, 430
NEUTRAL = (124, 124, 124)
GREEN, GREENBG = (22, 128, 61), (220, 252, 231)
BLUE, BLUEBG = (37, 99, 235), (219, 234, 254)
ORANGE, ORANGEBG = (217, 119, 6), (254, 243, 199)
im = Image.new("RGBA", (W * S, H * S), (0, 0, 0, 0))
d = ImageDraw.Draw(im)
f = lambda n, b=False: ImageFont.truetype(FB if b else FP, n * S)


def text(x, y, t, size=24, bold=False, anchor="ma"):
    d.text((x * S, y * S), t, font=f(size, bold), fill=NEUTRAL, anchor=anchor)


def chip(x0, x1, cy, label, fg, bg, h=64):
    d.rounded_rectangle([x0 * S, (cy - h / 2) * S, x1 * S, (cy + h / 2) * S], radius=18 * S, fill=bg, outline=fg, width=3 * S)
    d.text(((x0 + x1) / 2 * S, cy * S), label, font=f(34, True), fill=fg, anchor="mm")


text(600, 14, "Какое слово, когда", 28, True)
# time axis 06:00 .. 24:00 on x 80..1120
x0, x1 = 80, 1120
def X(h): return x0 + (h - 6) / 18 * (x1 - x0)
y = 190
d.line([x0 * S, y * S, x1 * S, y * S], fill=(138, 138, 138), width=4 * S)
for h in (6, 12, 18, 24):
    d.line([X(h) * S, (y - 9) * S, X(h) * S, (y + 9) * S], fill=(138, 138, 138), width=4 * S)
    text(X(h), y + 16, "%02d:00" % (h % 24), 22)
chip(X(6) + 6, X(18) - 6, 110, "Bonjour", GREEN, GREENBG)
chip(X(18) + 6, X(24) - 6, 110, "Bonsoir", BLUE, BLUEBG)
text((X(6) + X(18)) / 2, 148, "с утра до вечера", 22)
text((X(18) + X(24)) / 2, 148, "вечером (граница примерная)", 22)
chip(x0 + 6, x1 - 6, 320, "Salut", ORANGE, ORANGEBG)
text(600, 360, "в любое время, но только своим: друзьям, родным, ровесникам", 24)
text(600, 392, "Au revoir и À bientôt подходят в любое время", 22)
im.resize((W, H), Image.LANCZOS).save("images/sch_time.png")
print("ok")
