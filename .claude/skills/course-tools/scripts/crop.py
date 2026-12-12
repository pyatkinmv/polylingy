"""crop.py <name> <outdir>: cuts app/build/screenshots/<name>.png into one picture per exercise, using <name>.json."""
import json
import os
import sys
from PIL import Image

name, out = sys.argv[1], sys.argv[2]
shots = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "app", "build", "screenshots")
im = Image.open(os.path.join(shots, name + ".png")).convert("RGB")
tops = [t for t in json.load(open(os.path.join(shots, name + ".json")))["exercises"] if t > 0]
os.makedirs(out, exist_ok=True)
for i, t in enumerate(tops):
    y0 = max(0, int(t) - 24)
    y1 = int(tops[i + 1]) - 24 if i + 1 < len(tops) else im.height
    crop = im.crop((0, y0, im.width, min(y1, im.height)))
    # trim the empty cream at the bottom
    bg = crop.getpixel((5, crop.height - 1))
    px = crop.load()
    last = crop.height - 1
    while last > 0 and all(px[x, last] == bg for x in range(0, crop.width, 8)):
        last -= 1
    crop = crop.crop((0, 0, crop.width, min(crop.height, last + 30)))
    crop.save(os.path.join(out, f"{i + 1:02d}.png"))
    print(i + 1, crop.size)
