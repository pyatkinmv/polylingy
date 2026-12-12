"""Scheme of topic 2: tu or vous. python -X utf8 scheme_tuvous.py -> images/sch_tuvous.png"""
import os, sys
from PIL import Image, ImageDraw, ImageFont
sys.path.insert(0, os.environ["COURSE_TOOLS"])
from fonts import FB, FP  # noqa: E402

S, W, H = 2, 1200, 505
NEUTRAL = (124, 124, 124)
GREEN, GREENBG = (22, 128, 61), (220, 252, 231)
BLUE, BLUEBG = (37, 99, 235), (219, 234, 254)
im = Image.new("RGBA", (W * S, H * S), (0, 0, 0, 0)); d = ImageDraw.Draw(im)
f = lambda n, b=False: ImageFont.truetype(FB if b else FP, n * S)
def text(x, y, t, size=24, bold=False): d.text((x * S, y * S), t, font=f(size, bold), fill=NEUTRAL, anchor="ma")
def box(x0, x1, y0, y1, fg, bg): d.rounded_rectangle([x0 * S, y0 * S, x1 * S, y1 * S], radius=22 * S, fill=bg, outline=fg, width=3 * S)
text(600, 12, "Как обратиться: на «ты» или на «вы»", 28, True)
box(40, 580, 70, 440, GREEN, GREENBG); box(620, 1160, 70, 440, BLUE, BLUEBG)
d.text((310 * S, 112 * S), "TU", font=f(44, True), fill=GREEN, anchor="mm"); d.text((890 * S, 112 * S), "VOUS", font=f(44, True), fill=BLUE, anchor="mm")
text(310, 150, "«ты»: свои", 24); text(890, 150, "«вы»: чужие и старшие", 24)
for i, t in enumerate(["друзья, родные", "дети, ровесники", "близкие коллеги", "Ça va ?  Et toi ?"]):
    text(310, 205 + i * 52, t, 28 if i < 3 else 30, i == 3)
for i, t in enumerate(["незнакомые, продавцы", "старшие, начальство", "люди, с кем вы впервые", "Comment allez-vous ?  Et vous ?"]):
    text(890, 205 + i * 52, t, 28 if i < 3 else 30, i == 3)
text(600, 458, "Сомневаетесь — говорите «вы»: так не ошибётесь", 22)
im.resize((W, H), Image.LANCZOS).save("images/sch_tuvous.png"); print("ok")
