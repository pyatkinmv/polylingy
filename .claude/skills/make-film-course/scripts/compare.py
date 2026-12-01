"""compare.py: shots/before/NN.png and shots/after/NN.png side by side (before on the left) -> shots/compare/NN.png"""
import sys, os
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from fonts import FB, FP  # noqa: E402
import os
from PIL import Image, ImageDraw, ImageFont

HERE = os.path.dirname(os.path.abspath(__file__))
b, a, o = (os.path.join(HERE, "shots", x) for x in ("before", "after", "compare"))
os.makedirs(o, exist_ok=True)
font = ImageFont.truetype(FB, 30)
for n in sorted(os.listdir(b)):
    if not os.path.exists(os.path.join(a, n)):
        continue
    ib, ia = Image.open(os.path.join(b, n)), Image.open(os.path.join(a, n))
    h = max(ib.height, ia.height) + 56
    out = Image.new("RGB", (ib.width + ia.width + 40, h), (255, 255, 255))
    d = ImageDraw.Draw(out)
    d.text((ib.width // 2, 12), "BEFORE", font=font, fill=(150, 60, 60), anchor="ma")
    d.text((ib.width + 40 + ia.width // 2, 12), "AFTER", font=font, fill=(22, 128, 61), anchor="ma")
    out.paste(ib, (0, 56))
    out.paste(ia, (ib.width + 40, 56))
    d.line([ib.width + 20, 56, ib.width + 20, h], fill=(200, 200, 200), width=3)
    out.save(os.path.join(o, n))
    print(n, out.size)
