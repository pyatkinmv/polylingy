"""film_check_course.py: hard checks of the theory of a film course against SKILL.md (section 2). It fails (exit 1) on the first kind of violation, listing all of them.

  python -X utf8 film_check_course.py <film.json> <topic_plan.json> [--full]

Structural checks (always; gen.py runs them and writes no zip when they fail):
  * 4-6 blocks in the theory of a topic;
  * Key Difference, "In the film" (or `no_film_reason` in the plan) and a visual (an image, or `visual_reason` in the plan);
  * a "Phrases" list: at most 5 lines and every word of the topic is in some line;
  * a warning only with `warning_reason`; no two blocks with a table in a row;
  * exercises, quotes, pictures and the plan: see film_check_exercises.py
  * the same skeleton (the sequence of kinds of blocks) in at most 3 topics of the course and never in two topics in a row;
  * every topic that is not `legacy` has `why` (`legacy` topics, made before the check, are exempt from `why` and from the skeleton count only) in the plan: why these blocks (at least 25 characters).
--full also measures the height of the theory of every topic with the real app (FilmShotsUiTest, window 832 wide, answers shown) and requires 750-1400 px.

topic_plan.json: {"<topic title>": {"why": "...", "visual_reason": "...", "warning_reason": "...", "scale_axis": "what one thing the axis measures", "no_film_reason": "...", "legacy": true}}
"""
import json
import os
import re
import subprocess
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import film_check_exercises as check_exercises

MIN_H, MAX_H = 750, 1400
MAX_SAME = 3  # topics with the same skeleton (raised from 2 on the user's remark: do not add blocks only to look different)
CHUNK = 8


def label(b):
    """The kind of a block for the skeleton: image / examples / text / table; a tip by its kind and, for the three standard ones, its title."""
    if b["type"] != "tip":
        return b["type"]
    t = b.get("title", "")
    for std in ("Key Difference", "Phrases to know", "In the film", "In the video"):
        if t == std:
            return "tip:In the film" if std == "In the video" else "tip:" + std
    return "tip:" + b["kind"] + ":custom"


def has_table(b):
    return b["type"] == "table" or any(has_table(x) for x in b.get("blocks", []))


def words_of(title):
    return [w.strip() for w in title.split(" / ")]


def stems(word):
    """Stems of the significant words of a word or phrase (a form or a neighbour of the word still matches: dragged -> drag, lured -> lure)."""
    toks = [t for t in re.findall(r"[\w']+", word.lower()) if len(t) >= 4] or re.findall(r"[\w']+", word.lower())
    return [t[:max(4, len(t) - 3)] if len(t) > 4 else t for t in toks]


def structural(course, plan):
    errors, notes = [], []
    topics = course["units"][0]["topics"]
    skeletons = []
    for t in topics:
        name, p = t["title"], plan.get(t["title"], {})
        errors_all, errors = errors, []
        blocks = t["explanation"]["blocks"]
        labels = [label(b) for b in blocks]
        skeletons.append(tuple(l for l in labels if l not in ("tip:Key Difference", "tip:In the film")))
        if not 4 <= len(blocks) <= 6:
            errors.append(f"{name}: {len(blocks)} blocks (need 4-6)")
        if "tip:Key Difference" not in labels:
            errors.append(f"{name}: no Key Difference")
        if "tip:In the film" not in labels and not p.get("no_film_reason"):
            errors.append(f"{name}: no 'In the film' (and no no_film_reason in the plan)")
        if "image" not in labels and not p.get("visual_reason"):
            errors.append(f"{name}: no visual (and no visual_reason in the plan)")
        for b in blocks:
            if b["type"] == "tip" and b.get("title") == "Phrases to know":
                items = [i["text"].lower() for x in b["blocks"] if x["type"] == "examples" for i in x["items"]]
                if len(items) > 5:
                    errors.append(f"{name}: Phrases has {len(items)} lines (at most 5)")
                for w in words_of(name):
                    if not any(st in i for st in stems(w) for i in items):
                        errors.append(f"{name}: Phrases does not cover the word '{w}' (it must cover all words of the topic)")
            if b["type"] == "tip" and b["kind"] == "warning" and not p.get("warning_reason"):
                errors.append(f"{name}: a warning ('{b['title']}') with no warning_reason in the plan")
        tables = [has_table(b) for b in blocks]
        if any(a and b for a, b in zip(tables, tables[1:])):
            errors.append(f"{name}: two blocks with a table in a row")
        if not p.get("legacy") and "image" in labels and (p.get("visual_kind") not in ("picture", "scheme") or len(p.get("visual_why", "")) < 15):
            errors.append(f"{name}: the plan needs visual_kind ('picture' or 'scheme') and visual_why (the answers to the two questions of SKILL.md)")
        for b in blocks:
            if b["type"] == "image" and re.search(r"scale|dial", b.get("alt", ""), re.I) and not p.get("legacy") and len(p.get("scale_axis", "")) < 8:
                errors.append(f"{name}: the picture is a scale, but the plan has no scale_axis (what ONE thing the axis measures; all words must lie on it, see 03-topics-theory.md)")
        if not p.get("legacy") and len(p.get("why", "")) < 25:
            errors.append(f"{name}: no 'why' in the plan (why these blocks, at least 25 characters)")
        errors_all.extend(errors)
        errors = errors_all
    for i, sk in enumerate(skeletons):
        if plan.get(topics[i]["title"], {}).get("legacy"):
            continue
        same = [topics[j]["title"] for j in range(len(topics)) if j != i and skeletons[j] == sk]
        if i > 0 and skeletons[i - 1] == sk:
            errors.append(f"{topics[i]['title']}: the same skeleton {list(sk)} as the topic before it")
        if len(same) >= MAX_SAME:
            errors.append(f"{topics[i]['title']}: the same skeleton {list(sk)} in {len(same) + 1} topics of the course (at most {MAX_SAME})")
    return sorted(set(errors)), sorted(set(notes))


def heights(course_path, root):
    """Height of the theory of every topic: the real app, each topic cut to its first exercise, 8 topics per run."""
    import zipfile
    from PIL import Image
    here = os.path.dirname(os.path.abspath(course_path))
    course = json.load(open(course_path, encoding="utf8"))
    src = os.path.join(here, "unit.zip")
    topics = course["units"][0]["topics"]
    out = {}
    shots = os.path.join(root, "app", "build", "screenshots")
    for k in range(0, len(topics), CHUNK):
        part = json.loads(json.dumps(course))
        part["units"][0]["topics"] = [dict(t, exercises=t["exercises"][:1]) for t in topics[k:k + CHUNK]]
        zp = os.path.join(here, "_chk.zip")
        with zipfile.ZipFile(zp, "w", zipfile.ZIP_DEFLATED) as z, zipfile.ZipFile(src) as zs:
            z.writestr("course.json", json.dumps(part, ensure_ascii=False))
            for n in zs.namelist():
                if n.startswith(("images/", "audio/")):
                    z.writestr(n, zs.read(n))
        spec = {"zip": zp.replace("\\", "/"), "course": course["name"], "unit": part["units"][0]["title"],
                "shots": [{"name": "_chk", "kind": "admin", "height": 14000, "titles": [t["title"] for t in part["units"][0]["topics"]]}]}
        sp = os.path.join(here, "_chk_spec.json")
        json.dump(spec, open(sp, "w"))
        env = dict(os.environ, FILM_SHOTS=sp.replace("\\", "/"))
        gradle = "gradlew.bat" if os.name == "nt" else "./gradlew"
        r = subprocess.run([os.path.join(root, gradle), ":app:desktopTest", "--tests", "*FilmShotsUiTest*", "--rerun", "-q"], cwd=root, env=env, capture_output=True, text=True)
        if r.returncode:
            raise SystemExit("measuring failed:\n" + r.stdout[-1500:] + r.stderr[-1500:])
        j = json.load(open(os.path.join(shots, "_chk.json")))
        im = Image.open(os.path.join(shots, "_chk.png")).convert("RGB")
        bg = im.getpixel((5, im.height - 1))
        px = im.load()
        last = im.height - 1
        while last > 0 and all(px[x, last] == bg for x in range(0, im.width, 8)):
            last -= 1
        tops = [t for t in j["exercises"] if t > 0] + [last + 24 + 30]
        for i, (title, ts) in enumerate(j["titles"].items()):
            out[title] = round(tops[i + 1] - 24 - 28 - ts[1])
        os.remove(zp)
        os.remove(sp)
    return out


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    course_path, plan_path = args[0], args[1]
    course = json.load(open(course_path, encoding="utf8"))
    plan = json.load(open(plan_path, encoding="utf8")) if os.path.exists(plan_path) else {}
    errors, notes = structural(course, plan)
    here = os.path.dirname(os.path.abspath(course_path))
    ex_errors, ex_notes = check_exercises.run(
        course, plan,
        transcript_path=os.path.join(here, "transcript.txt"),
        calibration_path=os.environ.get("FILM_CALIBRATION"),  # optional: a calibration .json whose planned topics are listed when missing
    )
    errors += ex_errors
    if ex_notes:
        print("Notes (look at them; they do not fail the build):")
        for n in ex_notes:
            print("  ·", n)
    if notes:
        print("Legacy topics (made before the check; not enforced):")
        for n in notes:
            print("  ~", n)
    if "--full" in sys.argv:
        root = os.path.abspath(os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "..", ".."))
        for title, h in heights(course_path, root).items():
            print(f"{h:5d} px  {title}")
            if not MIN_H <= h <= MAX_H:
                errors.append(f"{title}: the theory is {h} px (need {MIN_H}-{MAX_H})")
    if errors:
        print("\nFAILED:")
        for e in errors:
            print(" -", e)
        sys.exit(1)
    print("check_course: ok")


if __name__ == "__main__":
    main()
