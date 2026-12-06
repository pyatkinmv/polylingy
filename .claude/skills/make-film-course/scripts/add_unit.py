"""add_unit.py <course so far .zip>: puts the unit of unit.json (the folder of the new film) after the units of the course so far
(the zip from fetch_course.py) and writes course_next.zip with the pictures and sounds of all units.
The ids of the old units stay as they are; the ids of the new unit are stable (uuid5 of the unit and the topic).
The version is not set: the server gives the next one when the course is published.
It also lists what the file loses compared with the course so far (ids of units, topics, exercises): the server asks for a confirmation code for those."""
import json
import sys
import zipfile

SRC = sys.argv[1]  # the course so far: fetch_course.py's base.zip
course = json.loads(zipfile.ZipFile(SRC).read("course.json"))
unit2 = json.load(open("unit.json", encoding="utf8"))["units"][0]
before = course
course = json.loads(json.dumps(before))
course["units"] = [u for u in course["units"] if u["title"] != unit2["title"] and u["id"] != unit2["id"]] + [unit2]


def ids(c):
    out = set()
    for u in c["units"]:
        out.add(u["id"])
        for t in u["topics"]:
            out.add(t["id"])
            for e in t.get("exercises", []):
                out.add(e["id"])
    return out


lost = ids(before) - ids(course)
if lost:
    print("WARNING: %d ids of the course so far are not in the new file (progress on them is lost; the server will ask for a code):" % len(lost))
    old_unit = [u for u in before["units"] if u["title"] == unit2["title"] or u["id"] == unit2["id"]]
    print("  the unit is replaced:" if old_unit else "  something else was dropped", [u["title"] for u in old_unit])


def images(node):
    if isinstance(node, dict):
        if node.get("type") == "image":
            yield node["src"]
        for v in node.values():
            yield from images(v)
    elif isinstance(node, list):
        for v in node:
            yield from images(v)


names = zipfile.ZipFile(SRC).namelist()
with zipfile.ZipFile("course_next.zip", "w", zipfile.ZIP_DEFLATED) as z, zipfile.ZipFile(SRC) as zs:
    z.writestr("course.json", json.dumps(course, ensure_ascii=False))
    for n in names:
        if n != "course.json":
            z.writestr(n, zs.read(n))
    for n in zipfile.ZipFile("unit.zip").namelist():
        if n.startswith("audio/"):
            assert n not in names, "name taken: " + n
            z.writestr(n, zipfile.ZipFile("unit.zip").read(n))
    for path in sorted(set(images(unit2))):
        assert path not in names, "name taken: " + path
        z.write(path, path)
print("units:", [(u["title"], len(u["topics"])) for u in course["units"]])
print("ids kept: %d of %d, new: %d" % (len(ids(before) & ids(course)), len(ids(before)), len(ids(course) - ids(before))))
