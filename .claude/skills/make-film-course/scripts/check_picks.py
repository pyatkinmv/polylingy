# Film courses only (Movies English and courses made with .claude/skills/make-film-course). Not for the Buryat course or any other: it is kept apart on purpose.
"""check_picks.py <list.tsv> [N ...]: how many of the words chosen for the first film a ranked list covers in its first N items (the check of the selection method).

The list is `rank<TAB>phrase<TAB>line` per row (merge.py --merged writes it; the reader's own tables work too after `cut -f1-3`). The words are those of
calibration/you-can-see-everything-selection.json: groups 1, 2, 3 (priorities, not good and bad) and the words already in the course. A word counts as found
when a phrase of the list holds all its content words (one word: that word). Only for the first film; a new film has no such list.
"""
import json
import os
import sys

import spacy

HERE = os.path.dirname(os.path.abspath(__file__))
CAL = os.path.join(HERE, "..", "calibration", "you-can-see-everything-selection.json")
TINY = set("a an the of to it you he she they we i my your his her their that this these those for with at by from and or".split())
GENERIC = {"someone", "something", "be", "figure", "construction", "advice", "mistaken"}
nlp = spacy.load("en_core_web_md")


def core(text):
    return {t.lemma_.lower() for t in nlp(text.replace("(2)", "")) if t.is_alpha and t.lemma_.lower() not in TINY} - GENERIC


def covers(pick, target):
    if not target or not pick:
        return False
    return bool(target & pick) if len(target) == 1 else len(target & pick) >= 2


def main():
    rows = [l.rstrip("\n").split("\t") for l in open(sys.argv[1], encoding="utf8") if l.strip()]
    picks = sorted((int(r[0]) if r[0].isdigit() else i + 1, r[1]) for i, r in enumerate(rows))
    ks = [int(x) for x in sys.argv[2:]] or [100, 200, 300, 400, 10 ** 6]
    d = json.load(open(CAL, encoding="utf8"))["iteration_1_words"]
    known = [(str(p["group"]), p["phrase"], p["teach"]) for p in d["picked_by_the_user"]] + [("course", c["word"], [c["word"]]) for c in d["already_in_the_course_group_1"]]
    targets = [(g, p, [core(f) for f in [p] + list(forms)]) for g, p, forms in known]
    pcore = [core(p) for _, p in picks]
    for K in ks:
        by = {}
        for g, p, tcs in targets:
            hit = any(covers(pc, tc) for pc in pcore[:K] for tc in tcs)
            by.setdefault(g, [0, 0])
            by[g][0] += hit
            by[g][1] += 1
        print(f"first {K if K < 10 ** 6 else 'all'} ({min(K, len(picks))} items): {sum(v[0] for v in by.values())} of {len(targets)}   " + "   ".join(f"{g}: {v[0]}/{v[1]}" for g, v in sorted(by.items())))
    print("not found:", "; ".join(f"{p} [{g}]" for g, p, tcs in targets if not any(covers(pc, tc) for pc in pcore for tc in tcs)))


if __name__ == "__main__":
    main()
