"""Pictures of the film course through Gemini (the key comes from .env and is never printed).
python -X utf8 pictures.py [id ...]   ->  raw/<id>.png (1:1)
Uses the generator of the Buryat course for the request itself.
People may be drawn when a scene needs them, as faceless types; never a real person or a character of the film (make-film-course/SKILL.md, picture or scheme)."""
import os, sys, time

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "buryat", "pictures"))
import gen  # noqa: E402

RAW = os.path.join(HERE, "raw")
os.makedirs(RAW, exist_ok=True)
gen.RAW = RAW

STYLE = ("Flat vector illustration, soft warm colours, clean simple shapes, plain pale cream background, square 1:1 composition, "
         "one single clear object in the centre, no text, no letters, no numbers, no watermark, nothing else on the picture.")

C = {
    "stir": "A wooden spoon stirring a thick vegetable soup in a metal cooking pot on a stove, a little steam rising, seen slightly from above. " + STYLE,
    "whisk": "A metal balloon whisk standing in a glass bowl of white frothy beaten egg whites with soft peaks. " + STYLE,
    "beat": "A window pane in heavy rain: many blue-grey raindrops hitting the glass and thin blue-grey streaks running down it, stormy grey sky and dark clouds behind, cool blue-grey colours only. " + STYLE,
    "pin": "A cork notice board with one note card held by a single bright red push pin in its centre. " + STYLE,
    "shelf": "A folder with papers put away on a wooden shelf among other folders, gathering dust, the folder slightly tilted. " + STYLE,
    "port": "A small wooden sailing boat resting in a calm, warmly lit harbour beside a stone pier with a lantern, while dark storm clouds and rain gather over the open sea behind it. " + STYLE,
    "froth": "A cappuccino in a white cup on a saucer seen from above, thick white milk foam with a simple heart-shaped swirl on top. " + STYLE,
    "hot": "A large red-orange thermometer glowing hot beside a simple line chart whose line shoots steeply upward, flat abstract shapes only, no numbers. " + STYLE,
    "fizz": "A tall champagne glass full of golden sparkling wine with many small bubbles rising, a few bubbles floating above the glass. " + STYLE,
    "bin": "A crumpled sheet of paper being thrown into a grey waste bin, falling just above its opening. " + STYLE,
}

if __name__ == "__main__":
    k = gen.key()
    ids = sys.argv[1:] or [i for i in C if not os.path.exists(os.path.join(RAW, f"{i}.png"))]
    for pid in ids:
        ok = gen.gen("film_" + pid if False else pid, C[pid], "1:1", k)
        print(pid, "saved" if ok else "FAILED")
        time.sleep(1)
