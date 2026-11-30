# Film courses only (Movies English and courses made with .claude/skills/make-film-course). Not for the Buryat course or any other: it is kept apart on purpose.
"""suggest.py: the program's half of the candidate list (a library for merge.py; it has no command line of its own).

`prepare(transcript, calibration)` parses every line with spaCy and finds the items: single words, phrasal verbs, verb + object, verb + object + particle, compounds,
adjective + noun, preposition + noun, "ain't". `features` gives each item numbers: how common its words are, how many senses, part of speech, kind of item, how often
it stands in the film, whether WordNet knows the phrase, a light verb with a concrete noun (put a pin), prefixes and endings. No topic features (the subject of one
film does not carry over to another) and no position in the film. `known_targets` reads the words chosen for the first film (calibration/…-selection.json: groups 1, 2 and
the words already in the course; the groups are priorities, not good and bad). merge.py trains a random forest on them and ranks every item of a new transcript.
"""
import json
import os
import re
import sys
from collections import defaultdict

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import spacy  # noqa: E402
from nltk.corpus import wordnet as wn  # noqa: E402
from wordfreq import zipf_frequency  # noqa: E402

CAL = os.path.join(HERE, "..", "calibration", "you-can-see-everything-selection.json")
SPEAKER = re.compile(r"^[A-Z][A-Z .'-]{1,24}:")
PARTICLES = {"up", "off", "out", "down", "in", "on", "away", "along", "back", "over", "through", "together", "around", "apart", "aside", "under", "behind"}
LIGHT = {"put", "take", "make", "get", "go", "let", "come", "give", "have", "do", "keep", "hold", "set", "turn", "bring", "run", "pay", "hit", "break", "cut", "drop", "stand"}
TINY = set("a an the of to it you he she they we i my your his her their that this these those for with at by from and or".split())
PROFANITY = set("fuck fucking shit shitty bullshit bitch bastard asshole dick pussy cunt damn goddamn crap".split())
GENERIC = {"someone", "something", "be", "figure", "construction", "advice", "mistaken"}
AINT = "ain't"
KINDS = ["word", "phrasal", "verb+prep", "verb+object", "compound", "adj+noun", "prep+noun", "verb+obj+part", AINT]
CONCRETE = ("noun.artifact", "noun.object", "noun.body", "noun.food", "noun.plant", "noun.animal")


def items_of(doc):
    """(kind, key, tokens, pos, token indexes in the doc) for every item of one parsed line."""
    out = []
    for t in doc:
        if t.is_punct or t.is_space:
            continue
        low = t.text.lower().replace("’", "'")
        lem = t.lemma_.lower()
        if t.pos_ in ("NOUN", "VERB", "ADJ", "ADV") and t.lemma_.isalpha() and len(t.lemma_) >= 4 and not t.is_stop and not t.ent_type_ and lem not in PROFANITY:
            out.append(("word", lem, (lem,), t.pos_, (t.i,)))
        if low == AINT:
            out.append((AINT, AINT, (AINT,), "AUX", (t.i,)))
        if t.pos_ == "VERB":
            for c in t.children:
                cl = c.lemma_.lower()
                if c.dep_ == "prt" or (c.dep_ in ("prep", "advmod") and cl in PARTICLES):
                    out.append(("phrasal" if c.dep_ != "prep" else "verb+prep", f"{lem} {cl}", (lem, cl), "VERB", (t.i, c.i)))
                if c.dep_ == "dobj" and c.pos_ == "NOUN" and c.lemma_.isalpha() and not c.ent_type_:
                    out.append(("verb+object", f"{lem} {cl}", (lem, cl), "VERB", (t.i, c.i)))
                    for d in t.children:
                        dl = d.lemma_.lower()
                        if d is not c and (d.dep_ == "prt" or (d.dep_ in ("prep", "advmod") and dl in PARTICLES)):
                            out.append(("verb+obj+part", f"{lem} {cl} {dl}", (lem, cl, dl), "VERB", (t.i, c.i, d.i)))
        if t.dep_ == "compound" and t.head.pos_ == "NOUN" and t.lemma_.isalpha() and not t.ent_type_:
            h = t.head.lemma_.lower()
            out.append(("compound", f"{lem} {h}", (lem, h), "NOUN", (t.i, t.head.i)))
        if t.dep_ == "amod" and t.head.pos_ == "NOUN" and t.lemma_.isalpha() and not t.ent_type_ and not t.is_stop:
            h = t.head.lemma_.lower()
            out.append(("adj+noun", f"{lem} {h}", (lem, h), "NOUN", (t.i, t.head.i)))
        if t.pos_ == "ADP" and lem in PARTICLES:
            for c in t.children:
                if c.dep_ == "pobj" and c.pos_ == "NOUN" and c.lemma_.isalpha():
                    cl = c.lemma_.lower()
                    out.append(("prep+noun", f"{lem} {cl}", (lem, cl), "NOUN", (t.i, c.i)))
    return out


def features(agg):
    keys = list(agg)
    rows = []
    for k in keys:
        e = agg[k]
        toks = e["toks"]
        z = [zipf_frequency(t, "en") for t in toks]
        syn = [len(wn.synsets(t)) for t in toks]
        mwe = 1.0 if len(toks) > 1 and wn.synsets("_".join(toks)) else 0.0
        first = toks[0]
        concrete = 0.0
        if e["kind"] in ("verb+object", "verb+obj+part") and len(toks) > 1:
            ss = wn.synsets(toks[1], pos="n")
            concrete = float(bool(ss) and ss[0].lexname() in CONCRETE)
        rows.append([min(z), max(z), np.mean(z), min(syn), np.log1p(max(syn)), np.log1p(e["count"]), len(toks), mwe, float(first in LIGHT),
                     float(2.7 <= min(z) <= 5.0), float(e["pos"] == "VERB"), float(e["pos"] == "ADJ"), float(e["pos"] == "NOUN"), float(e["pos"] == "ADV"),
                     float(len(first) >= 7), concrete, float(len(toks) > 1 and first in LIGHT and concrete),
                     float(len(toks) > 1 and max(z) - min(z) > 1.5), float(e["count"] == 1)] + [float(e["kind"] == x) for x in KINDS] +
                    [float(any(x.endswith("ed") for x in toks)), float(any(x.endswith("ing") for x in toks)), float(any(x.endswith("ly") for x in toks)),
                     float(any(x.startswith(("un", "in", "im", "dis", "re", "over", "under")) for x in toks)),
                     float(any(x.endswith(("ate", "ive", "ous", "ible", "able", "tion", "ent", "ant", "al")) for x in toks)), float(any(len(x) >= 9 for x in toks))])
    X = np.array(rows)
    return keys, (X - X.mean(0)) / (X.std(0) + 1e-9)


def known_targets(path):
    d = json.load(open(path, encoding="utf8"))["iteration_1_words"]
    out = [(p["phrase"], p["teach"]) for p in d["picked_by_the_user"] if str(p["group"]) in ("1", "2")]
    out += [(c["word"], [c["word"]]) for c in d["already_in_the_course_group_1"]]
    return out


def prepare(src, cal):
    """Parse the transcript and label the items: returns lines, clean lines, items, items per line, keys, features, items of each known target."""
    nlp = spacy.load("en_core_web_md")

    def core_of(form):
        return [t.lemma_.lower() for t in nlp(form.replace("(2)", "")) if t.is_alpha and t.lemma_.lower() not in TINY]

    lines = []
    for raw in open(src, encoding="utf8").read().splitlines():
        line = raw.strip().replace("’", "'")
        if line:
            lines.append(line)
    clean = [SPEAKER.sub("", l).strip() for l in lines]
    agg, per_line = {}, defaultdict(list)
    for li, doc in enumerate(nlp.pipe(clean, batch_size=64)):
        for kind, key, toks, pos, idx in items_of(doc):
            e = agg.setdefault((kind, key), {"kind": kind, "key": key, "toks": toks, "pos": pos, "count": 0})
            e["count"] += 1
            per_line[li].append(((kind, key), [(doc[i].idx, doc[i].idx + len(doc[i].text)) for i in idx]))
    keys, X = features(agg)
    target_items = []
    for phrase, forms in known_targets(cal):
        pool = set()
        singles = set()
        for f in [phrase] + list(forms):
            c = core_of(f)
            pool |= set(c)
            pool |= {w.lower() for w in re.sub(r"[()]", " ", f).split() if w.isalpha() and w.lower() not in TINY}
            if len(c) == 1:
                singles |= {c[0], f.lower()}
        pool -= GENERIC
        mine = set()
        for k, e in agg.items():
            toks = set(e["toks"])
            if e["kind"] in ("word", AINT):
                if toks & singles:
                    mine.add(k)
            elif len(toks) >= 2 and toks <= pool:
                mine.add(k)
        target_items.append(mine)
    return lines, clean, agg, per_line, keys, X, target_items, nlp
