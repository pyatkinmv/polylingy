"""Builds unit.json and unit.zip of the French unit of the phrase course. python -X utf8 gen_unit.py  (COURSE_TOOLS must be set; NO_SOUND=1 skips ElevenLabs)"""
import json
import os
import sys
import uuid
import zipfile

from phrase_lib import *  # noqa: F401,F403
import phrase_lib

COURSE_ID = str(uuid.uuid5(uuid.NAMESPACE_URL, "polylingy/basic-phrases"))
UNIT_ID = str(uuid.uuid5(uuid.NAMESPACE_URL, "polylingy/basic-phrases/fr"))
UNIT_TITLE = "Français"
UNIT_SUBTITLE = "Французский: первые слова и фразы"
COURSE_NAME = "Слова на каждый день"

for f in sys.argv[1:] or ["topic1.py", "topics_2_4.py", "topics_5_8.py"]:
    exec(open(f, encoding="utf8").read())
TOPICS = [v for k, v in sorted(globals().items()) if k.startswith("t") and k[1:].isdigit() and isinstance(v, dict)]


def images(node):
    if isinstance(node, dict):
        if node.get("type") == "image" or ("src" in node and "alt" in node):
            yield node["src"]
        for v in node.values():
            yield from images(v)
    elif isinstance(node, list):
        for v in node:
            yield from images(v)


def build():
    for t in TOPICS:
        t["id"] = str(uuid.uuid5(uuid.UUID(UNIT_ID), t["title"]))
        for e in t["exercises"]:
            e["id"] = str(uuid.uuid5(uuid.UUID(t["id"]), ekey(e)))
    course = {"id": COURSE_ID, "name": COURSE_NAME, "description": "Самые нужные слова и фразы для общения с людьми: поздороваться, спросить «как дела», поблагодарить, познакомиться, поздравить, переспросить. Каждая тема с озвучкой, диалогами и упражнениями «услышать и выбрать». По одному юниту на язык.", "cover": "images/cover.png",
              "units": [{"id": UNIT_ID, "cover": "images/cover_fr.png", "title": UNIT_TITLE, "subtitle": UNIT_SUBTITLE, "topics": TOPICS}], "version": 8}
    json.dump(course, open("unit.json", "w", encoding="utf8"), ensure_ascii=False, indent=1)
    srcs = sorted(set(images(TOPICS)))
    have = [s for s in srcs if os.path.exists(s)]
    miss = [s for s in srcs if not os.path.exists(s)]
    audio = [a for a in phrase_lib.AUDIO_USED if os.path.exists(a)]
    with zipfile.ZipFile("unit.zip", "w", zipfile.ZIP_DEFLATED) as z:
        z.write("unit.json", "course.json")
        for s in have + audio + ["images/cover.png", "images/cover_fr.png"]:
            z.write(s, s)
    print(f"{len(TOPICS)} topics, {sum(len(t['exercises']) for t in TOPICS)} exercises, {len(have)} pictures (missing: {miss}), {len(audio)} sounds, {phrase_lib.CHARS[0]} new characters voiced")


if __name__ == "__main__":
    build()
