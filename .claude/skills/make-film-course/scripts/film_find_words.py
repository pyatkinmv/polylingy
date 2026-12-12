"""film_find_words.py <regex> ...: lines of transcript.txt (with their number and position in percent) that match."""
import re
import sys
import os

here = os.path.dirname(os.path.abspath(__file__))
lines = open(os.path.join(here, "transcript.txt"), encoding="utf8").read().split("\n")
n = len(lines)
for pat in sys.argv[1:]:
    rx = re.compile(pat, re.I)
    hits = [(i, l) for i, l in enumerate(lines) if rx.search(l)]
    print(f"## {pat}: {len(hits)}")
    for i, l in hits:
        print(f"  [{i * 100 // n:2d}%] {l.strip()[:170]}")
