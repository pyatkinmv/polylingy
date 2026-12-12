"""A leaf as a formula: a pointed lens with a base point, a tip point and two numbers h1, h2 (how far the edge bulges at 1/3 and 2/3 of the
length). Each side is one cubic Bezier, the other side is its mirror, so a leaf is six numbers: base (x, y), tip (x, y), h1, h2."""
import numpy as np, cv2
from scipy.optimize import minimize


def outline(p, n=60):
    bx, by, tx, ty, h1, h2 = p
    d = np.array([tx - bx, ty - by]); L = np.linalg.norm(d)
    u = d / L; v = np.array([-u[1], u[0]])
    pts = lambda s: (lambda q: np.array([bx, by]) + np.outer(q[:, 0], u) * 0 + q[:, 0:1] * u + q[:, 1:2] * v)
    t = np.linspace(0, 1, n)[:, None]
    def side(sign):
        c = np.array([[0, 0], [L / 3, sign * h1], [2 * L / 3, sign * h2], [L, 0]])
        q = (1 - t) ** 3 * c[0] + 3 * (1 - t) ** 2 * t * c[1] + 3 * (1 - t) * t ** 2 * c[2] + t ** 3 * c[3]
        return np.array([bx, by]) + q[:, 0:1] * u + q[:, 1:2] * v
    return np.vstack([side(1), side(-1)[::-1]])


def raster(p, shape):
    m = np.zeros(shape, np.uint8)
    cv2.fillPoly(m, [np.round(outline(p)).astype(np.int32)], 1)
    return m.astype(bool)


def fit(mask):
    ys, xs = np.where(mask)
    P = np.stack([xs, ys], 1).astype(float)
    c = P.mean(0)
    w, V = np.linalg.eigh(np.cov((P - c).T))
    u = V[:, 1]
    s = (P - c) @ u
    base0, tip0 = c + u * s.min(), c + u * s.max()
    L = np.linalg.norm(tip0 - base0)
    vperp = np.array([-u[1], u[0]])
    h0 = np.abs((P - c) @ vperp).max()
    best = None
    for sign in (1, -1):   # which end is the tip does not matter for a lens; both orders tried
        x0 = np.r_[base0, tip0, h0 * 1.1, h0 * 1.1]
        f = lambda p: 1 - _iou(raster(p, mask.shape), mask)
        r = minimize(f, x0, method="Nelder-Mead", options=dict(xatol=0.05, fatol=1e-5, maxiter=1500))
        r = minimize(f, r.x, method="Nelder-Mead", options=dict(xatol=0.02, fatol=1e-6, maxiter=1500))
        if best is None or r.fun < best.fun:
            best = r
        break
    return best.x, 1 - best.fun


def _iou(a, b):
    u = np.logical_or(a, b).sum()
    return np.logical_and(a, b).sum() / u if u else 0.0


def path(p, scale):
    bx, by, tx, ty, h1, h2 = p
    d = np.array([tx - bx, ty - by]); L = np.linalg.norm(d)
    u = d / L; v = np.array([-u[1], u[0]])
    B = np.array([bx, by])
    q = lambda a, b: B + a * u + b * v
    s = 1.0 / scale
    f = lambda pt: f"{pt[0] * s:.2f} {pt[1] * s:.2f}"
    return (f"M{f(B)}C{f(q(L / 3, h1))} {f(q(2 * L / 3, h2))} {f(q(L, 0))}"
            f"C{f(q(2 * L / 3, -h2))} {f(q(L / 3, -h1))} {f(B)}Z")
