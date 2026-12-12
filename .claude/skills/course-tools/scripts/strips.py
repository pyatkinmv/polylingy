"""strips.py [name ...]: puts the Gemini pictures of a topic in one row, a caption under each and a short grey gloss under the caption; transparent background.
Specs are in strips.json: {"<strip name>": [["<raw picture id>", "<caption>", "<short grey gloss>"], ...]} -> images/<strip name>.png. Run from the unit's folder.
Also records the strip in image_info.json (`made`: the prompts of its pictures taken from the file's own records, `description`: the captions); see pictures.py."""
import os

from PIL import Image, ImageDraw, ImageFont

import json
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from fonts import FB, FP  # noqa: E402

HERE = os.getcwd()
RAW = os.path.join(HERE, "raw")
IMG = os.path.join(HERE, "images")
os.makedirs(IMG, exist_ok=True)


def record(name, items):
    path = os.path.join(HERE, "image_info.json")
    info = json.load(open(path, encoding="utf8")) if os.path.exists(path) else {}
    parts = []
    for it in items:
        made = info.get(it[0], {}).get("made", "")
        parts.append(f"{it[1]}: {made.split('Prompt: ', 1)[-1]}" if made else it[1])
    e = info.setdefault(name, {})
    e["made"] = (f"A row of {len(items)} pictures side by side, each with a caption and a grey gloss under it, put together by strips.py. Pictures (caption: prompt): " + " | ".join(parts))[:2000]
    e["description"] = (f"A row of {len(items)} pictures with captions: " + "; ".join(it[1] + (f" ({it[2]})" if len(it) > 2 else "") for it in items))[:2000]
    json.dump(info, open(path, "w", encoding="utf8"), ensure_ascii=False, indent=1, sort_keys=True)


def strip(name, items, tile=300, gap=30):
    font = ImageFont.truetype(FB, 30)
    small = ImageFont.truetype(FP, 25)
    meas = ImageDraw.Draw(Image.new("RGB", (10, 10)))

    def wrap(text):
        lines, cur = [], ""
        for w_ in text.split():
            t_ = (cur + " " + w_).strip()
            if meas.textlength(t_, font=small) <= tile - 8:
                cur = t_
            else:
                lines.append(cur)
                cur = w_
        return lines + [cur]

    wrapped = [wrap(it[2]) if len(it) > 2 else [] for it in items]
    nlines = max(len(x) for x in wrapped)
    w = len(items) * tile + (len(items) - 1) * gap
    h = tile + 56 + (nlines * 31 + 4 if nlines else 0)
    im = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    for i, (it, lines) in enumerate(zip(items, wrapped)):
        pic, caption = it[0], it[1]
        x = i * (tile + gap)
        p = Image.open(os.path.join(RAW, pic + ".png")).convert("RGB").resize((tile, tile), Image.LANCZOS)
        mask = Image.new("L", (tile, tile), 0)
        ImageDraw.Draw(mask).rounded_rectangle([0, 0, tile - 1, tile - 1], radius=28, fill=255)
        im.paste(p, (x, 0), mask)
        d.text((x + tile // 2, tile + 12), caption, font=font, fill=(124, 124, 124, 255), anchor="ma")
        for j, ln in enumerate(lines):
            d.text((x + tile // 2, tile + 54 + j * 31), ln, font=small, fill=(150, 150, 150, 255), anchor="ma")
    im.save(os.path.join(IMG, name + ".png"))
    record(name, items)
    print("ok", name, im.size)




if __name__ == "__main__":
    specs = json.load(open(os.path.join(HERE, "strips.json"), encoding="utf8"))
    for name in sys.argv[1:] or specs:
        strip(name, specs[name])
