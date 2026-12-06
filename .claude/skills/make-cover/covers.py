"""covers.py gen|finish|sheet [id ...]: course and unit covers (D40) through Gemini. Run from a working folder (for example build-notes/covers) that has prompts.json.
  gen [id ...]    pictures through Gemini into raw/<id>.png (1:1); with no ids, those not yet drawn; a redraw keeps the old file as <id>.prev<time>.png
  finish          raw/ -> out/<id>.png: crops the margin (baked-in rounded corners), shrinks to SIZE px, checks the 250 KB limit
  sheet           out/ -> sheet.png, a contact sheet with sizes, to look at all covers together
prompts.json = {"<id>": "<one emblem and its background colour>"}; the style line is style.txt of the working folder, else the one beside this script.
The key is GEMINI_API_TOKEN in a .env of the folder or of any parent (never printed). Faceless only; never a real person or a character of a film.
Needs Pillow for finish and sheet. See SKILL.md."""
import argparse
import base64
import json
import os
import sys
import time
import urllib.error
import urllib.request

HERE = os.getcwd()
SELF = os.path.dirname(os.path.abspath(__file__))
MODEL = "gemini-2.5-flash-image"
MAX_COVER_BYTES = 250 * 1024


def key():
    here = HERE
    for _ in range(6):
        p = os.path.join(here, ".env")
        if os.path.exists(p):
            for line in open(p, encoding="utf8"):
                if line.startswith("GEMINI_API_TOKEN="):
                    return line.split("=", 1)[1].strip().strip('"').strip("'")
        here = os.path.dirname(here)
    raise SystemExit("GEMINI_API_TOKEN not found in a .env file")


def style():
    for d in (HERE, SELF):
        p = os.path.join(d, "style.txt")
        if os.path.exists(p):
            return open(p, encoding="utf8").read().strip()
    raise SystemExit("no style.txt")


def draw(pid, prompt, k):
    raw = os.path.join(HERE, "raw")
    os.makedirs(raw, exist_ok=True)
    body = json.dumps({"contents": [{"parts": [{"text": prompt}]}], "generationConfig": {"imageConfig": {"aspectRatio": "1:1"}}}).encode()
    req = urllib.request.Request(f"https://generativelanguage.googleapis.com/v1beta/models/{MODEL}:generateContent", body,
                                 {"Content-Type": "application/json", "x-goog-api-key": k})
    try:
        data = json.load(urllib.request.urlopen(req, timeout=180))
    except urllib.error.HTTPError as e:
        print(pid, "HTTP", e.code, e.read()[:300].decode("utf8", "replace"))
        return False
    for part in data["candidates"][0]["content"]["parts"]:
        inline = part.get("inlineData") or part.get("inline_data")
        if inline:
            p = os.path.join(raw, f"{pid}.png")
            if os.path.exists(p):
                os.replace(p, os.path.join(raw, f"{pid}.prev{int(time.time())}.png"))
            open(p, "wb").write(base64.b64decode(inline["data"]))
            return True
    print(pid, "no image:", json.dumps(data)[:300])
    return False


def gen(ids):
    prompts = json.load(open(os.path.join(HERE, "prompts.json"), encoding="utf8"))
    k, s = key(), style()
    todo = ids or [i for i in prompts if not os.path.exists(os.path.join(HERE, "raw", f"{i}.png"))]
    for i in todo:
        print(i, "saved" if draw(i, prompts[i] + " " + s, k) else "FAILED", flush=True)
        time.sleep(1)


def finish(margin, size):
    from PIL import Image
    prompts = json.load(open(os.path.join(HERE, "prompts.json"), encoding="utf8"))
    os.makedirs(os.path.join(HERE, "out"), exist_ok=True)
    for i in prompts:
        src = os.path.join(HERE, "raw", f"{i}.png")
        if not os.path.exists(src):
            print(i, "no raw"); continue
        im = Image.open(src).convert("RGB")
        m = int(im.width * margin)
        im = im.crop((m, m, im.width - m, im.height - m)).resize((size, size), Image.LANCZOS)
        dst = os.path.join(HERE, "out", f"{i}.png")
        im.save(dst, optimize=True)
        n = os.path.getsize(dst)
        print(i, f"{n // 1024} KB", "TOO BIG" if n > MAX_COVER_BYTES else "")


def sheet(size, cols=5):
    from PIL import Image, ImageDraw
    ids = [i for i in json.load(open(os.path.join(HERE, "prompts.json"), encoding="utf8")) if os.path.exists(os.path.join(HERE, "out", f"{i}.png"))]
    rows = (len(ids) + cols - 1) // cols
    sh = Image.new("RGB", (cols * size, rows * (size + 18)), "white")
    d = ImageDraw.Draw(sh)
    for n, i in enumerate(ids):
        p = os.path.join(HERE, "out", f"{i}.png")
        x, y = (n % cols) * size, (n // cols) * (size + 18)
        sh.paste(Image.open(p).resize((size, size)), (x, y))
        d.text((x + 4, y + size + 3), f"{i} {os.path.getsize(p) // 1024}KB", fill="black")
    sh.save(os.path.join(HERE, "sheet.png"))


if __name__ == "__main__":
    a = argparse.ArgumentParser()
    a.add_argument("cmd", choices=["gen", "finish", "sheet"])
    a.add_argument("ids", nargs="*")
    a.add_argument("--margin", type=float, default=0.07, help="share cut off each side (finish)")
    a.add_argument("--size", type=int, default=256, help="side in px (finish, sheet)")
    r = a.parse_args()
    {"gen": lambda: gen(r.ids), "finish": lambda: finish(r.margin, r.size), "sheet": lambda: sheet(r.size)}[r.cmd]()
