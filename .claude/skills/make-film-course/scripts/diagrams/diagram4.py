"""'put a pin in it' taken apart, and how long each phrase waits; transparent background, neutral grey free text, meaning colours in chips.
python -X utf8 diagram4.py  ->  images/pin_parts.png (1200 wide)"""
import os
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
S = 2
W, H = 1200, 610
NEUTRAL_TEXT = (124, 124, 124)
NEUTRAL_LINE = (138, 138, 138)
WHITE = (255, 255, 255)
GREY, GREYBG = (82, 82, 91), (244, 244, 245)
BLUE, BLUEBG = (37, 99, 235), (219, 234, 254)
ORANGE, ORANGEBG = (217, 119, 6), (254, 243, 199)
PURPLE, PURPLEBG = (126, 34, 206), (243, 232, 255)
import sys
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
from fonts import FB, FP  # noqa: E402


def font(size, bold=False):
    return ImageFont.truetype(FB if bold else FP, size * S)


im = Image.new("RGBA", (W * S, H * S), (0, 0, 0, 0))
d = ImageDraw.Draw(im)


def chip(x0, x1, cy, text, fg, bg, size=32):
    d.rounded_rectangle([x0 * S, (cy - 32) * S, x1 * S, (cy + 32) * S], radius=18 * S, fill=bg, outline=fg, width=3 * S)
    d.text(((x0 + x1) / 2 * S, cy * S), text, font=font(size, True), fill=fg, anchor="mm")


def note(cx, y, text):
    d.text((cx * S, y * S), text, font=font(22), fill=NEUTRAL_TEXT, anchor="ma")


# ---- row 1: the phrase taken apart
d.text((30 * S, 22 * S), "Take it apart", font=font(26, True), fill=NEUTRAL_TEXT, anchor="la")
cy = 110
chip(30, 190, cy, "put", BLUE, BLUEBG); note(110, cy + 42, "place")
d.text((208 * S, cy * S), "+", font=font(34, True), fill=NEUTRAL_LINE, anchor="mm")
chip(226, 436, cy, "a pin", BLUE, BLUEBG); note(331, cy + 42, "a marker")
d.text((454 * S, cy * S), "+", font=font(34, True), fill=NEUTRAL_LINE, anchor="mm")
chip(472, 672, cy, "in it", BLUE, BLUEBG); note(572, cy + 42, "in this point")
d.text((702 * S, cy * S), "=", font=font(40, True), fill=NEUTRAL_LINE, anchor="mm")
d.rounded_rectangle([730 * S, (cy - 44) * S, 1170 * S, (cy + 44) * S], radius=20 * S, fill=WHITE, outline=BLUE, width=3 * S)
d.text((950 * S, (cy - 14) * S), "mark the point,", font=font(28), fill=(31, 29, 26), anchor="mm")
d.text((950 * S, (cy + 18) * S), "come back soon", font=font(28), fill=(31, 29, 26), anchor="mm")

# ---- row 2: how long does it wait?
d.text((30 * S, 262 * S), "How long does it wait?", font=font(26, True), fill=NEUTRAL_TEXT, anchor="la")
x_start = 330
rows = [
    ("put a pin in it", BLUE, BLUEBG, 150, "back later today or tomorrow", "return"),
    ("shelve", ORANGE, ORANGEBG, 420, "no date, maybe a long time", "open"),
    ("drop", PURPLE, PURPLEBG, 280, "never", "stop"),
]
y = 340
for name, fg, bg, length, caption, kind in rows:
    chip(30, 300, y, name, fg, bg, 28)
    x1 = x_start + length
    d.rounded_rectangle([x_start * S, (y - 14) * S, x1 * S, (y + 14) * S], radius=14 * S, fill=bg, outline=fg, width=3 * S)
    if kind == "return":
        # an arrow under the bar that goes back to the start
        yy = y + 30
        d.line([(x1 - 4) * S, yy * S, (x_start + 8) * S, yy * S], fill=NEUTRAL_LINE, width=4 * S)
        d.line([(x_start + 8) * S, yy * S, (x_start + 24) * S, (yy - 9) * S], fill=NEUTRAL_LINE, width=4 * S)
        d.line([(x_start + 8) * S, yy * S, (x_start + 24) * S, (yy + 9) * S], fill=NEUTRAL_LINE, width=4 * S)
        d.text(((x1 + 24) * S, y * S), caption, font=font(24), fill=NEUTRAL_TEXT, anchor="lm")
    elif kind == "open":
        for k in range(3):
            xx = x1 + 22 + k * 22
            d.ellipse([(xx - 5) * S, (y - 5) * S, (xx + 5) * S, (y + 5) * S], fill=NEUTRAL_LINE)
        d.text(((x1 + 90) * S, y * S), caption, font=font(24), fill=NEUTRAL_TEXT, anchor="lm")
    else:
        d.line([(x1 + 18) * S, (y - 20) * S, (x1 + 58) * S, (y + 20) * S], fill=NEUTRAL_LINE, width=5 * S)
        d.line([(x1 + 18) * S, (y + 20) * S, (x1 + 58) * S, (y - 20) * S], fill=NEUTRAL_LINE, width=5 * S)
        d.text(((x1 + 90) * S, y * S), caption, font=font(24), fill=NEUTRAL_TEXT, anchor="lm")
    y += 110

out = im.resize((W, H), Image.LANCZOS)
os.makedirs(os.path.join(HERE, "images"), exist_ok=True)
out.save(os.path.join(HERE, "images", "pin_parts.png"))
bg = Image.new("RGBA", (W, H), (251, 248, 241, 255))
bg.alpha_composite(out)
bg.convert("RGB").save(os.path.join(HERE, "pin_parts_preview.png"))
print("ok")
