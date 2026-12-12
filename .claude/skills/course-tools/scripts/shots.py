"""shots.py [theory|full] [topic numbers...]: screenshots through the real app (FilmShotsUiTest, window 832 wide).
theory: each topic cut to its first exercise, one picture per topic (the theory and the first exercise); full: the whole Admin page of the topics
with every exercise solved, in pieces. Output: shots/*.png. Run from the unit's folder; needs the Polylingy repository (set POLYLINGY_ROOT, or run from inside it)."""
import json
import os
import subprocess
import sys
import zipfile

from PIL import Image

HERE = os.getcwd()


def find_root():
    if os.environ.get("POLYLINGY_ROOT"):
        return os.environ["POLYLINGY_ROOT"]
    d = HERE
    while d != os.path.dirname(d):
        if os.path.exists(os.path.join(d, "settings.gradle.kts")):
            return d
        d = os.path.dirname(d)
    raise SystemExit("Polylingy repository not found: set POLYLINGY_ROOT")


ROOT = find_root()
GRADLE = "gradlew.bat" if os.name == "nt" else "./gradlew"
SHOTS = os.path.join(ROOT, "app", "build", "screenshots")


def run(topics, mode, name):
    course = json.load(open(os.path.join(HERE, "unit.json"), encoding="utf8"))
    part = json.loads(json.dumps(course))
    if mode == "theory":
        topics = [dict(t, exercises=t["exercises"][:1]) for t in topics]
    part["units"][0]["topics"] = topics
    zp = os.path.join(HERE, "_shot.zip")
    with zipfile.ZipFile(zp, "w", zipfile.ZIP_DEFLATED) as z, zipfile.ZipFile(os.path.join(HERE, "unit.zip")) as zs:
        z.writestr("course.json", json.dumps(part, ensure_ascii=False))
        for n in zs.namelist():
            if n.startswith(("images/", "audio/")):
                z.writestr(n, zs.read(n))
    spec = {"zip": zp.replace("\\", "/"), "course": course["name"], "unit": part["units"][0]["title"],
            "shots": [{"name": name, "kind": "admin", "height": 30000, "titles": [t["title"] for t in topics]}]}
    sp = os.path.join(HERE, "_shot_spec.json")
    json.dump(spec, open(sp, "w"))
    env = dict(os.environ, FILM_SHOTS=sp.replace("\\", "/"))
    r = subprocess.run([os.path.join(ROOT, GRADLE), ":app:desktopTest", "--tests", "*FilmShotsUiTest*", "--rerun", "-q"], cwd=ROOT, env=env, capture_output=True, text=True)
    if r.returncode:
        raise SystemExit("failed:\n" + r.stdout[-1500:] + r.stderr[-1500:])
    os.remove(zp)
    os.remove(sp)
    return json.load(open(os.path.join(SHOTS, name + ".json"))), Image.open(os.path.join(SHOTS, name + ".png")).convert("RGB")


def main():
    mode = sys.argv[1] if len(sys.argv) > 1 else "theory"
    nums = [int(a) for a in sys.argv[2:]]
    course = json.load(open(os.path.join(HERE, "unit.json"), encoding="utf8"))
    topics = course["units"][0]["topics"]
    if nums:
        topics = [topics[n - 1] for n in nums]
    j, im = run(topics, mode, "_unit_" + mode)
    os.makedirs(os.path.join(HERE, "shots"), exist_ok=True)
    tops = [t for t in j["exercises"] if t > 0]
    starts = [ts[1] for ts in j["titles"].values()]
    bg = im.getpixel((5, im.height - 1))
    px = im.load()
    last = im.height - 1
    while last > 0 and all(px[x, last] == bg for x in range(0, im.width, 8)):
        last -= 1
    ends = starts[1:] + [last + 30]
    for i, (a, b) in enumerate(zip(starts, ends)):
        a = max(0, a - 70)
        path = os.path.join(HERE, "shots", f"{mode}_{i + 1}.png")
        im.crop((0, a, im.width, min(im.height, b))).save(path)
        print(path, b - a, "px")


if __name__ == "__main__":
    main()
