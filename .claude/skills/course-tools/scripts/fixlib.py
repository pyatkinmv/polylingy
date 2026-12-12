"""Helper for the review fixes: R(old, new) replaces exactly one place in the generator; G(old, new) replaces every place."""
import sys

PATH = sys.argv[1] if len(sys.argv) > 1 else "gen_unit.py"
_s = open(PATH, encoding="utf8").read()
_bad = []


def R(old, new):
    global _s
    n = _s.count(old)
    if n != 1:
        _bad.append((n, old[:70]))
        return
    _s = _s.replace(old, new)


def G(old, new):
    global _s
    if old not in _s:
        _bad.append((0, old[:70]))
        return
    _s = _s.replace(old, new)


def done():
    open(PATH, "w", encoding="utf8").write(_s)
    for n, o in _bad:
        print("NOT APPLIED", n, o)
    print("applied; problems:", len(_bad))
