# Workflow: from a transcript to a published unit

Run the phases in order. Each phase says what it takes, what it gives, and how to know it is finished. Paths are relative to the film's own folder (`film-<name>/`);
`KIT` is the folder of this kit (`export KIT=<path>` in bash, `$KIT = "<path>"` in PowerShell). `TOOLS` is the folder of the skill `course-tools` next to it (`export TOOLS=$KIT/../course-tools`): publishing, pictures, sound, screenshots, dumps for readers are there and are not specific to films (see its `INDEX.md`). Commands are shown in bash; the PowerShell form differs only in the variable syntax.

## Rules of work with the user (apply in every phase)

1. **Menu before material.** Never generate topics straight from a transcript: offer a menu, the user ticks, then build.
2. **No spoilers.** Never name a plot event in a reply (the user reads the chat). A film line is quoted only if its own words reveal no event; a line that does is skipped silently.
3. **Plan before generation, and ask before paid generation.** Pictures (Gemini) and sound (ElevenLabs) cost money: say the number and wait for a yes. There is no fixed cap of pictures per unit; the number follows the need of each topic.
4. **One remark is not a new law.** After a remark, find what it was really about and change only that; do not swing from "too short" to "everything in".
5. **Explain when asked "why"; change only when asked to change.** "Do not change yet" means analysis only.
6. **Show before and after** as screenshots of the same places, side by side, before on the left.
7. **Never lose progress**: keep ids (phase 10). A renamed topic is a new topic with no progress.
8. Judge every remark of the user as a rule for the **next** film too; record rules in `03`/`04` of the kit, not only in the chat.
9. The language of the course is **American English** (spelling, vocabulary, IPA); no other language appears inside the course. The chat may be in the user's language.

## Phase 0: set up

- Make the film's folder; put `transcript.txt` in it (lines numbered in the order of the file; keep the text verbatim: quotes are checked against it).
- Install Python packages (`pip install -r $KIT/scripts/requirements.txt`; `python -m spacy download en_core_web_md`); put keys into `.env` in the folder or a parent.
- Check `08-environment.md`: the Polylingy repository is reachable, the account has the role `admin` and a session (`signIn`), and say which course the unit goes into (its id and its version on the server; the first film starts a new course).

## Phase 1: the course so far

- Updating a course: `python -X utf8 $TOOLS/scripts/fetch_course.py "Movies English" --out base.zip` downloads the course as the server holds it (open catalog, no sign-in) and prints its units and ids. That zip is the truth: never build the base from a local database or an old file. The new unit is **added**; old units are not touched.
- The unit id is `uuid5(NAMESPACE_URL, "polylingy/movies-english/<slug>")` with a fixed slug; topic id = `uuid5(unit id, topic title)`; exercise id = `uuid5(topic id, exercise key)` (`film_lib.ekey`). Never change the slug after the first publication. The slug is the film's title in lower-case Latin words joined by hyphens, with a leading "the" kept: `the-silence-of-the-lambs`, `dune-part-one`, `one-flew-over-the-cuckoos-nest`, `the-green-mile` give exactly the ids of units 2–5 of the course on the server. The first film's unit has a random id from before this rule: it comes from the server's zip, never recomputed.

## Phase 2: candidates (`02-selection.md`)

1. `python $KIT/scripts/film_split_parts.py transcript.txt chunks --parts 5`
2. Two isolated reader agents (strong-but-cheap model) with `reader-prompt.md`: one on part 1 (`reader_p1.tsv`), one on parts 2–5 in sequence (`reader_p2.tsv` … `reader_p5.tsv`), 60–70 items per part.
3. `python $KIT/scripts/film_merge.py transcript.txt reader_p1.tsv,reader_p2.tsv,reader_p3.tsv,reader_p4.tsv,reader_p5.tsv marks.json --merged merged.tsv` (up to 400 candidates).
4. `python $KIT/scripts/film_pick_page.py transcript.txt marks.json choose.html`; send `choose.html` to the user as a file; they open it in a normal browser, click, press "Copy picks" and paste the text back. Save it as `picks.tsv` (`word<TAB>line<TAB>meaning`).
5. Done when the user has sent their picks. The picks are the calibration of this film: add them to `calibration/` at the end of the work (phase 11).

## Phase 3: menu of topics

- Copy `$KIT/templates/topics_menu.py`. Every pick is placed in a topic; **topics of 3–4 close words**, the same part of speech; 25–40 topics; **generated neighbours at most 40 percent of all words**, counted over all topics together.
  Doubtful topics are marked. Words of the menu that are not in the transcript are written in [square brackets]. Meanings are for the user and may be in their language.
- Show the user the menu in the chat (numbered; for every topic: the words, place in the film, why it is hard, spoiler risk none/low/medium). Wait for their answer. Build only what they confirm.

## Phase 4: final list and plan

- `topics_final.py` (copy of the template): neutral forms, one form inside a topic, sorted by priority (two or more film words with no doubt first, then doubt, then one film word). It prints the checks.
- `topic_plan.json`: for each topic, which theory blocks and why, `visual_kind` (`picture` or `scheme`) and `visual_why`, the `separator` of each close pair, `known_overlaps`. Show the user a table topic → blocks → why before building (`03`).

## Phase 5: media

- Pictures and schemes for the topics marked in the plan (`05-media.md`): `prompts.json` → `pictures.py` → `strips.py`; schemes by `diagrams/*.py`. Look at every picture at full size.

## Phase 6: the generator

- `export FILM_SCRIPTS=$KIT/scripts COURSE_TOOLS=$TOOLS/scripts` (PowerShell: `$env:FILM_SCRIPTS = "$KIT\scripts"`, the same for `COURSE_TOOLS`). Copy `templates/gen_unit.py` as `gen_unit.py`; set `UNIT_TITLE` and `UNIT_SLUG`. Write the topics in **batches of 4** and run the build after each batch: `python -X utf8 gen_unit.py` → `unit.json` and `unit.zip`.
  The build runs the checks and writes no zip on an error. Long text may sit in `_topics_bN.py` files that the generator imports.
- Voice the first three exercises of each topic (`VOICED_PER_TOPIC`), only after the user agreed the cost (`05-media.md`).

## Phase 7: checks and a look

- `python -X utf8 $KIT/scripts/film_check_course.py unit.json topic_plan.json` (form, rules, quotes, plan).
- `... --full`: opens every topic in the real app and measures the height of its theory (750–1400 px); needs the repository and `unit.zip` next to `unit.json`. Run it before every publication.
- `python $TOOLS/scripts/shots.py theory 1 2 3` writes screenshots to `shots/`; open the PNGs yourself and also send the interesting ones to the user.
- `./gradlew :client:checkCourse -Pcourse=<zip>` (from the repository): the app's own import check.

## Phase 8: review round 1 (`06-review.md`)

- `dump_course.py` + `student_view.py` + `film_dump_review.py` make the texts; four fresh reviewers by topic range; triage into `review-decisions.md`.

## Phase 9: fixes and round 2

- Fix in the generator only (`fixlib.py`: `R(old, new)` replaces exactly one place, `G` all places). Rebuild, check, run round 2 with new reviewers. Stop when what is left is taste.

## Phase 10: add, publish, update in the app (`08-environment.md`)

- `python -X utf8 $TOOLS/scripts/add_unit.py base.zip` → `course_next.zip` (units of the course so far + this unit, pictures and sound of all). It sets no version (the server does) and says whether any id of the course so far is lost.
- `./gradlew :client:checkCourse -Pcourse=<abs>/course_next.zip`; then `python -X utf8 $TOOLS/scripts/publish.py course_next.zip --base base.zip.version --dry`, then without `--dry`. A `409` is a list of lost ids: stop and read it; repeat with `--code` only if the loss is meant.
- In the installed app (the same Google account): the course tile shows an update arrow; update, open the new unit, say the version shown on the course page and that the old progress is still there.

## Phase 11: close the film

- Copy the finished course (without picture and sound files) to `$KIT/example/<film>.json`, write `$KIT/calibration/<film>-selection.md` (numbers, the picks, decisions: what was dropped or rebuilt and why) and `<film>-picks.tsv`; add a line to the list of reference films in `INDEX.md`.
- Put every new rule into `03`, `04`, `05` or `06`, and the reason into `history.md`.
