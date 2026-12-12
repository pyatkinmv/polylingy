r"""extract_ids.py [course name] [data dir]: reads a course out of the installed app's database (read only) into current_db_course.json (in the current folder),
so that its ids can be kept when the course is rebuilt (see 08-environment.md). The course name is required.
Data dir (where polylingy.db lies): the argument, or the environment variable POLYLINGY_DATA, or the app's default for this system:
Windows %LOCALAPPDATA%\Polylingy data; macOS ~/Library/Application Support/Polylingy data."""
import json
import os
import sqlite3
import sys


def data_dir():
    if len(sys.argv) > 2:
        return sys.argv[2]
    if os.environ.get("POLYLINGY_DATA"):
        return os.environ["POLYLINGY_DATA"]
    if sys.platform == "win32":
        return os.path.join(os.environ["LOCALAPPDATA"], "Polylingy data")
    if sys.platform == "darwin":
        return os.path.expanduser("~/Library/Application Support/Polylingy data")
    raise SystemExit("Set POLYLINGY_DATA or pass the data dir: the app is built for Windows and macOS only")


if len(sys.argv) < 2:
    raise SystemExit("name of the course is required")
name = sys.argv[1]
p = os.path.join(data_dir(), "polylingy.db")
c = sqlite3.connect("file:" + p.replace(chr(92), "/") + "?mode=ro", uri=True)
cols = [r[1] for r in c.execute("pragma table_info(course_document)")]
for row in c.execute("select * from course_document"):
    d = dict(zip(cols, row))
    body = [v for v in d.values() if isinstance(v, str) and v.startswith("{")]
    if not body:
        continue
    j = json.loads(body[0])
    print(j.get("name"), j.get("id"), "version", j.get("version"), "units", [u["title"] for u in j.get("units", [])])
    if j.get("name") == name:
        json.dump(j, open("current_db_course.json", "w", encoding="utf8"), ensure_ascii=False, indent=1)
        print("written current_db_course.json")
