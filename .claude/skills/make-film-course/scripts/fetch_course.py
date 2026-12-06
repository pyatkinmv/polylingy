r"""fetch_course.py [course name or id] [--server URL] [--out base.zip]: downloads the course as the server holds it (the catalog is open, no sign-in)
and prints its units, topic counts, ids and version. The zip is the base for add_unit.py: the new unit is added to it and every old id stays.
Default: course "Movies English", server https://polylingy.com, output base.zip in the current folder."""
import json
import sys
import urllib.request
import zipfile

args = sys.argv[1:]


def opt(name, default):
    if name in args:
        i = args.index(name)
        v = args[i + 1]
        del args[i:i + 2]
        return v
    return default


server = opt("--server", "https://polylingy.com").rstrip("/")
out = opt("--out", "base.zip")
key = args[0] if args else "Movies English"


def get(url):
    # Cloudflare in front of the server refuses the default Python agent (403)
    return urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "film-course-kit"}), timeout=600)


catalog = json.load(get(server + "/api/v1/catalog/courses"))["courses"]
hit = [c for c in catalog if key in (c["id"], c["name"])]
if not hit:
    raise SystemExit("not in the catalog: %s; there are: %s" % (key, [c["name"] for c in catalog]))
c = hit[0]
data = get("%s/api/v1/catalog/courses/%s/download" % (server, c["id"])).read()
open(out, "wb").write(data)
course = json.loads(zipfile.ZipFile(out).read("course.json"))
open(out + ".version", "w").write("%s %s" % (c["id"], c["version"]))  # publish.py refuses to publish over a newer version
print("%s  id %s  server version %s  (the file says %s)  -> %s, %.1f MB" % (c["name"], c["id"], c["version"], course.get("version"), out, len(data) / 1e6))
for u in course["units"]:
    print("  unit %-45s id %s  topics %d" % (u["title"], u["id"], len(u["topics"])))
