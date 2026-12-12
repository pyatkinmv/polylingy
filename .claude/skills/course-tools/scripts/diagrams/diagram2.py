"""One sentence told three ways, drawn by code: transparent background, neutral grey free text, meaning colours in chips.
python -X utf8 diagram2.py  ->  images/verbatim.png (1200 wide)"""
import os
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
S = 2
W, H = 1200, 560
NEUTRAL_TEXT = (124, 124, 124)
WHITE = (255, 255, 255)
INK = (31, 29, 26)
GREY, GREYBG = (82, 82, 91), (244, 244, 245)
GREEN, GREENBG = (22, 128, 61), (220, 252, 231)
BLUE, BLUEBG = (37, 99, 235), (219, 234, 254)
ORANGE, ORANGEBG = (217, 119, 6), (254, 243, 199)
import sys
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
from fonts import FB, FP  # noqa: E402


def font(size, bold=False):
    return ImageFont.truetype(FB if bold else FP, size * S)


im = Image.new("RGBA", (W * S, H * S), (0, 0, 0, 0))
d = ImageDraw.Draw(im)

rows = [
    ("the original", GREY, GREYBG, "The meeting is moved to Friday because the manager is ill.", "what was said"),
    ("verbatim", GREEN, GREENBG, "The meeting is moved to Friday because the manager is ill.", "the same words"),
    ("paraphrase", BLUE, BLUEBG, "Because the manager is sick, they changed the meeting to Friday.", "your own words, the same meaning"),
    ("summary", ORANGE, ORANGEBG, "The meeting is now on Friday.", "shorter: only the main point"),
]
y = 30
for name, fg, bg, text, note in rows:
    cy = y + 50
    f = font(30, True)
    d.rounded_rectangle([30 * S, (cy - 34) * S, 270 * S, (cy + 34) * S], radius=18 * S, fill=bg, outline=fg, width=3 * S)
    d.text((150 * S, cy * S), name, font=f, fill=fg, anchor="mm")
    d.rounded_rectangle([300 * S, (cy - 34) * S, 1170 * S, (cy + 34) * S], radius=18 * S, fill=WHITE, outline=fg, width=2 * S)
    d.text((324 * S, cy * S), text, font=font(26), fill=INK, anchor="lm")
    d.text((324 * S, (cy + 52) * S), note, font=font(21), fill=NEUTRAL_TEXT, anchor="lm")
    y += 132

out = im.resize((W, H), Image.LANCZOS)
os.makedirs(os.path.join(HERE, "images"), exist_ok=True)
out.save(os.path.join(HERE, "images", "verbatim.png"))
bg = Image.new("RGBA", (W, H), (251, 248, 241, 255))
bg.alpha_composite(out)
bg.convert("RGB").save(os.path.join(HERE, "verbatim_preview.png"))
print("ok")
