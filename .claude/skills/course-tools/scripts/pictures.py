"""pictures.py [id ...]: pictures through Gemini into raw/<id>.png (1:1). Run from the unit's folder.
Prompts: prompts.json = {"<id>": "<the scene, one clear object>"}; STYLE is added to each.
A sheet (several pictures in one request, cut afterwards by sheets.py) is written as {"<sheet id>": {"prompt": "<a grid of N separate panels, what is in each, in order>", "ratio": "3:2",
"sheet": {"rows": 2, "cols": 3, "names": ["id1", "id2", ...]}}}: the panels are saved as raw/<name>.png, the sheet as raw/<sheet id>.png. Ids already drawn are skipped; a redraw keeps the old file as <id>.prev<time>.png.
The key is read from GEMINI_API_TOKEN in a .env file of the folder or of any parent (never printed).
Every picture drawn is recorded in image_info.json of the folder: {"<id>": {"made": "<model, aspect ratio, the full prompt>", "description": "<what is on it; written by hand or by the course's tool>"}}.
A course builder copies `made` and `description` into the `image` block (hidden fields of the format, see docs/content-format.md, section 7), so that a person or a tool reading the JSON can tell what a picture shows and how it was made.
What a picture may show (people, brands, a real person) is the rule of the kind of course and goes into the style line (style.txt)."""
import base64
import json
import os
import sys
import time
import urllib.error
import urllib.request

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

HERE = os.getcwd()
MODEL = "gemini-2.5-flash-image"
RAW = os.path.join(HERE, "raw")
os.makedirs(RAW, exist_ok=True)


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


DEFAULT_STYLE = ("Flat vector illustration, soft warm colours, clean simple shapes, plain pale cream background, square 1:1 composition, "
         "one single clear object in the centre, no text, no letters, no numbers, no watermark, nothing else on the picture.")
# a film of its own may need another style (a palette, scenes instead of one object): put the whole style line into style.txt in the unit's folder
STYLE = open(os.path.join(HERE, "style.txt"), encoding="utf8").read().strip() if os.path.exists(os.path.join(HERE, "style.txt")) else DEFAULT_STYLE


INFO = os.path.join(HERE, "image_info.json")


def record(pid, prompt, ratio):
    info = json.load(open(INFO, encoding="utf8")) if os.path.exists(INFO) else {}
    e = info.setdefault(pid, {})
    e["made"] = f"Gemini ({MODEL}), aspect ratio {ratio}. Prompt: {prompt}"[:2000]
    json.dump(info, open(INFO, "w", encoding="utf8"), ensure_ascii=False, indent=1, sort_keys=True)


def make(pid, prompt, ratio, k):
    body = json.dumps({"contents": [{"parts": [{"text": prompt}]}], "generationConfig": {"imageConfig": {"aspectRatio": ratio}}}).encode()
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
            p = os.path.join(RAW, f"{pid}.png")
            if os.path.exists(p):
                os.replace(p, os.path.join(RAW, f"{pid}.prev{int(time.time())}.png"))
            open(p, "wb").write(base64.b64decode(inline["data"]))
            record(pid, prompt, ratio)
            return True
    print(pid, "no image:", json.dumps(data)[:300])
    return False


if __name__ == "__main__":
    C = json.load(open(os.path.join(HERE, "prompts.json"), encoding="utf8"))
    k = key()
    ids = sys.argv[1:] or [i for i in C if not os.path.exists(os.path.join(RAW, f"{i}.png"))]
    for pid in ids:
        spec = C[pid]
        if isinstance(spec, dict):
            ok = make(pid, spec["prompt"] + " " + STYLE, spec.get("ratio", "1:1"), k)
            if ok and spec.get("sheet"):
                from sheets import cut_sheet
                sh = spec["sheet"]
                cut_sheet(os.path.join(RAW, f"{pid}.png"), sh["rows"], sh["cols"], sh["names"], RAW)
                for n in sh["names"]:
                    record(n, f"panel of the sheet {pid}: " + spec["prompt"], spec.get("ratio", "1:1"))
        else:
            ok = make(pid, spec + " " + STYLE, "1:1", k)
        print(pid, "saved" if ok else "FAILED")
        time.sleep(1)
