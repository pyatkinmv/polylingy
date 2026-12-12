"""sheets.py: one picture of the model that holds several panels (a grid on a plain background) is cut into separate pictures.
    python sheets.py <sheet.png> <rows> <cols> <name> <name> ... [--out raw]    the names go row by row, left to right
    from sheets import cut_sheet; cut_sheet(path, rows, cols, names, outdir)
One request to a model gives a whole sheet, so a set of scenes costs one picture, not six (pictures.py does this for a prompt written as
{"prompt": ..., "ratio": "3:2", "sheet": {"rows": 2, "cols": 3, "names": [...]}}).
Each panel is the bounding box of what differs from the background inside its cell of an even grid. The sheet itself stays where it is."""
import os
import sys

import numpy as np
from PIL import Image


def _runs(profile, n_expected, min_len):
    on = profile > 0.04
    out, start = [], None
    for i, v in enumerate(on):
        if v and start is None:
            start = i
        if not v and start is not None:
            if i - start >= min_len:
                out.append((start, i))
            start = None
    if start is not None and len(on) - start >= min_len:
        out.append((start, len(on)))
    return out if len(out) == n_expected else None


def panels(im, rows, cols):
    """The box of every panel: the sheet is divided evenly into rows x cols cells and in each cell the box is the bounding box of everything that
    differs from the background colour (a panel, with its thin frame if it has one). Gaps between panels need not be the same everywhere."""
    a = np.asarray(im.convert("RGB")).astype(int)
    h, w, _ = a.shape
    bg = np.median(np.concatenate([a[:6].reshape(-1, 3), a[-6:].reshape(-1, 3), a[:, :6].reshape(-1, 3), a[:, -6:].reshape(-1, 3)]), axis=0)
    diff = np.abs(a - bg).sum(axis=2) > 25
    boxes = []
    for r in range(rows):
        for c in range(cols):
            cx0, cx1, cy0, cy1 = round(c * w / cols), round((c + 1) * w / cols), round(r * h / rows), round((r + 1) * h / rows)
            ys, xs = np.nonzero(diff[cy0:cy1, cx0:cx1])
            if len(xs) == 0:
                raise SystemExit(f"panel {r},{c} is empty")
            boxes.append((cx0 + int(xs.min()), cy0 + int(ys.min()), cx0 + int(xs.max()) + 1, cy0 + int(ys.max()) + 1))
    return boxes


def cut_sheet(path, rows, cols, names, outdir):
    im = Image.open(path).convert("RGB")
    boxes = panels(im, rows, cols)
    assert len(boxes) == len(names), (len(boxes), len(names))
    os.makedirs(outdir, exist_ok=True)
    for (x0, y0, x1, y1), name in zip(boxes, names):
        p = im.crop((x0 + 5, y0 + 5, x1 - 5, y1 - 5))   # without the thin frame of the panel
        p.save(os.path.join(outdir, name + ".png"))
        print("cut", name, p.size)


if __name__ == "__main__":
    a = sys.argv[1:]
    out = "raw"
    if "--out" in a:
        i = a.index("--out")
        out = a[i + 1]
        del a[i:i + 2]
    cut_sheet(a[0], int(a[1]), int(a[2]), a[3:], out)
