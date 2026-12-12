"""film_subset3.py <in.zip> <out.zip> <group>: the course with only the sample topics of a group (A or B) and only the picked exercises of each,
in the order of PICKS, so before/after screenshots show the same exercises."""
import json
import sys
import zipfile

GROUPS = {
    "A": {
        "convict": ["on four counts of fraud", "\"indict\"", "a grand jury\"", "bakery owner"],
        "guarded": ["cryptic|vague|guarded}} crossword", "\"guarded\", \"careful", "\"optimism\", \"welcome\"", "text from Max"],
    },
    "B": {
        "put a pin": ["ton of calls", "\"put a pin in it\", \"pause", "we will come back", "office move"],
        "stir": ["Pour the eggs", "\"Rain beat against the window.\"", "porridge so it doesn't stick\"", "soup keeps sticking"],
    },
}

src, out, group = sys.argv[1], sys.argv[2], sys.argv[3]
zin = zipfile.ZipFile(src)
c = json.loads(zin.read("course.json"))
topics = []
for prefix, picks in GROUPS[group].items():
    for t in c["units"][0]["topics"]:
        if t["title"].startswith(prefix):
            chosen = []
            for p in picks:
                hit = [e for e in t["exercises"] if p in json.dumps(e, ensure_ascii=False) and e not in chosen]
                if hit:
                    chosen.append(hit[0])
                else:
                    print("NOT FOUND", prefix, repr(p))
            topics.append(dict(t, exercises=chosen))
c["units"][0]["topics"] = topics
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
    z.writestr("course.json", json.dumps(c, ensure_ascii=False))
    for n in zin.namelist():
        if n != "course.json":
            z.writestr(n, zin.read(n))
print([len(t["exercises"]) for t in topics], "->", out)
