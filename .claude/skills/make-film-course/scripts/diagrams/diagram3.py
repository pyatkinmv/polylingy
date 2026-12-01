"""One question, four kinds of answer, drawn by code: transparent background, neutral grey free text, meaning colours in chips.
python -X utf8 diagram3.py  ->  images/guarded.png (1200 wide)"""
import os
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
S = 2
W, H = 1200, 624
NEUTRAL_TEXT = (124, 124, 124)
WHITE = (255, 255, 255)
INK = (31, 29, 26)
GREY, GREYBG = (82, 82, 91), (244, 244, 245)
GREEN, GREENBG = (22, 128, 61), (220, 252, 231)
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

# the question
d.rounded_rectangle([30 * S, 24 * S, 1170 * S, 100 * S], radius=22 * S, fill=GREYBG, outline=GREY, width=3 * S)
d.text((60 * S, 62 * S), "Where were you last night?", font=font(34, True), fill=GREY, anchor="lm")

rows = [
    ("guarded", GREEN, GREENBG, "I was out. I'd rather not say more.", "says a little, holds the rest back"),
    ("cryptic", PURPLE, PURPLEBG, "Where the sun sets, twice.", "has a meaning you must decode"),
    ("evasive", ORANGE, ORANGEBG, "Nice weather today, isn't it?", "dodges the question"),
    ("vague", BLUE, BLUEBG, "Oh, somewhere in town.", "answers, but without detail"),
]
y = 128
for name, fg, bg, reply, note in rows:
    cy = y + 50
    d.rounded_rectangle([30 * S, (cy - 34) * S, 250 * S, (cy + 34) * S], radius=18 * S, fill=bg, outline=fg, width=3 * S)
    d.text((140 * S, cy * S), name, font=font(30, True), fill=fg, anchor="mm")
    d.line([258 * S, cy * S, 296 * S, cy * S], fill=(138, 138, 138), width=4 * S)
    d.rounded_rectangle([300 * S, (cy - 34) * S, 1170 * S, (cy + 34) * S], radius=18 * S, fill=WHITE, outline=fg, width=2 * S)
    d.text((326 * S, cy * S), reply, font=font(28), fill=INK, anchor="lm")
    d.text((326 * S, (cy + 54) * S), note, font=font(22), fill=NEUTRAL_TEXT, anchor="lm")
    y += 118

out = im.resize((W, H), Image.LANCZOS)
os.makedirs(os.path.join(HERE, "images"), exist_ok=True)
out.save(os.path.join(HERE, "images", "guarded.png"))
bg = Image.new("RGBA", (W, H), (251, 248, 241, 255))
bg.alpha_composite(out)
bg.convert("RGB").save(os.path.join(HERE, "guarded_preview.png"))
print("ok")
