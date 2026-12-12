"""Exact mirror symmetry for traced shapes (masks at UP x resolution, contour coordinates = pixel centres).
A shape that is its own mirror image is traced as its left half only and the right half is the mirrored copy of the same curves;
two shapes that mirror each other (a pair of leaves) share one traced outline, the second drawn as a mirrored <use>."""
import numpy as np, cv2
from scipy import ndimage as ndi
import bezfit


def mirror_mask(m, c):
    """Mirror a boolean mask about the line between columns c-1 and c (pixel i <-> 2c-1-i)."""
    h, w = m.shape
    idx = 2 * c - 1 - np.arange(w)
    ok = (idx >= 0) & (idx < w)
    out = np.zeros_like(m)
    out[:, ok] = m[:, idx[ok]]
    return out


def iou(a, b):
    u = np.logical_or(a, b).sum()
    return np.logical_and(a, b).sum() / u if u else 0.0


def best_axis(mask, centre, span):
    """Column c (integer, in upscaled pixels) at which `mask` mirrors onto itself best, searched in centre +- span."""
    best, bc = -1, centre
    for c in range(int(centre - span), int(centre + span) + 1):
        s = iou(mask, mirror_mask(mask, c))
        if s > best:
            best, bc = s, c
    return bc, best


def average(a, b, sigma):
    f = (cv2.GaussianBlur(a.astype(np.float32), (0, 0), sigma) + cv2.GaussianBlur(b.astype(np.float32), (0, 0), sigma)) / 2
    return f > 0.5


def circularity(mask):
    cs, _ = cv2.findContours(mask.astype(np.uint8), cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_NONE)
    c = max(cs, key=len)
    p = cv2.arcLength(c, True)
    return 4 * np.pi * cv2.contourArea(c) / (p * p + 1e-9)


def _smooth_open(P, sigma):
    out = np.stack([ndi.gaussian_filter1d(P[:, 0], sigma, mode="nearest"), ndi.gaussian_filter1d(P[:, 1], sigma, mode="nearest")], 1)
    out[0], out[-1] = P[0], P[-1]
    return out


def _open_corner_split(P, window, angle):
    n = len(P)
    idx = []
    for i in range(window, n - window):
        v1, v2 = P[i] - P[i - window], P[i + window] - P[i]
        a = np.degrees(np.arccos(np.clip(np.dot(v1, v2) / (np.linalg.norm(v1) * np.linalg.norm(v2) + 1e-12), -1, 1)))
        idx.append((i, a))
    cs = []
    for k, (i, a) in enumerate(idx):
        if a > angle and a >= max(b for j, b in idx[max(0, k - window):k + window + 1]):
            cs.append(i)
    return cs


def half_curves(mask, c, sigma, err, window, angle):
    """Self-symmetric `mask` (symmetric about the line between columns c-1 and c): the Bezier curves of its left outline, from one axis
    end to the other, in contour coordinates, plus the x of the axis."""
    ax = c - 0.5
    half = mask.copy()
    half[:, c:] = False
    cs, _ = cv2.findContours(half.astype(np.uint8), cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_NONE)
    P = max(cs, key=cv2.contourArea)[:, 0, :].astype(float)
    on = np.abs(P[:, 0] - (c - 1)) < 0.5
    if on.all() or not on.any():
        raise ValueError("shape does not touch the axis")
    # rotate so that the walk starts right after the axis run and ends on its start
    n = len(P)
    start = next(i for i in range(n) if on[i] and not on[(i + 1) % n])   # last point of an axis run
    P = np.roll(P, -start, axis=0)
    on = np.roll(on, -start)
    k = 0
    while k + 1 < n and not on[k + 1]:
        k += 1
    # P[0] is on the axis, P[1..k] are off it; P[k+1] is the next axis point
    last = k + 1 if k + 1 < n and on[k + 1] else k
    Q = P[:last + 1].copy()
    Q[0, 0] = ax
    Q[-1, 0] = ax
    Q = _smooth_open(Q, sigma)
    cuts = [0] + _open_corner_split(Q, window, angle) + [len(Q) - 1]
    curves = []
    for a, b in zip(cuts, cuts[1:]):
        if b - a < 2:
            continue
        curves += bezfit.fit_open(Q[a:b + 1], err)
    return curves, ax


def mirror_curves(curves, ax):
    m = lambda p: np.array([2 * ax - p[0], p[1]])
    return [np.array([m(p) for p in c[::-1]]) for c in reversed(curves)]


def path_of(curves, scale):
    s = 1.0 / scale
    out = [f"M{curves[0][0][0] * s:.2f} {curves[0][0][1] * s:.2f}"]
    for c in curves:
        out.append("C" + " ".join(f"{p[0] * s:.2f} {p[1] * s:.2f}" for p in c[1:]))
    return "".join(out) + "Z"


def symmetric_path(mask, c, scale, sigma, err, window, angle):
    curves, ax = half_curves(mask, c, sigma, err, window, angle)
    return path_of(curves + mirror_curves(curves, ax), scale), len(curves) * 2
