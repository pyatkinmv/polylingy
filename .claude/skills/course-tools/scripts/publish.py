r"""publish.py <course.zip|course.json> [--server URL] [--session FILE] [--code CODE] [--dry]: sends a course to the catalog (PUT /api/v1/publish).
The session token is read from the file `publisher-session.txt` written by `./gradlew :client:signIn -Pserver=https://polylingy.com`
(searched in: --session, env POLYLINGY_SESSION, the current folder, the data folder of the app run from sources). The token is never printed.
Answers: 201 a new version (the server numbered it); 200 nothing changed; 409 ids that learners' progress relies on are missing: the report is printed
with a one-time code, repeat with --code <code> only if the loss is meant; 422 the file does not read (the problems are listed); 403 the account's role has no right to publish (it must be `admin`).
A file over 100 MB cannot pass Cloudflare: use curl with --resolve (docs/vm-deploy.md in the repository)."""
import json
import os
import sys
import urllib.error
import urllib.request

args = sys.argv[1:]


def opt(name, default=None, flag=False):
    if name in args:
        i = args.index(name)
        if flag:
            del args[i]
            return True
        v = args[i + 1]
        del args[i:i + 2]
        return v
    return False if flag else default


server = opt("--server", "https://polylingy.com").rstrip("/")
session = opt("--session", os.environ.get("POLYLINGY_SESSION"))
code = opt("--code")
dry = opt("--dry", flag=True)
base = opt("--base")  # "<course id> <version>" the file was built on: the file written by fetch_course.py (base.zip.version) or --base "<id> <n>"
force = opt("--force", flag=True)
path = args[0]
size = os.path.getsize(path)
if size > 100_000_000:
    raise SystemExit("%.0f MB: over the 100 MB Cloudflare limit; send with curl --resolve (see docs/vm-deploy.md)" % (size / 1e6))
if base and not force:
    cid, bv = (open(base).read() if os.path.exists(base) else base).split()
    now = [c for c in json.load(urllib.request.urlopen(urllib.request.Request(server + "/api/v1/catalog/courses", headers={"User-Agent": "polylingy-course-tools"})))["courses"] if c["id"] == cid]
    if now and now[0]["version"] != int(bv):
        raise SystemExit("the server is on version %s but this file was built on version %s: someone published in between (covers? text?). Download the newer course (fetch_course.py), apply your change to it, and publish that. --force overrides." % (now[0]["version"], bv))
if dry:
    raise SystemExit("dry run: %s, %.1f MB, would PUT to %s/api/v1/publish" % (path, size / 1e6, server))
if not session:
    cands = ["publisher-session.txt", os.path.join(os.path.expanduser("~"), "Documents", "polylingy", "publisher-session.txt"),
             os.path.join(os.path.expanduser("~"), "OneDrive", "Documents", "polylingy", "publisher-session.txt")]
    session = next((c for c in cands if os.path.exists(c)), None)
if not session:
    raise SystemExit("no session file: run ./gradlew :client:signIn -Pserver=%s (from the repository) and pass --session <file>" % server)
token = open(session).read().strip()
url = server + "/api/v1/publish" + ("?code=" + code if code else "")
ctype = "application/json" if path.endswith(".json") else "application/zip"
req = urllib.request.Request(url, data=open(path, "rb").read(), method="PUT", headers={"Authorization": "Bearer " + token, "User-Agent": "polylingy-course-tools", "Content-Type": ctype})
try:
    r = urllib.request.urlopen(req, timeout=600)
    print(r.status, r.read().decode("utf8"))
except urllib.error.HTTPError as e:
    body = e.read().decode("utf8", "replace")
    print(e.code, body[:4000])
    if e.code == 409:
        print("\nThe file lacks ids of the course on the server. If that is meant, repeat with --code <the code above>. If not, fix the file.")
    sys.exit(1)
