"""compare.py [name ...]: original crop | traced SVG rendered, side by side, into work/compare.png"""
import io, os, sys
import resvg_py
from PIL import Image
HERE = os.path.dirname(os.path.abspath(__file__))
names = sys.argv[1:] or ["book1", "tree", "treeperson", "book2"]
tiles = []
for n in names:
    o = Image.open(os.path.join(HERE, "src", n + ".png")).convert("RGB").resize((420, 420))
    r = Image.open(io.BytesIO(bytes(resvg_py.svg_to_bytes(svg_path=os.path.join(HERE, f"traced-{n}.svg"), width=420, height=420)))).convert("RGBA")
    bg = Image.new("RGBA", r.size, "white"); bg.alpha_composite(r)
    tiles.append((o, bg.convert("RGB")))
sheet = Image.new("RGB", (860, 430 * len(tiles)), "white")
for i, (o, r) in enumerate(tiles):
    sheet.paste(o, (0, i * 430)); sheet.paste(r, (430, i * 430))
os.makedirs(os.path.join(HERE, "work"), exist_ok=True)
sheet.save(os.path.join(HERE, "work", "compare.png")); print("ok", sheet.size)
