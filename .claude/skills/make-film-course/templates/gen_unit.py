"""gen_unit.py (template): copy to the unit's folder, set UNIT_TITLE and UNIT_SLUG, write the topics as t1, t2 ... and list them in TOPICS.
Run from the unit's folder: python -X utf8 gen_unit.py -> unit.json (a one-unit course for the checks) and unit.zip (with pictures and sounds).
The finished example is calibration/silence-of-the-lambs.md + example/ (how a topic is written: img, tip, kd, film, lines, tq, e_choice, e_match, e_sort, e_order from film_lib.py).
The kit's scripts are found through the environment variable FILM_SCRIPTS (the kit's scripts folder)."""
import json
import os
import sys
import uuid
import zipfile

SK = os.environ.get("FILM_SCRIPTS")  # the kit's scripts folder: export FILM_SCRIPTS=<kit>/scripts
if not SK or not os.path.exists(os.path.join(SK, "film_lib.py")):
    raise SystemExit("Set FILM_SCRIPTS to the scripts folder of the kit (it holds film_lib.py)")
sys.path.insert(0, SK)
TOOLS = os.environ.get("COURSE_TOOLS")  # the scripts folder of the skill course-tools (sound, pictures...): export COURSE_TOOLS=<skills>/course-tools/scripts
if TOOLS:
    sys.path.insert(0, TOOLS)
from film_lib import *  # noqa: E402,F401,F403
import film_lib  # noqa: E402

UNIT_TITLE = "Film Title (1999)"          # the title with the year
UNIT_SLUG = "film-title"                  # the unit id is a uuid5 of this: never change it after the first publication; the film's title in lower-case Latin words joined by hyphens, keeping a leading "the" (the-green-mile)
UNIT_ID = str(uuid.uuid5(uuid.NAMESPACE_URL, "polylingy/movies-english/" + UNIT_SLUG))
NEWS = lambda head, src: {"type": "newspaper", "headline": head, "source": src}  # noqa: E731

# ---- topic 1: word a / word b / word c  (one block per line: see block-menu.md)
# t1 = {"title": "word a / word b / word c", "explanation": {"format": "blocks", "blocks": [...]}, "exercises": [...]}
# stems_only(t1, ["word a", "word b", "word c"])   # fails the build when an option comes from outside the topic

TOPICS = []  # [t1, t2, ...]  (the topic ids and exercise ids come from titles and keys, so a renamed topic starts its progress again)

VOICED_PER_TOPIC = 3  # the first three exercises of a topic are voiced (ElevenLabs); set 0 to skip sound while drafting


def build():
    topics = [arrange(t) for t in TOPICS]
    for t in topics:
        t["id"] = str(uuid.uuid5(uuid.UUID(UNIT_ID), t["title"]))
        for e in t["exercises"]:
            e["id"] = str(uuid.uuid5(uuid.UUID(t["id"]), film_lib.ekey(e)))
    audio, chars = [], 0
    if VOICED_PER_TOPIC and topics:
        import tts_eleven
        os.makedirs("audio", exist_ok=True)
    for t in topics if VOICED_PER_TOPIC else []:
        for e in t["exercises"][:VOICED_PER_TOPIC]:
            lines_ = tts_eleven.text_for(e)
            if not lines_:
                continue
            out = os.path.join("audio", e["id"] + ".mp3")
            chars += tts_eleven.speak_lines(lines_, out)
            e["explanation"]["blocks"][0]["blocks"].append({"type": "track", "title": "Listen", "audio": "audio/" + e["id"] + ".mp3"})
            audio.append(out.replace("\\", "/"))
    print("voiced:", len(audio), "files,", chars, "characters")
    course = {"name": "Movies English", "description": "Words and phrases for understanding a film, one film at a time.",
              "units": [{"id": UNIT_ID, "title": UNIT_TITLE, "topics": topics}], "version": 1}
    json.dump(course, open("unit.json", "w", encoding="utf8"), ensure_ascii=False, indent=1)
    names = sorted({b["src"] for t in topics for b in _images(t)})
    with zipfile.ZipFile("unit.zip", "w", zipfile.ZIP_DEFLATED) as z:
        z.write("unit.json", "course.json")
        for src in names + audio:
            z.write(src, src)
    print(f"{len(topics)} topics, {sum(len(t['exercises']) for t in topics)} exercises, {len(names)} pictures")


def _images(node):
    if isinstance(node, dict):
        if node.get("type") == "image":
            yield node
        for v in node.values():
            yield from _images(v)
    elif isinstance(node, list):
        for v in node:
            yield from _images(v)


if __name__ == "__main__":
    build()
