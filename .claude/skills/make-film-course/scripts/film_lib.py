"""Helpers for building a film course (unit = one film). Import them in the generator of a course:

    from film_lib import *

Everything here is plain dicts of the course format (07-course-format.md of the kit); nothing is invented. The generator of a film's unit (templates/gen_unit.py) is built on these functions."""
import json
import os
import re
import uuid

from film_ipa import ipa, phrase  # American IPA from CMUdict; see film_ipa.py

# ------------------------------------------------------------------ blocks of theory
def T(t):
    return {"type": "text", "text": t}


def tip(kind, title, *blocks):
    """A plate. kind: rule (green, the Key Difference), note, tip (green), fact (blue: used only for 'Why this answer'),
    warning (amber: a real mistake or a rude word), culture (terracotta: 'In the film')."""
    return {"type": "tip", "kind": kind, "title": title, "blocks": list(blocks)}


def ex(*items):
    return {"type": "examples", "items": [{"text": i} for i in items]}


def short(*items):
    """A short list, one line per item: '**phrase**: what it means'. Phrases are a list, never a table."""
    return {"type": "examples", "items": [{"text": i} for i in items]}


def lines(*pairs):
    """Film lines: the quote with the word in bold, and under it, small and grey, what it shows."""
    return {"type": "examples", "items": [{"text": q, "translation": g} for q, g in pairs]}


def _image_info():
    """image_info.json of the work folder (written by pictures.py and strips.py): what is on a picture and how it was made."""
    import json
    import os
    p = os.path.join(os.getcwd(), "image_info.json")
    return json.load(open(p, encoding="utf8")) if os.path.exists(p) else {}


def img(name, alt, size="medium", caption=None):
    d = {"type": "image", "src": f"images/{name}.png", "alt": alt, "size": size}
    if caption:
        d["caption"] = caption
    info = _image_info().get(name, {})
    for k in ("description", "made"):
        if info.get(k):
            d[k] = info[k][:2000]
    return d


def table(head, rows):
    return {"type": "table", "head": head, "rows": rows, "appearance": {"widthOfTable": "fullWidth", "headerRow": "highlighted"}}


def film(title, *blocks):
    """The 'In the film' plate (terracotta)."""
    return tip("culture", title, *blocks)


def kd(n, word, gloss, ipa_text=None):
    """One line of Key Difference: the word marked with its tone n (1-5), its American IPA, what it means. A mark gives each word its own colour."""
    return T("=={" + str(n) + "}" + word + "== " + (ipa_text or ipa(word)) + ": " + gloss)


# ------------------------------------------------------------------ the film's lines
def tq(sub, word=None, cut=None, start=None, transcript="transcript.txt"):
    """A line of the transcript that contains `sub`, verbatim (curly apostrophes made straight); `word` is put in bold;
    `start` / `cut` trim the line to a part of it. Raises when the line is not there: no quote from memory."""
    for line in open(transcript, encoding="utf8").read().split("\n"):
        if sub in line:
            line = line.strip().replace("’", "'")
            if start and start in line:
                line = line[line.index(start):]
            if cut:
                line = line[:line.index(cut) + len(cut)].rstrip(",") if cut in line else line
            word = word.replace("’", "'") if word else word
            return line.replace(word, "**" + word + "**", 1) if word else line
    raise AssertionError("not in the transcript: " + sub)


# ------------------------------------------------------------------ exercises (click only: choice, match, sort, order)
def paras(*texts):
    """The explanation of an exercise: a blue block ('fact') titled 'Why this answer'; strings become paragraphs, dicts are blocks kept as they are
    (a picture can sit inside). It explains THIS answer: which words of the sentence point to it, why the nearest other option does not fit here."""
    return {"format": "blocks", "blocks": [{"type": "tip", "kind": "fact", "title": "Why this answer", "blocks": [T(t) if isinstance(t, str) else t for t in texts]}]}


def e_choice(instr, text, *why, look=None):
    """One sentence with blanks {{right|other|other}}: the FIRST option is the right one (the app shuffles them). Options only from the words of the topic."""
    e = {"type": "choice", "instruction": instr, "items": [{"text": text}], "explanation": paras(*why)}
    if look:
        e["look"] = look
    return e


def e_match(instr, pairs, *why):
    return {"type": "match", "instruction": instr, "pairs": pairs, "explanation": paras(*why)}


def e_sort(instr, groups, *why):
    return {"type": "sort", "instruction": instr, "groups": [{"title": t, "items": i} for t, i in groups], "explanation": paras(*why)}


def e_order(instr, parts, *why):
    return {"type": "order", "instruction": instr, "items": [{"parts": parts}], "explanation": paras(*why)}


def stems_only(t, stems):
    """Every option of every choice of the topic must contain a word (a stem of it) of the topic: nothing from outside, or the build fails."""
    for e in t["exercises"]:
        if e["type"] != "choice":
            continue
        for it in e["items"]:
            for blank in re.findall(r"\{\{(.*?)\}\}", it["text"]):
                for opt in blank.split("|"):
                    assert any(st in opt.lower() for st in stems), (t["title"], opt)


def arrange(t):
    """The first exercise (a plain choice with the film's line) stays first; the special ones (match, sort, order, talks with several gaps,
    a clipping) are spread so that no more than two plain choices come in a row, and there are more plain ones towards the end."""
    ex_ = t["exercises"]

    def special(e):
        return e["type"] != "choice" or "look" in e or sum(i["text"].count("{{") for i in e["items"]) > 1

    first, rest = ex_[0], ex_[1:]
    spec = [e for e in rest if special(e)]
    simple = [e for e in rest if not special(e)]
    m = len(spec)
    gaps = [1]
    left = len(simple) - 1
    base, extra = divmod(left, m)
    gaps += [base] * (m - extra) + [base + 1] * extra
    assert max(gaps) <= 2, (t["title"], gaps)
    out = [first]
    si = iter(simple)
    for k in range(m + 1):
        for _ in range(gaps[k]):
            out.append(next(si))
        if k < m:
            out.append(spec[k])
    t["exercises"] = out
    return t


# ------------------------------------------------------------------ ids: the progress is tied to them
def ekey(e):
    """A key of an exercise that survives a rewrite of its options and explanation: the sentence with every blank replaced by its right answer."""
    def blanks(tx):
        return re.sub(r"\{\{(.*?)\}\}", lambda m: m.group(1).split("|")[0], tx)

    if e["type"] == "choice":
        return "C|" + ";".join(blanks(i["text"]) for i in e["items"])
    if e["type"] == "match":
        return "M|" + ";".join(json.dumps(p[0], ensure_ascii=False) for p in e["pairs"])
    if e["type"] == "sort":
        return "S|" + ";".join(g["title"] + ":" + ",".join(g["items"]) for g in e["groups"])
    if e["type"] == "order":
        return "O|" + ";".join(i.get("answer") or "/".join(i["parts"]) for i in e["items"])
    return e["type"] + "|" + json.dumps(e, ensure_ascii=False)[:80]


def apply_ids(course, base_path):
    """Give the course, its unit, topics and exercises the ids they have in the app (base_path = the course read out of the app's database by
    extract_ids.py), so that 'Update from file' keeps the progress. New exercises get a stable id of their own (uuid5 of the topic id and the key)."""
    if not os.path.exists(base_path):
        return
    base = json.load(open(base_path, encoding="utf8"))
    course["id"] = base["id"]
    bu = base["units"][0]
    course["units"][0]["id"] = bu["id"]
    btopics = {t["title"]: t for t in bu["topics"]}
    for t in course["units"][0]["topics"]:
        bt = btopics.get(t["title"])
        if bt is None:
            t["id"] = str(uuid.uuid5(uuid.UUID(bu["id"]), t["title"]))
            for e in t["exercises"]:
                e["id"] = str(uuid.uuid5(uuid.UUID(t["id"]), ekey(e)))
            continue
        t["id"] = bt["id"]
        known = {}
        for e in bt["exercises"]:
            known.setdefault(ekey(e), e["id"])
        used = set()
        for e in t["exercises"]:
            k = ekey(e)
            if k in known and known[k] not in used:
                e["id"] = known[k]
            else:
                e["id"] = str(uuid.uuid5(uuid.UUID(t["id"]), k))
            used.add(e["id"])
