"""Replaces the code-drawn card of 8 topics of unit 3 (Dune) with a row of Gemini pictures. Ids of topics and exercises stay.
Base: the zip published as version 3 of Movies English. Writes course_pics.zip."""
import json, sys, zipfile
BASE = sys.argv[1]
SPEC = {  # topic number -> (strip name, alt)
 14: ("dune_watch_pics", "Three ways to be in charge, each with a picture. Oversee: a figure high on a balcony above a whole work site, watch the whole thing from above. Supervise: a figure close to a group of workers, guiding them, watch and guide people closely. Man: a person at a control console, be at a post and work it."),
 15: ("dune_place_pics", "Four words about where you may live, each with a picture. Exile: a figure with a bundle walking away from home, sent away from home. Asylum: a figure welcomed through a gate under a shield-shaped arch, protection from another state. Sanctuary: a small temple with a glowing door, a safe place to hide. Fief: a manor on a hill with fields and farmers, land given by a ruler."),
 16: ("dune_enemies_pics", "Three people who work against the law or their side, each with a picture. Traitor: a cloaked figure passing a letter to a stranger while his own group sleeps, turns against his own side. Smuggler: a figure carrying a crate across a border line at night, moves goods across a border in secret. Spy: a figure peering from behind a curtain, gathers secrets for an enemy."),
 19: ("dune_breakdown_pics", "Three ways to stop a machine, each with a picture. Cripple: a spaceship with a snapped wing, damage badly. Jam: two radio towers with scribble noise between them, block a signal. Disable: a camera with a cut cable and a hand on the power button, make it stop working."),
 20: ("dune_start_pics", "Three ways to start something, each with a picture. Set off: a bell ringing, make it go off. Trigger: a finger pushing the first of a row of dominoes, cause it to start. Activate: a hand flipping a switch with a green light on, switch a system on."),
 21: ("dune_make_pics", "Three phrases with make, each with a picture. Make do: a traveller cooking in a patched pot by a fire, manage with what you have. Make it out: a figure running out of a burning door, get out alive. Make it through: a figure walking through a dark tunnel towards light, survive to the end."),
 24: ("dune_court_pics", "Three words about courts, each with a picture. Testify: a witness speaking at a stand in a courtroom, speak in court as a witness. Bear witness: a figure with a raised hand on a book, show or say it is true. Court-martial: officers at a long table and a soldier standing before them, a military court."),
 25: ("dune_danger_pics", "Three commands for a moment of danger, each with a picture. Brace yourself: a crouched figure meeting a wall of dust, get ready for a hit. Be still: a figure frozen with a snake near its feet, do not move at all. Hold: a raised open palm, stop and wait."),
 31: ("dune_path_pics", "Three words about ways through, each with a picture. Passage: a narrow path between tall canyon walls, a way through. Crossing: a figure on a rope bridge over a river, going across to the other side. Transit: a tram full of passengers between stations, carrying people on the way."),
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
with zipfile.ZipFile("course_pics2.zip", "w", zipfile.ZIP_DEFLATED) as z:
    z.writestr("course.json", json.dumps(course, ensure_ascii=False))
    for n in zs.namelist():
        if n == "course.json": continue
        if n in old and n not in used:  # the old card is no longer used by any block
            continue
        z.writestr(n, zs.read(n))
    for name, _ in SPEC.values():
        z.write("images/%s.png" % name, "images/%s.png" % name)
print("old cards dropped:", [o for o in old if o not in used])
