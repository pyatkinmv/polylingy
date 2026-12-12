"""Schneider's curve fitting: a polyline (many points) -> few cubic Beziers within a tolerance. Corners are split points."""
import numpy as np


def _bez(c, t):
    t = np.asarray(t)[:, None]
    return (1 - t) ** 3 * c[0] + 3 * (1 - t) ** 2 * t * c[1] + 3 * (1 - t) * t ** 2 * c[2] + t ** 3 * c[3]


def _dbez(c, t):
    t = np.asarray(t)[:, None]
    return 3 * (1 - t) ** 2 * (c[1] - c[0]) + 6 * (1 - t) * t * (c[2] - c[1]) + 3 * t ** 2 * (c[3] - c[2])


def _ddbez(c, t):
    t = np.asarray(t)[:, None]
    return 6 * (1 - t) * (c[2] - 2 * c[1] + c[0]) + 6 * t * (c[3] - 2 * c[2] + c[1])


def _unit(v):
    n = np.linalg.norm(v)
    return v / n if n > 1e-12 else v


def _chord(P):
    d = np.r_[0, np.cumsum(np.linalg.norm(np.diff(P, axis=0), axis=1))]
    return d / d[-1] if d[-1] > 0 else d


def _generate(P, u, t1, t2):
    A1 = 3 * (1 - u) ** 2 * u
    A2 = 3 * (1 - u) * u ** 2
    p0, p3 = P[0], P[-1]
    base = (((1 - u) ** 3 + A1)[:, None] * p0 + (A2 + u ** 3)[:, None] * p3)
    # solve for alphas (lengths of the end tangents)
    C = np.array([[np.sum((A1[:, None] * t1) ** 2), np.sum((A1[:, None] * t1) * (A2[:, None] * t2))],
                  [0, np.sum((A2[:, None] * t2) ** 2)]])
    C[1, 0] = C[0, 1]
    tmp = P - base
    X = np.array([np.sum((A1[:, None] * t1) * tmp), np.sum((A2[:, None] * t2) * tmp)])
    det = C[0, 0] * C[1, 1] - C[0, 1] ** 2
    seg = np.linalg.norm(p3 - p0)
    if abs(det) > 1e-12:
        a1 = (X[0] * C[1, 1] - X[1] * C[0, 1]) / det
        a2 = (C[0, 0] * X[1] - C[0, 1] * X[0]) / det
    else:
        a1 = a2 = seg / 3
    if a1 < 1e-6 * seg or a2 < 1e-6 * seg:
        a1 = a2 = seg / 3
    return np.array([p0, p0 + t1 * a1, p3 + t2 * a2, p3])


def _reparam(c, P, u):
    d = _bez(c, u) - P
    d1, d2 = _dbez(c, u), _ddbez(c, u)
    num = np.sum(d * d1, axis=1)
    den = np.sum(d1 * d1, axis=1) + np.sum(d * d2, axis=1)
    return np.clip(np.where(np.abs(den) > 1e-12, u - num / den, u), 0, 1)


def fit(P, t1, t2, err):
    P = np.asarray(P, float)
    if len(P) == 2:
        s = np.linalg.norm(P[1] - P[0]) / 3
        return [np.array([P[0], P[0] + t1 * s, P[1] + t2 * s, P[1]])]
    u = _chord(P)
    c = _generate(P, u, t1, t2)
    for _ in range(8):
        e = np.sum((_bez(c, u) - P) ** 2, axis=1)
        if e.max() < err ** 2:
            return [c]
        u = _reparam(c, P, u)
        c = _generate(P, u, t1, t2)
    e = np.sum((_bez(c, u) - P) ** 2, axis=1)
    if e.max() < err ** 2:
        return [c]
    k = int(np.argmax(e))
    k = min(max(k, 1), len(P) - 2)
    tc = _unit(P[k - 1] - P[k + 1])
    return fit(P[:k + 1], t1, tc, err) + fit(P[k:], -tc, t2, err)


def fit_open(P, err):
    P = np.asarray(P, float)
    k = min(3, len(P) - 1)
    t1 = _unit(P[k] - P[0])
    t2 = _unit(P[-1 - k] - P[-1])
    return fit(P, t1, t2, err)


def corners(P, window, angle_deg):
    """Indices of a closed polyline where the direction turns by more than angle_deg over +-window points (local maxima only)."""
    n = len(P)
    a = np.array([P[(i - window) % n] for i in range(n)])
    b = np.array([P[(i + window) % n] for i in range(n)])
    v1, v2 = P - a, b - P
    ang = np.degrees(np.arccos(np.clip(np.sum(v1 * v2, 1) / (np.linalg.norm(v1, axis=1) * np.linalg.norm(v2, axis=1) + 1e-12), -1, 1)))
    idx = []
    for i in range(n):
        if ang[i] > angle_deg and ang[i] >= max(ang[(i + j) % n] for j in range(-window, window + 1)):
            idx.append(i)
    return idx


def closed_path(P, err, window, angle_deg, scale):
    """Closed polyline (upscaled pixels) -> SVG path data in units of 1/scale."""
    P = np.asarray(P, float)
    cs = corners(P, window, angle_deg)
    if not cs:
        cs = [0, len(P) // 2]
    cs = sorted(cs)
    curves = []
    for a, b in zip(cs, cs[1:] + [cs[0] + len(P)]):
        idx = np.arange(a, b + 1) % len(P)
        seg = P[idx]
        if len(seg) < 2:
            continue
        curves += fit_open(seg, err)
    s = 1.0 / scale
    out = [f"M{curves[0][0][0] * s:.2f} {curves[0][0][1] * s:.2f}"]
    for c in curves:
        out.append("C" + " ".join(f"{p[0] * s:.2f} {p[1] * s:.2f}" for p in c[1:]))
    return "".join(out) + "Z", len(curves)
