"""add_unit.py <version> <course so far .zip>: puts the unit of unit.json (the folder of the new film) after the units of the course so far (a zip with course.json, images/, audio/),
sets the given version (it must be higher than the installed one) and writes course_next.zip with the pictures and sounds of all units.
The ids of the first unit stay as they are; the ids of the new unit are stable (uuid5 of the unit and the topic)."""
import json
import sys
import zipfile

SRC = sys.argv[2]  # the course so far: the zip of the previous film, or of the installed course
version = int(sys.argv[1])
course = json.loads(zipfile.ZipFile(SRC).read("course.json"))
unit2 = json.load(open("unit.json", encoding="utf8"))["units"][0]
course["units"] = [u for u in course["units"] if u["title"] != unit2["title"]] + [unit2]
course["version"] = version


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
print("units:", [(u["title"], len(u["topics"])) for u in course["units"]], "version", course["version"])
