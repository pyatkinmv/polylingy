"""The path of a court case, drawn by code: transparent background, free-standing text neutral grey, meaning colours in chips.
python -X utf8 diagram.py  ->  images/case.png (1200 wide)"""
import os
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
S = 2
W, H = 1200, 440
NEUTRAL_TEXT = (124, 124, 124)
NEUTRAL_LINE = (138, 138, 138)
WHITE = (255, 255, 255)
BLUE, BLUEBG = (37, 99, 235), (219, 234, 254)
ORANGE, ORANGEBG = (217, 119, 6), (254, 243, 199)
GREEN, GREENBG = (22, 128, 61), (220, 252, 231)
PURPLE, PURPLEBG = (126, 34, 206), (243, 232, 255)
GREY, GREYBG = (82, 82, 91), (244, 244, 245)

import sys
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
from fonts import FB, FP  # noqa: E402


def font(size, bold=False):
    return ImageFont.truetype(FB if bold else FP, size * S)


im = Image.new("RGBA", (W * S, H * S), (0, 0, 0, 0))
d = ImageDraw.Draw(im)


def chip(cx, cy, text, fg, bg):
    f = font(34, True)
    w = d.textlength(text, font=f) / S
    x0, y0, x1, y1 = cx - w / 2 - 22, cy - 34, cx + w / 2 + 22, cy + 34
    d.rounded_rectangle([x0 * S, y0 * S, x1 * S, y1 * S], radius=18 * S, fill=bg, outline=fg, width=3 * S)
    d.text((cx * S, cy * S), text, font=f, fill=fg, anchor="mm")
    return x0, y0, x1, y1


def caption(cx, y, text):
    d.text((cx * S, y * S), text, font=font(22), fill=NEUTRAL_TEXT, anchor="ma")


def arrow(x0, y0, x1, y1):
    d.line([x0 * S, y0 * S, x1 * S, y1 * S], fill=NEUTRAL_LINE, width=4 * S)
    import math
    a = math.atan2(y1 - y0, x1 - x0)
    for s in (-1, 1):
        ax = x1 - 18 * math.cos(a + s * 0.45)
        ay = y1 - 18 * math.sin(a + s * 0.45)
        d.line([x1 * S, y1 * S, ax * S, ay * S], fill=NEUTRAL_LINE, width=4 * S)


ind = chip(150, 220, "indict", BLUE, BLUEBG)
tri = chip(450, 220, "the trial", GREY, GREYBG)
con = chip(790, 110, "convict", ORANGE, ORANGEBG)
acq = chip(790, 330, "acquit", GREEN, GREENBG)
sen = chip(1070, 110, "sentence", PURPLE, PURPLEBG)

caption(150, 262, "formally accused")
caption(450, 262, "the case is heard")
caption(790, 152, "found guilty")
caption(790, 372, "found not guilty")
caption(1070, 152, "the judge decides")
caption(1070, 180, "the punishment")

arrow(ind[2] + 10, 220, tri[0] - 12, 220)
arrow(tri[2] + 10, 205, con[0] - 12, 118)
arrow(tri[2] + 10, 235, acq[0] - 12, 322)
arrow(con[2] + 10, 110, sen[0] - 12, 110)

out = im.resize((W, H), Image.LANCZOS)
os.makedirs(os.path.join(HERE, "images"), exist_ok=True)
out.save(os.path.join(HERE, "images", "case.png"))
bg = Image.new("RGBA", (W, H), (251, 248, 241, 255))
bg.alpha_composite(out)
bg.convert("RGB").save(os.path.join(HERE, "case_preview.png"))
print("ok")
