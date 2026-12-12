"""measure.py: height of the theory of each topic (px, window 832 wide) from app/build/screenshots/measure.json and .png"""
import json, os
from PIL import Image
shots = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "app", "build", "screenshots")
j = json.load(open(os.path.join(shots, "measure.json")))
im = Image.open(os.path.join(shots, "measure.png")).convert("RGB")
bg = im.getpixel((5, im.height - 1))
px = im.load()
last = im.height - 1
while last > 0 and all(px[x, last] == bg for x in range(0, im.width, 8)):
    last -= 1
tops = [t for t in j["exercises"] if t > 0] + [last + 24 + 30]
for i, (title, ts) in enumerate(j["titles"].items()):
    start = ts[1]
    end = tops[i + 1] - 24 - 28   # minus the gap and the padding of the card
    print(f"{end - start:5.0f} px  {title}")
