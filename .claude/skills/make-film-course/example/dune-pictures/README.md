# Example: pictures added to a published unit (Dune, unit 3 of Movies English, 2026-12-06)

What was done: 17 topics of a unit that was already on the server got a row of Gemini pictures (with captions drawn by `strips.py`) instead of a code-drawn card; ids of topics and exercises stayed, so progress was kept. Published as versions 3 (8 topics) and 4 (9 topics) of the course.

- `style.txt`: the style line for `pictures.py` (desert palette); `prompts.json`: the scenes (one per word); `strips.json`: the rows (picture id, caption, short gloss).
- `patch_unit3.py <course zip>` (topics 18, 30, 33, 34, 35, 11, 32, 37) and `patch_unit3b.py <zip of version 3>` (topics 14, 15, 16, 19, 20, 21, 24, 25, 31): replace `src`, `alt`, `size` of the first block of the topic by its place in the unit and write the zip with the old cards dropped. Run them in the folder that holds `images/` (made by `strips.py`).
- Order of work: test 2-3 pictures, look at them, generate the rest, look at all, draw again the weak ones, `strips.py`, patch, `./gradlew :client:checkCourse`, then `publish.py` (`08-environment.md`). Pictures with text on them (a switch marked "ON") and a cloud like a mushroom were drawn again.
