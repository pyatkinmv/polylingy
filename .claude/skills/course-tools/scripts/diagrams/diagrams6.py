"""Schemes of the remaining topics, drawn by code: transparent background, neutral grey free text, meaning colours in chips and cards.
python -X utf8 diagrams6.py  ->  images/ladder.png about.png scot.png reunion.png scale.png hub.png (1200 wide) and a preview of each"""
import math
import os
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
S = 2
W = 1200
NT = (124, 124, 124)       # neutral text
NL = (138, 138, 138)       # neutral line
WHITE = (255, 255, 255)
INK = (31, 29, 26)
BLUE, BLUEBG = (37, 99, 235), (219, 234, 254)
GREEN, GREENBG = (22, 128, 61), (220, 252, 231)
ORANGE, ORANGEBG = (217, 119, 6), (254, 243, 199)
PURPLE, PURPLEBG = (126, 34, 206), (243, 232, 255)
GREY, GREYBG = (82, 82, 91), (244, 244, 245)
import sys
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), ".."))
from fonts import FB, FP  # noqa: E402


def font(size, bold=False):
    return ImageFont.truetype(FB if bold else FP, size * S)


class Canvas:
    def __init__(self, name, h):
        self.name, self.h = name, h
        self.im = Image.new("RGBA", (W * S, h * S), (0, 0, 0, 0))
        self.d = ImageDraw.Draw(self.im)

    def p(self, x, y):
        return (x * S, y * S)

    def card(self, x0, y0, x1, y1, fg, fill=WHITE, width=3, r=22):
        self.d.rounded_rectangle([self.p(x0, y0), self.p(x1, y1)], radius=r * S, fill=fill, outline=fg, width=width * S)

    def chip(self, cx, cy, text, fg, bg, size=30, w=None, h=56):
        f = font(size, True)
        tw = self.d.textlength(text, font=f) / S
        w = w or tw + 44
        self.card(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2, fg, bg, 3, 16)
        self.d.text(self.p(cx, cy), text, font=f, fill=fg, anchor="mm")

    def text(self, x, y, t, size=24, bold=False, color=NT, anchor="mm"):
        self.d.text(self.p(x, y), t, font=font(size, bold), fill=color, anchor=anchor)

    def arrow(self, x0, y0, x1, y1, width=4):
        self.d.line([self.p(x0, y0), self.p(x1, y1)], fill=NL, width=width * S)
        a = math.atan2(y1 - y0, x1 - x0)
        for s in (-1, 1):
            ax, ay = x1 - 18 * math.cos(a + s * 0.45), y1 - 18 * math.sin(a + s * 0.45)
            self.d.line([self.p(x1, y1), self.p(ax, ay)], fill=NL, width=width * S)

    def save(self):
        out = self.im.resize((W, self.h), Image.LANCZOS)
        os.makedirs(os.path.join(HERE, "images"), exist_ok=True)
        out.save(os.path.join(HERE, "images", self.name + ".png"))
        bg = Image.new("RGBA", (W, self.h), (251, 248, 241, 255))
        bg.alpha_composite(out)
        bg.convert("RGB").save(os.path.join(HERE, self.name + "_preview.png"))


# ---------------------------------------------------------------- T4: from formal to informal
c = Canvas("ladder", 330)
c.text(30, 24, "formal, legal", 27, True, anchor="lm")
c.text(1170, 24, "informal", 27, True, anchor="rm")
c.arrow(210, 24, 990, 24)
cols = [("defraud", BLUE, BLUEBG, ("defraud investors", "of millions"), "a crime about money"),
        ("deceive", GREEN, GREENBG, ("deceive the public", "about the risks"), "a false belief"),
        ("dupe", ORANGE, ORANGEBG, ("duped into", "signing"), "looks foolish"),
        ("con", PURPLE, PURPLEBG, ("conned him out of", "his savings"), "a trick for money")]
for i, (name, fg, bg, ex, note) in enumerate(cols):
    x0 = 30 + i * 288
    c.card(x0, 56, x0 + 270, 310, fg)
    c.chip(x0 + 135, 100, name, fg, bg, 36, 190)
    c.text(x0 + 135, 164, ex[0], 27, False, INK)
    c.text(x0 + 135, 198, ex[1], 27, False, INK)
    c.text(x0 + 135, 262, note, 24, False, NT)
c.save()

# ---------------------------------------------------------------- T5: what each word is about
c = Canvas("about", 330)
cols = [("genuine", BLUE, BLUEBG, "the thing: is it real?", ["leather", "a Picasso", "a mistake"]),
        ("sincere", GREEN, GREENBG, "the feeling: is it honest?", ["thanks", "condolences", "regret"]),
        ("earnest", ORANGE, ORANGEBG, "the manner: is it serious?", ["a young man", "a student", "a look"])]
for i, (name, fg, bg, q, ex) in enumerate(cols):
    x0 = 30 + i * 388
    c.card(x0, 20, x0 + 370, 310, fg)
    c.chip(x0 + 185, 66, name, fg, bg, 36, 210)
    c.text(x0 + 185, 136, q, 28, True, INK)
    for k, e in enumerate(ex):
        c.chip(x0 + 185, 196 + k * 40, e, fg, WHITE, 24, 230, 34)
c.save()

# ---------------------------------------------------------------- T7: scot-free taken apart
c = Canvas("scot", 215)
c.text(30, 22, "Take it apart", 28, True, anchor="lm")
cy = 110
c.chip(150, cy, "scot", ORANGE, ORANGEBG, 34, 220)
c.text(150, cy + 54, "an old word for a tax", 25)
c.text(290, cy, "+", 34, True, NL)
c.chip(430, cy, "free", ORANGE, ORANGEBG, 34, 220)
c.text(430, cy + 54, "without", 25)
c.text(570, cy, "=", 40, True, NL)
c.card(620, cy - 44, 1170, cy + 44, ORANGE)
c.text(895, cy - 14, "free of any payment:", 28, False, INK)
c.text(895, cy + 18, "no punishment at all", 28, True, INK)
c.save()

# ---------------------------------------------------------------- T9: what comes back
c = Canvas("reunion", 340)
cards = [("put the band back together", BLUE, BLUEBG, "the same team again"),
         ("reunite", GREEN, GREENBG, "people meet again"),
         ("reboot", ORANGE, ORANGEBG, "start again from zero"),
         ("revive", PURPLE, PURPLEBG, "bring back to life")]
for i, (name, fg, bg, note) in enumerate(cards):
    x0 = 30 + i * 288
    c.card(x0, 20, x0 + 270, 320, fg)
    cx = x0 + 135
    if i == 0:      # four circles in a row: a team
        for k in range(4):
            c.d.ellipse([c.p(cx - 90 + k * 52, 100), c.p(cx - 56 + k * 52, 134)], fill=bg, outline=fg, width=3 * S)
    elif i == 1:    # two circles coming together
        c.d.ellipse([c.p(cx - 80, 100), c.p(cx - 44, 136)], fill=bg, outline=fg, width=3 * S)
        c.d.ellipse([c.p(cx + 44, 100), c.p(cx + 80, 136)], fill=bg, outline=fg, width=3 * S)
        c.arrow(cx - 36, 118, cx - 6, 118, 4)
        c.arrow(cx + 36, 118, cx + 6, 118, 4)
    elif i == 2:    # circular arrow
        c.d.arc([c.p(cx - 34, 84), c.p(cx + 34, 152)], 40, 330, fill=fg, width=7 * S)
        c.d.line([c.p(cx + 26, 94), c.p(cx + 40, 90)], fill=fg, width=7 * S)
        c.d.line([c.p(cx + 26, 94), c.p(cx + 28, 108)], fill=fg, width=7 * S)
    else:           # a pulse line
        pts = [(cx - 80, 120), (cx - 40, 120), (cx - 24, 92), (cx, 146), (cx + 22, 100), (cx + 38, 120), (cx + 80, 120)]
        c.d.line([c.p(x, y) for x, y in pts], fill=fg, width=6 * S, joint="curve")
    c.chip(cx, 200, "band back together" if i == 0 else name, fg, bg, 25 if i == 0 else 32, 258, 56)
    c.text(cx, 262, note, 26, False, INK)
c.save()

# ---------------------------------------------------------------- T10: how strong
c = Canvas("scale", 262)
c.text(30, 24, "mild", 27, True, anchor="lm")
c.text(1170, 24, "strong, rude", 27, True, anchor="rm")
c.d.rounded_rectangle([c.p(30, 50), c.p(1170, 70)], radius=10 * S, fill=(236, 233, 226), outline=NL, width=3 * S)
for k in range(60):
    t = k / 59
    col = (int(220 + 0 * t), int(240 - 110 * t), int(200 - 150 * t))
    c.d.rectangle([c.p(40 + k * 18.8, 56), c.p(40 + k * 18.8 + 18.8, 64)], fill=col)
marks = [("kook", GREEN, GREENBG, 200, "an odd, harmless person"),
         ("crank", ORANGE, ORANGEBG, 600, "keeps pushing one odd idea"),
         ("batshit", PURPLE, PURPLEBG, 1000, "completely crazy (rude)")]
for name, fg, bg, x, note in marks:
    c.d.line([c.p(x, 70), c.p(x, 112)], fill=NL, width=3 * S)
    c.chip(x, 140, name, fg, bg, 34, 200)
    c.text(x, 200, note, 26, False, INK)
c.text(200, 234, "noun", 24, False, NT)
c.text(600, 234, "noun", 24, False, NT)
c.text(1000, 234, "adjective", 24, False, NT)
c.save()

# ---------------------------------------------------------------- T13: ain't stands for ...
c = Canvas("hub", 360)
c.card(30, 20, 400, 340, BLUE, WHITE)
c.chip(215, 120, "ain't", BLUE, BLUEBG, 44, 200, 80)
c.text(215, 200, "casual, not standard", 27, False, INK)
c.text(215, 240, "speech, songs, films", 25, False, NT)
rows = [("am not", "I ain't ready."), ("isn't", "He ain't here."), ("aren't", "They ain't coming."), ("haven't", "We ain't got time."), ("hasn't", "He ain't seen it.")]
for i, (std, ex) in enumerate(rows):
    y = 60 + i * 60
    c.arrow(410, 180, 520, y, 3)
    c.chip(640, y, std, GREEN, GREENBG, 28, 220, 48)
    c.text(780, y, ex, 27, False, INK, anchor="lm")
c.save()
print("ok")
