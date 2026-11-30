# Film courses only (Movies English and courses made with .claude/skills/make-film-course). Not for the Buryat course or any other: it is kept apart on purpose.
"""merge.py <transcript.txt> <reader.tsv[,part2.tsv,...]> <marks.json> [--reader-max 350] [--max 400] [--parts 5] [--merged merged.tsv]: one list from two sources.

Source 1, the reader (select.md, one model pass): rank, phrase as in the film, line, type, meaning in this line. Source 2, the ranker (suggest.py, a random
forest learned from the known words): items with a score. The ranker's scores here are out of fold (an item of a known word is scored by a model that did
not see that word), so the check against the known words stays honest.

Rule: the reader's first `--reader-max` items are taken. An item that both found (the line within 1 and the ranker's words all inside the phrase) goes first,
in the reader's order; then the reader's own; then the ranker's best single words that the reader did not find, until the list holds `--max` items in all.
The ranker's items get no meaning. marks.json is for pick_page.py: [start, end, kind, key, rank, source, type, meaning] per line; merged.tsv is for eval_all.py.
"""
import json
import os
import re
import sys
from collections import defaultdict

import numpy as np

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import suggest  # noqa: E402
from sklearn.ensemble import RandomForestClassifier  # noqa: E402

KIND_REASON = {"word": "plain word", "phrasal": "phrasal verb", "verb+prep": "verb + particle", "verb+object": "verb + object", "compound": "compound",
               "adj+noun": "adjective + noun", "prep+noun": "preposition + noun", "verb+obj+part": "verb + object + particle", suggest.AINT: "spoken form"}


def out_of_fold(keys, X, target_items, seeds=3):
    """A score for every item from a forest that did not see the known word the item stands for."""
    n = len(target_items)
    order = list(range(n))
    np.random.RandomState(0).shuffle(order)
    folds = [order[i::5] for i in range(5)]
    index = {k: i for i, k in enumerate(keys)}
    total = np.zeros(len(keys))
    held_score = np.full(len(keys), np.nan)
    for held in folds:
        train_pos = set().union(*[target_items[t] for t in order if t not in held])
        held_items = set().union(*[target_items[t] for t in held]) - train_pos
        y = np.array([1 if k in train_pos else 0 for k in keys])
        mask = np.array([k not in held_items for k in keys])
        sc = np.zeros(len(keys))
        for seed in range(seeds):
            clf = RandomForestClassifier(300, min_samples_leaf=1, class_weight="balanced_subsample", n_jobs=-1, random_state=seed).fit(X[mask], y[mask])
            sc += clf.predict_proba(X)[:, 1]
        total += sc
        for k in held_items:
            held_score[index[k]] = sc[index[k]]
    score = total / 5
    for i, v in enumerate(held_score):
        if not np.isnan(v):
            score[i] = v
    return score


def locate(phrase, line_no, lines):
    """Character span of the phrase in its line (or one of the neighbouring lines): (line number from 1, start, end) or None."""
    text = phrase.lower().replace("’", "'").strip()
    words = re.findall(r"[a-z']+", text)
    for d in (0, 1, -1, 2, -2, 3, -3):
        n = line_no + d
        if not 1 <= n <= len(lines):
            continue
        low = lines[n - 1].lower().replace("’", "'")
        i = low.find(text)
        if i >= 0:
            return n, i, i + len(text)
        if len(words) >= 2:
            a, b = low.find(words[0]), low.rfind(words[-1])
            if a >= 0 and b >= a and b + len(words[-1]) - a <= len(text) + 25:
                return n, a, b + len(words[-1])
        if len(words) == 1:
            m = re.search(r"\b" + re.escape(words[0]) + r"\w*", low)
            if m:
                return n, m.start(), m.end()
    return None


def main():
    a = sys.argv[1:]
    src, tsv, dest = a[0], a[1], a[2]
    reader_max = int(a[a.index("--reader-max") + 1]) if "--reader-max" in a else 350
    total_max = int(a[a.index("--max") + 1]) if "--max" in a else 400
    merged_path = a[a.index("--merged") + 1] if "--merged" in a else None
    kinds = set(a[a.index("--kinds") + 1].split(",")) if "--kinds" in a else {"word"}  # which kinds of the program's items may fill the tail
    lines, clean, agg, per_line, keys, X, target_items, nlp = suggest.prepare(src, suggest.CAL)
    score = out_of_fold(keys, X, target_items)
    ranked = [keys[i] for i in np.argsort(-score)]
    algo_rank = {k: r + 1 for r, k in enumerate(ranked)}
    algo_top = set(ranked[:total_max * 2])
    occ = defaultdict(list)  # item -> [(line number, start, end)]
    shift = [len(lines[i]) - len(clean[i]) for i in range(len(lines))]
    for li, items in per_line.items():
        for k, spans in items:
            occ[k].append((li + 1, min(x[0] for x in spans) + shift[li], max(x[1] for x in spans) + shift[li]))

    reader = []
    files = tsv.split(",")  # one file per part of the film, or just one
    for fi, path in enumerate(files):
        rows = []
        for r in open(path, encoding="utf8").read().splitlines():
            p = r.split("\t")
            if len(p) >= 3 and p[2].strip().isdigit():
                rows.append((int(p[0]) if p[0].isdigit() else len(rows) + 1, p[1].strip(), int(p[2]), p[3].strip() if len(p) > 3 else "", p[4].strip() if len(p) > 4 else ""))
        rows.sort()
        for i, (rank, phrase, ln, kind, meaning) in enumerate(rows):
            reader.append(((i + 1) / len(rows) + fi * 1e-6, phrase, ln, kind, meaning))  # the place in the list of its own part, so that the parts mix evenly
    reader.sort()
    reader = reader[:reader_max]
    final, taken_algo, unplaced = [], set(), 0
    for rank, phrase, ln, kind, meaning in reader:
        loc = locate(phrase, ln, lines)
        if not loc:
            unplaced += 1
            continue
        n, s, e = loc
        lem = {t.lemma_.lower() for t in nlp(phrase)} | set(re.findall(r"[a-z']+", phrase.lower()))
        hit = None
        for k in algo_top:
            if set(agg[k]["toks"]) <= lem and any(abs(o[0] - n) <= 1 for o in occ[k]):
                hit = k if hit is None or algo_rank[k] < algo_rank[hit] else hit
        if hit:
            taken_algo.add(hit)
        final.append({"phrase": phrase, "line": n, "s": s, "e": e, "reason": kind, "gloss": meaning, "source": "both" if hit else "reader", "order": 0 if hit else 1, "pos": rank})
    # the program's own finds fill the list up to the total; single words only, no meaning is written for them
    parts = int(a[a.index("--parts") + 1]) if "--parts" in a else len(files)
    size = -(-len(lines) // parts)
    budget = max(0, total_max - len(final))
    share = [budget // parts + (1 if i < budget % parts else 0) for i in range(parts)]  # an equal share of the tail for each part of the film
    for k in ranked:
        if sum(share) <= 0:
            break
        if k in taken_algo or agg[k]["kind"] not in kinds:
            continue
        n, s, e = occ[k][0]
        part = min((n - 1) // size, parts - 1)
        if share[part] <= 0:
            continue
        if any(f["line"] == n and f["s"] <= s and e <= f["e"] for f in final):
            continue
        share[part] -= 1
        final.append({"phrase": lines[n - 1][s:e], "line": n, "s": s, "e": e, "reason": "found by the program only", "gloss": "", "source": "ranker", "order": 2, "pos": algo_rank[k]})
    final.sort(key=lambda f: (f["order"], f["pos"]))
    write_marks(final, dest, merged_path)
    by = defaultdict(int)
    for f in final:
        by[f["source"]] += 1
    print(f"{len(final)} items: {dict(by)}; reader's items not found in the text: {unplaced}")


def write_marks(final, dest, merged_path):
    marks = defaultdict(list)
    for i, f in enumerate(final, 1):
        f["rank"] = i
        marks[f["line"]].append([f["s"], f["e"], "expr", f["phrase"].lower(), i, f["source"], f["reason"], f.get("gloss", "")])
    json.dump({"marks": marks, "total": len(final)}, open(dest, "w", encoding="utf8"))
    if merged_path:
        with open(merged_path, "w", encoding="utf8") as fh:
            for f in final:
                fh.write(f"{f['rank']}\t{f['phrase']}\t{f['line']}\t{f['source']}: {f['reason']}\t{f.get('gloss', '')}\n")


if __name__ == "__main__":
    main()
