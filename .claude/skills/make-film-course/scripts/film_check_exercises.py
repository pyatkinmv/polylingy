"""film_check_exercises.py: hard checks of the exercises, the quotes and the plan of a film course (used by film_check_course.py; SKILL.md sections 1 to 3).

For topics that are not `legacy` in the plan every finding is an error; for legacy topics it is a note.

Exercises
  * 10 to 15 exercises; at least 10 plain "choose" ones; a match, a sort, an order and a talk with several blanks;
  * every exercise has a "Why this answer" explanation;
  * the first exercise carries the film's line in its own form (a bold word of "In the film" is in it);
  * at most 4 words in the title of a topic;
  * an article before a blank must not tell the answer (`an {{ambush|ploy}}`: the options start differently);
  * the right answer must not stand in the sentence outside the blank (a word of 4 letters or more).
Quotes ("In the film", with the transcript)
  * a quote is verbatim from the transcript (found in it) and does not begin with a speaker's label; one that begins in lower case is a note;
  * a quote from the last tenth of the film is flagged for a spoiler check (a note, never an error).
Visuals
  * more than one picture or scheme in the theory needs `second_visual_reason` in the plan.
Plan
  * the topics of the calibration file (`calibration/*.json`, iteration 2) that are not in the course are listed.
"""
import json
import os
import re

SPOILER_FROM = 0.90


def words_of(title):
    return [w.strip() for w in title.split(" / ")]


def plain_blank_count(text):
    return len(re.findall(r"\{\{(.*?)\}\}", text))


def is_plain_choice(e):
    return e["type"] == "choice" and "look" not in e and sum(plain_blank_count(i["text"]) for i in e["items"]) == 1


def is_talk(e):
    return e["type"] == "choice" and sum(plain_blank_count(i["text"]) for i in e["items"]) > 1


def has_why(e):
    ex = e.get("explanation") or {}
    for b in ex.get("blocks", []):
        if b.get("type") == "tip" and b.get("title") == "Why this answer":
            return True
    return False


def film_bold_words(topic):
    out = []
    for b in topic["explanation"]["blocks"]:
        if b.get("type") == "tip" and b.get("title") in ("In the film", "In the video"):
            for x in b["blocks"]:
                if x.get("type") == "examples":
                    for it in x["items"]:
                        out += [m.lower() for m in re.findall(r"\*\*(.+?)\*\*", it["text"])]
    return out


def text_of_exercise(e):
    parts = [e.get("instruction", "")]
    for it in e.get("items", []):
        parts.append(it["text"])
    return " ".join(parts)


def vowel_start(option):
    o = option.strip().lower()
    return bool(o) and o[0] in "aeiou"


STOP = {"them", "this", "that", "with", "from", "they", "have", "been", "were", "will", "what", "your", "their", "there", "than", "then", "when", "also", "only", "just", "very", "some", "more", "most", "into", "about", "over", "were", "does"}


def stem4(word):
    """The first word of 4 letters or more that is not a common little word, cut a little (so a form of it still matches)."""
    toks = [t for t in re.findall(r"[a-z']+", word.lower()) if len(t) >= 4 and t not in STOP]
    return toks[0][:max(4, len(toks[0]) - 3)] if toks else None


def exercise_findings(t):
    f = []
    ex = t["exercises"]
    if not 10 <= len(ex) <= 15:
        f.append(f"{len(ex)} exercises (need 10-15)")
    plain = sum(1 for e in ex if is_plain_choice(e))
    if plain < 10:
        f.append(f"only {plain} plain 'choose' exercises (need at least 10)")
    for kind in ("match", "sort", "order"):
        if not any(e["type"] == kind for e in ex):
            f.append(f"no '{kind}' exercise")
    if not any(is_talk(e) for e in ex):
        f.append("no talk with several blanks")
    for n, e in enumerate(ex, 1):
        if not has_why(e):
            f.append(f"exercise {n}: no 'Why this answer' explanation")
    bold = film_bold_words(t)
    if bold and ex:
        first = text_of_exercise(ex[0]).lower().replace("’", "'")
        firsts = [re.findall(r"[a-z']+", w.replace("’", "'"))[:1] for w in bold]
        if not any((f and f[0] in first) or (stem4(w) and stem4(w) in first) for f, w in zip(firsts, bold)):
            f.append("the first exercise does not carry the film's line in its own form (no bold word of 'In the film' in it)")
    if len(words_of(t["title"])) > 4:
        f.append(f"{len(words_of(t['title']))} words in the title (at most 4)")
    for n, e in enumerate(ex, 1):
        if e["type"] != "choice":
            continue
        for it in e["items"]:
            text = it["text"]
            for m in re.finditer(r"(?:^|\s)(an?)\s*\{\{(.*?)\}\}", text, re.I):
                opts = m.group(2).split("|")
                if len({vowel_start(o) for o in opts}) > 1:
                    f.append(f"exercise {n}: the article '{m.group(1)}' before the blank tells the answer ({' / '.join(opts)})")
            outside = re.sub(r"\{\{.*?\}\}", " ", text).lower() + " " + e.get("instruction", "").lower()
            for m in re.finditer(r"\{\{(.*?)\}\}", text):
                right = m.group(1).split("|")[0]
                st = stem4(right)
                if st and re.search(r"" + re.escape(st), outside):
                    f.append(f"exercise {n}: the right answer '{right}' stands in the sentence outside the blank")
    return f


def norm(s):
    return re.sub(r"\s+", " ", s.replace("’", "'").replace("“", '"').replace("”", '"')).strip()


def quote_findings(t, transcript):
    f, notes = [], []
    if transcript is None:
        return f, notes
    flat = norm(transcript).lower()
    n = len(flat)
    for b in t["explanation"]["blocks"]:
        if b.get("type") == "tip" and b.get("title") in ("In the film", "In the video"):
            for x in b["blocks"]:
                if x.get("type") != "examples":
                    continue
                for it in x["items"]:
                    q = norm(it["text"].replace("**", ""))
                    if not q:
                        continue
                    if q[0].islower():
                        notes.append(f"quote begins in lower case (a cut in the middle of a sentence; check it reads well): '{q[:40]}'")
                    if re.match(r"[A-Z][A-Z .]+:", q):
                        f.append(f"quote begins with a speaker's label: '{q[:40]}'")
                    at = flat.find(q.lower().rstrip(" .,;–-"))
                    if at < 0:
                        f.append(f"quote is not in the transcript: '{q[:50]}'")
                    elif at / n >= SPOILER_FROM:
                        notes.append(f"quote from the last tenth of the film (spoiler check): '{q[:50]}'")
    return f, notes


def image_findings(t, p):
    imgs = sum(1 for b in t["explanation"]["blocks"] if b.get("type") == "image")
    if imgs > 1 and not p.get("second_visual_reason"):
        return [f"{imgs} pictures or schemes in the theory (one is enough; a second needs second_visual_reason in the plan)"]
    return []


def plan_coverage(course, calibration_path):
    if not calibration_path or not os.path.exists(calibration_path):
        return []

    def key(title):
        t = re.sub(r"\(.*?\)", "", title)
        return frozenset(w.strip(" []").lower() for w in t.split("/") if w.strip(" []"))

    planned = json.load(open(calibration_path, encoding="utf8"))["iteration_2_topics"]["topics"]
    have = {key(t["title"]) for t in course["units"][0]["topics"]}
    missing = []
    for t in planned:
        title = " / ".join(w["text"] for w in t["words"])
        if key(title) not in have:
            missing.append(title)
    return [f"plan: {len(planned) - len(missing)} of {len(planned)} topics of the calibration are in the course" + (f"; not in the course: {', '.join(missing)}" if missing else "")]


def run(course, plan, transcript_path=None, calibration_path=None):
    """Returns (errors, notes) for the exercises, quotes, pictures and plan of every topic."""
    transcript = open(transcript_path, encoding="utf8").read() if transcript_path and os.path.exists(transcript_path) else None
    errors, notes = [], []
    for t in course["units"][0]["topics"]:
        p = plan.get(t["title"], {})
        found = [f"{t['title']}: {x}" for x in exercise_findings(t)] + [f"{t['title']}: {x}" for x in image_findings(t, p)]
        qf, qn = quote_findings(t, transcript)
        found += [f"{t['title']}: {x}" for x in qf]
        (notes if p.get("legacy") else errors).extend(found)
        notes += [f"{t['title']}: {x}" for x in qn]
    notes += plan_coverage(course, calibration_path)
    return errors, notes
