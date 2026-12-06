"""Replaces the code-drawn card of 8 topics of unit 3 (Dune) with a row of Gemini pictures. Ids of topics and exercises stay.
Base: the zip published as version 2 of Movies English. Writes course_pics.zip."""
import json, sys, zipfile
BASE = sys.argv[1]
SPEC = {  # topic number -> (strip name, alt)
 18: ("dune_desert_pics", "Four words for a dry land, each with a desert picture. Scattered: rocks spread evenly all over the sand, scattered rocks. Scant: a bowl with only a thin puddle at the bottom, too little, scant water. Parched: dry cracked ground under a pale sun, very dry, parched land. Sparse: three small shrubs far apart on empty sand, few and far apart."),
 30: ("dune_break_pics", "Three ways something hard breaks, each with a picture. Shatter: a glass bursting into many sharp pieces, break into many pieces. Chip: a cup with a small piece broken off the rim, a small piece comes off. Crack: a wall with a long thin crack, still in one piece."),
 33: ("dune_flight_pics", "Three moves of a craft, each with a picture. Dock: a small spaceship joined to a space station, join a station or another craft. Land: a ship with legs touching the sand in a puff of dust, come down onto the ground. Take off: a ship rising from the sand on a flame, leave the ground."),
 34: ("dune_smoke_pics", "Three shapes of smoke or dust, each with a picture. Plume: a tall narrow column of smoke rising straight up, a plume of smoke. Cloud: a wide heavy mass of dust in the sky, a cloud of dust. Puff: one small round burst of smoke from a pipe, a puff of smoke."),
 35: ("dune_machines_pics", "Four machines and buildings, each with a picture. Harvester: a big machine on large wheels with a wide front scoop on sand, it gathers crops. Crawler: a heavy vehicle on caterpillar tracks, slow and heavy. Silo: a tall round tower for grain with a ladder. Beacon: a tower with a bright light sending beams across the sky, a light that guides or warns."),
 11: ("dune_border_pics", "Three ways to cross a line, each with a picture. Breach: a stone wall with a big ragged hole, break through a wall. Trespass: a hooded figure stepping over a fence with a stop sign, enter private land without permission. Encroach: sand from a dune creeping over a wall onto a house, move in bit by bit."),
 32: ("dune_watchers_pics", "Three people who watch, each with a picture. Spotter: a small plane high above the desert looking down at one spot, watches for one thing from the air. Scout: one hooded figure walking far ahead of a group, goes ahead to find out. Lookout: a figure on a watchtower looking into the distance, stays at a post watching for danger."),
 37: ("dune_select_pics", "Three ways to choose, each with a picture. Sift: sand falling through a sieve while stones stay in it, separate by passing through. Winnow: grain tossed in the air from a basket while the chaff blows away, cut a list down to the best. Vet: an officer checking a document with a magnifying glass, check before accepting."),
}
zs = zipfile.ZipFile(BASE)
course = json.loads(zs.read("course.json"))
unit = [u for u in course["units"] if u["title"].startswith("Dune")][0]
old = []
for n, (name, alt) in SPEC.items():
    t = unit["topics"][n - 1]
    b = t["explanation"]["blocks"][0]
    assert b["type"] == "image" and b["src"].startswith("images/dune_"), (n, b)
    old.append(b["src"])
    b["src"] = "images/%s.png" % name
    b["alt"] = alt
    b["size"] = "large"  # as the Gemini row of unit 2 (1290x391) and every other topic image of the course
    print(n, t["title"], "->", name)
used = json.dumps(course)
with zipfile.ZipFile("course_pics.zip", "w", zipfile.ZIP_DEFLATED) as z:
    z.writestr("course.json", json.dumps(course, ensure_ascii=False))
    for n in zs.namelist():
        if n == "course.json": continue
        if n in old and n not in used:  # the old card is no longer used by any block
            continue
        z.writestr(n, zs.read(n))
    for name, _ in SPEC.values():
        z.write("images/%s.png" % name, "images/%s.png" % name)
print("old cards dropped:", [o for o in old if o not in used])
