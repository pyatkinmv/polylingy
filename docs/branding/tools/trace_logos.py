"""Traces the four chosen logo tiles (src/*.png, crops of the generated sheet) into clean flat SVG, layer by layer.
Every flat colour region is a label (nearest sample colour), each connected piece is smoothed at 4x and traced by vtracer,
its fill is the median colour of its own pixels (a `gradient` group gets a fitted linear gradient). Output: traced-<name>.svg (viewBox = the tile)."""
import os, re, sys, tempfile
import numpy as np, cv2
sys_path_fix = __import__("sys").path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bezfit, symmetry, lens
from PIL import Image, ImageFilter
from scipy import ndimage as ndi

HERE = os.path.dirname(os.path.abspath(__file__))
UP = 4
SOFT = 14.0     # how soft the border between two colours is when deciding membership (colour distance units)
SMOOTH = 1.1    # blur of the upscaled membership, in source pixels: bigger = smoother outlines, thinner details lost
SMOOTH_OF = {"cream": 1.7}              # a group that needs more smoothing than SMOOTH (a trunk of a tree has jagged branches)
OPEN_OF = {"leaf": 2.0, "leafR": 2.0}    # opening radius in source pixels (default 0.5): removes the thin fringe of anti-aliasing round other shapes
MATTE_SMOOTH = 1.0
CONTOUR_OF = {"cream": 18.0}  # smoother outline for a group (the trunk) whose edge is a long soft curve
CONTOUR_SIGMA = 4.0   # smoothing of a traced outline along its length, in upscaled pixels
MIN_AREA = 1500        # outlines (and holes) smaller than this, in upscaled pixels squared, are specks and dropped
FIT_ERR = 3.0         # tolerance of the Bezier fit, in upscaled pixels
CORNER_WINDOW = 14    # a corner = the outline turns by CORNER_ANGLE within +-this many points
CORNER_ANGLE = 60.0
SELF_IOU = 0.70   # a shape whose mirror image overlaps it this much is drawn exactly symmetric
PAIR_IOU = 0.45   # two shapes that mirror each other this much are drawn as one outline and its reflection
LENS_MIN_IOU = 0.90  # a leaf is drawn by the lens formula only if it matches the traced leaf this well
RADIUS = 0.215  # corner radius of the tile, share of its side

# group -> sample points (x, y) in the crop; order = painting order (back to front)
CONFIG = {
    "book1": {"bg": [(40, 40), (440, 440)], "dark": [(150, 200), (150, 325)], "split": {"dark"}, "leafR": [(350, 130), (300, 160), (265, 240), (275, 215), (250, 260), (240, 300)], "yellow": [(150, 372)],
              "gradient": {"leafR"}, "axis_from": {"dark", "yellow"}},
    "tree": {"bg": [(60, 250), (440, 440)], "cream": [(230, 330)], "yellow": [(245, 125)],
             "leaf": [(160, 150), (330, 150), (110, 210), (370, 215), (115, 300), (350, 310)], "split": {"leaf"},
             "matte": {"cream": (2, 140)}, "axis_from": {"cream", "yellow"}, "lens": {"leaf", "yellow"}},
    "treeperson": {"bg": [(40, 40), (440, 440)], "dark": [(245, 240), (245, 350), (370, 280)], "yellow": [(245, 125)],
                   "leaf": [(140, 170), (340, 170), (110, 280)], "split": {"leaf", "dark"}, "lens": {"leaf", "yellow"}},
    "book2": {"bg": [(40, 40), (250, 450)], "dark": [(120, 290), (380, 285)], "yellow": [(150, 345)], "leaf": [(244, 150), (160, 200), (330, 205)], "split": {"leaf"}, "lens": {"leaf"}},
}


def trace_mask(bw, sigma=None):
    """Boolean mask at UP x resolution -> SVG path data (1x units, even-odd): the outline is smoothed along its length,
    split at real corners and fitted with as few cubic Beziers as the tolerance allows (bezfit.py)."""
    cs, _ = cv2.findContours(bw.astype(np.uint8), cv2.RETR_CCOMP, cv2.CHAIN_APPROX_NONE)
    parts, count = [], 0
    for c in cs:
        if len(c) < 30 or cv2.contourArea(c) < MIN_AREA:
            continue
        pts = c[:, 0, :].astype(float)
        sg = sigma or CONTOUR_SIGMA
        pts = np.stack([ndi.gaussian_filter1d(pts[:, 0], sg, mode="wrap"), ndi.gaussian_filter1d(pts[:, 1], sg, mode="wrap")], 1)
        d, n = bezfit.closed_path(pts, FIT_ERR, CORNER_WINDOW, CORNER_ANGLE, UP)
        parts.append(d); count += n
    return ["".join(parts)] if parts else []


def hexc(c):
    return "#%02X%02X%02X" % tuple(int(round(v)) for v in c)


def run(name, cfg):
    im = Image.open(os.path.join(HERE, "src", name + ".png")).convert("RGB")
    a = np.array(im).astype(float)
    h, w, _ = a.shape
    samples = {"white": [(1, 1)]}
    samples.update({g: pts for g, pts in cfg.items() if g not in ("gradient", "split", "matte", "axis_from", "lens")})
    cols, names = [], []
    for g, pts in samples.items():
        for (x, y) in pts:
            cols.append(a[max(y - 3, 0):y + 4, max(x - 3, 0):x + 4].reshape(-1, 3).mean(0)); names.append(g)
    cols = np.array(cols)
    dist = np.sqrt(((a[:, :, None, :] - cols[None, None, :, :]) ** 2).sum(-1))           # (h, w, samples)
    wgt = np.exp(-(dist - dist.min(-1, keepdims=True)) / SOFT)
    glist = list(samples)
    score = np.stack([sum(wgt[:, :, i] for i, nm in enumerate(names) if nm == g) for g in glist], -1)
    score /= score.sum(-1, keepdims=True)
    big = np.stack([cv2.GaussianBlur(cv2.resize(score[:, :, k].astype(np.float32), None, fx=UP, fy=UP, interpolation=cv2.INTER_CUBIC), (0, 0), UP * SMOOTH_OF.get(glist[k], SMOOTH))
                    for k in range(len(glist))], -1)
    labelbig = big.argmax(-1)
    # a light shape on a dark ground (the trunk) is cut by one colour channel, so the leaves' colours do not nibble its edge
    for g, (ch, thr) in cfg.get("matte", {}).items():
        up = cv2.GaussianBlur(cv2.resize(a[:, :, ch].astype(np.float32), None, fx=UP, fy=UP, interpolation=cv2.INTER_CUBIC), (0, 0), UP * MATTE_SMOOTH)
        light = up > thr
        labelbig[light & (labelbig != glist.index("white"))] = glist.index(g)
        labelbig[~light & (labelbig == glist.index(g))] = glist.index("bg")
    nonwhite = labelbig != glist.index("white")
    nonwhite = ndi.binary_fill_holes(ndi.binary_opening(nonwhite, iterations=UP))
    ys, xs = np.where(nonwhite)
    x0, y0, x1, y1 = xs.min() / UP, ys.min() / UP, (xs.max() + 1) / UP, (ys.max() + 1) / UP
    side = max(x1 - x0, y1 - y0)
    bgcol = np.median(a[big[::UP, ::UP][:h, :w].argmax(-1) == glist.index("bg")], axis=0)
    layers = [("bg", None, bgcol, None)]
    for g in glist:
        if g in ("white", "bg"):
            continue
        m = (labelbig == glist.index(g)) & ndi.binary_erosion(nonwhite, iterations=UP * 2)
        m = ndi.binary_opening(m, iterations=max(1, int(UP * OPEN_OF.get(g, 0.5))))
        comps, n = ndi.label(m)
        pieces = [comps == i for i in range(1, n + 1) if (comps == i).sum() > 120 * UP * UP]
        if g not in cfg.get("split", set()):
            pieces = [np.logical_or.reduce(pieces)] if pieces else []
        for p in pieces:
            p1 = p[::UP, ::UP][:h, :w]
            inner = ndi.binary_erosion(p1, iterations=3)
            col = np.median(a[inner if inner.sum() > 30 else p1], axis=0)
            grad = None
            if g in cfg.get("gradient", set()):
                yy, xx = np.where(inner)
                px = np.stack([xx, yy, np.ones_like(xx)], 1).astype(float)
                coef = np.stack([np.linalg.lstsq(px, a[yy, xx, ch], rcond=None)[0] for ch in range(3)], 1)
                gvec = coef[:2] @ np.array([0.30, 0.59, 0.11])   # gradient of the luminance
                dirv = gvec / (np.linalg.norm(gvec) + 1e-9)
                t = (xx - xx.mean()) * dirv[0] + (yy - yy.mean()) * dirv[1]
                lo, hi = np.percentile(t, 2), np.percentile(t, 98)
                c_lo = np.median(a[yy[t <= np.percentile(t, 8)], xx[t <= np.percentile(t, 8)]], axis=0)
                c_hi = np.median(a[yy[t >= np.percentile(t, 92)], xx[t >= np.percentile(t, 92)]], axis=0)
                p0 = (xx.mean() + dirv[0] * lo, yy.mean() + dirv[1] * lo)
                p1_ = (xx.mean() + dirv[0] * hi, yy.mean() + dirv[1] * hi)
                grad = (p0, p1_, c_lo, c_hi)
            if g in cfg.get("gradient", set()):
                yy2, xx2 = np.ogrid[-UP * 7:UP * 7 + 1, -UP * 7:UP * 7 + 1]
                closed = ndi.binary_closing(p, structure=(xx2 ** 2 + yy2 ** 2 <= (UP * 7) ** 2))
                vein = ndi.binary_opening(closed & ~p, iterations=UP)
                layers.append((g, ndi.binary_dilation(closed, iterations=UP // 2), col, grad))
                layers.append(("vein", vein, bgcol, None))
                continue
            layers.append((g, ndi.binary_dilation(p, iterations=UP // 2), col, grad))
    # ---- exact symmetry about one vertical axis
    shapes = [(g, m, col, grad) for (g, m, col, grad) in layers if m is not None]
    axis_groups = cfg.get("axis_from")
    union = np.zeros_like(shapes[0][1])
    for g, m, _, _ in shapes:
        if axis_groups is None or g in axis_groups:
            union |= m
    c0 = int(round(((x0 + x1) / 2 if False else (xs.min() + xs.max() + 1) / 2)))
    axis_c, score = symmetry.best_axis(union, c0, 12 * UP)
    ax_out = (axis_c - 0.5) / UP              # the axis in output coordinates
    vx = ax_out - side / 2                      # the tile is centred on it
    defs, body = [], []
    used, nid = set(), 0
    pieces = []                                 # (index in shapes, role) role: ("self",) / ("pair", partner) / ("free",)
    for i, (g, m, col, grad) in enumerate(shapes):
        if i in used:
            continue
        if grad is None and symmetry.iou(m, symmetry.mirror_mask(m, axis_c)) > SELF_IOU:
            used.add(i); pieces.append((i, "self", None)); continue
        partner = None
        if grad is None:
            mm = symmetry.mirror_mask(m, axis_c)
            best = PAIR_IOU
            for j, (g2, m2, c2, gr2) in enumerate(shapes):
                if j != i and j not in used and gr2 is None and symmetry.iou(mm, m2) > best:
                    partner, best = j, symmetry.iou(mm, m2)
        used.add(i)
        if partner is not None:
            used.add(partner); pieces.append((i, "pair", partner))
        else:
            pieces.append((i, "free", None))
    body.append(f'<rect x="{vx:.2f}" y="{y0:.2f}" width="{side:.2f}" height="{side:.2f}" rx="{side * RADIUS:.2f}" fill="{hexc(layers[0][2])}"/>')
    order = {id(shapes[i][1]): k for k, i in enumerate(range(len(shapes)))}
    emitted = {}
    for i, role, partner in pieces:
        g, m, col, grad = shapes[i]
        fill = hexc(col)
        if grad:
            (p0, p1, c0_, c1_) = grad
            defs.append(f'<linearGradient id="g{i}" gradientUnits="userSpaceOnUse" x1="{p0[0]:.1f}" y1="{p0[1]:.1f}" x2="{p1[0]:.1f}" y2="{p1[1]:.1f}">'
                        f'<stop offset="0" stop-color="{hexc(c0_)}"/><stop offset="1" stop-color="{hexc(c1_)}"/></linearGradient>')
            fill = f"url(#g{i})"
        sg = CONTOUR_OF.get(g) or CONTOUR_SIGMA
        if role == "self":
            sym = symmetry.average(m, symmetry.mirror_mask(m, axis_c), UP * 0.5)
            if symmetry.circularity(sym) > 0.93:
                ys_, xs_ = np.where(sym)
                r = np.sqrt(sym.sum() / np.pi)
                body.append(f'<circle cx="{ax_out:.2f}" cy="{ys_.mean() / UP:.2f}" r="{r / UP:.2f}" fill="{fill}"/>'); continue
            if g in cfg.get("lens", ()):
                p, q = lens.fit(sym)
                if q > LENS_MIN_IOU:
                    p[0] = p[2] = axis_c - 0.5    # a leaf on the axis stands exactly on it
                    body.append(f'<path d="{lens.path(p, UP)}" fill="{fill}"/>'); print("  lens self", g, "iou %.3f" % q); continue
            try:
                d, _ = symmetry.symmetric_path(sym, axis_c, UP, sg, FIT_ERR, CORNER_WINDOW, CORNER_ANGLE)
            except ValueError:
                d = trace_mask(sym, CONTOUR_OF.get(g))[0]
            body.append(f'<path d="{d}" fill="{fill}"/>')
        elif role == "pair":
            g2, m2, col2, _ = shapes[partner]
            avg = symmetry.average(m, symmetry.mirror_mask(m2, axis_c), UP * 0.5)
            d = None
            if g in cfg.get("lens", ()) or g2 in cfg.get("lens", ()):
                p, q = lens.fit(avg)
                print("  lens pair", g, "iou %.3f" % q)
                if q > LENS_MIN_IOU:
                    d = lens.path(p, UP)
            if d is None:
                d = trace_mask(avg, sg)[0]
            nid += 1
            defs.append(f'<path id="l{nid}" d="{d}"/>')
            body.append(f'<use href="#l{nid}" fill="{fill}"/>')
            body.append(f'<use href="#l{nid}" transform="translate({2 * ax_out:.2f} 0) scale(-1 1)" fill="{hexc(col2)}"/>')
        else:
            for dd in trace_mask(m, CONTOUR_OF.get(g)):
                body.append(f'<path d="{dd}" fill-rule="evenodd" fill="{fill}"/>')
            if g in cfg.get("gradient", set()):
                pass
    svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{vx:.2f} {y0:.2f} {side:.2f} {side:.2f}" width="512" height="512">'
           f'<defs>{"".join(defs)}</defs>{"".join(body)}</svg>\n')
    path = os.path.join(HERE, f"traced-{name}.svg")
    open(path, "w", encoding="utf8").write(svg)
    print(name, len(svg), "bytes,", len(body), "elements, axis score %.3f" % score, "pieces:", [(shapes[i][0], r) for i, r, _ in pieces])


if __name__ == "__main__":
    for n in (sys.argv[1:] or CONFIG):
        run(n, CONFIG[n])
