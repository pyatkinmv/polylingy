"""Reads the Movies English course out of the installed app's database (read only) into current_db_course.json,
so that its ids can be kept when the course is rebuilt."""
import json
import os
import sqlite3

p = os.path.join(os.environ["LOCALAPPDATA"], "Polylingy data", "polylingy.db")
c = sqlite3.connect("file:" + p.replace(chr(92), "/") + "?mode=ro", uri=True)
cols = [r[1] for r in c.execute("pragma table_info(course_document)")]
print(cols)
for row in c.execute("select * from course_document"):
    d = dict(zip(cols, row))
    body = [v for v in d.values() if isinstance(v, str) and v.startswith("{")]
    if not body:
        continue
    j = json.loads(body[0])
    print(j.get("name"), j.get("id"), j.get("version"))
    if j.get("name") == "Movies English":
        json.dump(j, open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "current_db_course.json"), "w", encoding="utf8"), ensure_ascii=False, indent=1)
        u = j["units"][0]
        print("unit id", u.get("id"))
        for t in u["topics"]:
            print(t["id"], len(t["exercises"]), t["title"][:30])
        print(list(t["exercises"][0].keys()))
