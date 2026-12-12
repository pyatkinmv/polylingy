# Film course kit: index

A kit for making a vocabulary course from the transcript of a film. **One unit = one film**; a **topic** = 3–4 close words or phrases of the film whose difference the learner
must work out; every topic has a page of theory and 10–15 click-only exercises. Courses are files for the Polylingy app (one `course.json`, alone or in a zip with `images/` and
`audio/`); each new film is added to an existing course as a new unit, and the learner's progress is kept.

(Where this kit stands among the other kinds of courses: `docs/course-factory.md` in the repository.)

This folder is self-contained: copy it to another machine or project and start from here. Read in the order of the table; the first two files are enough to begin.

## What you need first

| Need | For | Notes |
|---|---|---|
| The Polylingy repository (it holds the app) | checking a course file, signing in for publishing, screenshots of the real pages | Gradle tasks `:client:checkCourse`, `:client:signIn`, test `FilmShotsUiTest`; see `08-environment.md`. Everything else in the kit runs without it |
| An account with the right to publish (`can_publish`) and a session of `signIn` | publishing to the catalog at `https://polylingy.com` | the flag is set by hand in the server's database; see `08-environment.md` |
| Python 3.10+ with `pillow`, `cmudict`, `spacy` (+ model `en_core_web_md`), `nltk` (WordNet data), `wordfreq`, `scikit-learn`, `numpy` | scripts | `pip install -r scripts/requirements.txt` |
| A transcript of the film as a text file | the whole path | one line of speech per line; the user supplies it |
| Gemini API key (`GEMINI_API_TOKEN` in a `.env` file) | pictures | optional; paid |
| ElevenLabs API key and two voice ids in `.env` | sound | optional; paid |
| Agents that can run isolated sub-sessions with no history | candidate reading and review | the work is described for Claude Code subagents |

## Map of the files

| File | What is in it | Read when |
|---|---|---|
| `SKILL.md` | the entry for the tool that loads skills: a pointer to this index | never by hand |
| **`01-workflow.md`** | the whole algorithm: phases 0–11, what each takes and gives, the commands, the rules of work with the user | **start here** |
| `02-selection.md` | how candidates are found in a transcript (the reader prompt, the program, the page), how topics are built from the picks | phases 2–4 |
| `reader-prompt.md` | the prompt of the reader agent, word for word | phase 2 |
| `03-topics-theory.md` | the standard of a topic: close words, the blocks of its theory (with the menu of blocks), height, IPA, colours | phases 4–6 |
| `04-exercises.md` | the standard of exercises: types, options, close pairs, explanations, counts | phase 6 |
| `05-media.md` | pictures (Gemini), schemes (by code), sound (ElevenLabs): when, how, checks | phases 5–6 |
| `06-review.md` | review by isolated readers: two rounds, the prompt, the usual defects, triage | phases 8–9 |
| `07-course-format.md` | the part of the course file format that film courses use: blocks, exercises, markup, ids | when writing or reading JSON |
| `08-environment.md` | where courses live (the server), publishing, update, Windows / macOS / Linux, keys | phases 0 and 10 |
| `history.md` | why the rules are what they are (numbers, rejected variants); not needed to work | when a rule is questioned |
| `calibration/` | two worked films: the words the user picked, the topics built from them, decisions | phases 2–4 (calibrate against it) |
| `example/` | two finished courses (`course.json`: first film, 13 topics; `silence-of-the-lambs.json`: second film, 37 topics) without picture and sound files | reference for every block and exercise |
| `scripts/` | tools of films only (names start with `film_`), flat, by phase (table below); the tools that are not specific to films are in the skill `course-tools` | the phase that names them |
| `templates/` | files to copy into a new film's folder: generator, menu of topics, prompts and strips examples | phases 4–6 |

## Reference films (use them as examples)

- *You Can See Everything (2026)*: first film. `example/course.json`, `calibration/you-can-see-everything-selection.md` (+ `.json`, used by the program that ranks candidates).
- *The Silence of the Lambs (1991)*: second film. `example/silence-of-the-lambs.json`, `calibration/silence-of-the-lambs-selection.md`, `calibration/silence-of-the-lambs-picks.tsv`.
  Open a topic of the example when you need to see how a table, a scheme, a talk, a newspaper clipping or a "Why this answer" block is written in JSON.

## Scripts by phase

| Phase | Script | Does |
|---|---|---|
| 2 candidates | `film_split_parts.py`, `film_merge.py` (+ `film_suggest.py`), `film_pick_page.py`, `film_check_picks.py`, `film_find_words.py` | cut the transcript, merge reader and program, the page where the user clicks, a check against known words, grep with position |
| 4 topics | `templates/topics_menu.py`, `templates/topics_final.py` | list of topics with the rules checked |
| 5 media | (`course-tools`) `pictures.py`, `strips.py`, `diagrams/*.py`, `fonts.py`, `tts_eleven.py` | Gemini pictures, rows of pictures with captions, schemes by PIL, font lookup, sound |
| 6 generator | `film_lib.py`, `film_ipa.py`, `templates/gen_unit.py` | helpers (`kd`, `tip`, `table`, `film`, `lines`, `tq`, `e_choice`, `e_match`, `e_sort`, `e_order`, `stems_only`, `arrange`), American IPA, the generator skeleton |
| 7 checks | `film_check_course.py`, `film_check_exercises.py` | form, rules, quotes, plan, heights (`--full`) |
| 7 look | (`course-tools`) `shots.py`, `crop.py`, `compare.py`, `measure.py`; `film_subset3.py` | screenshots through the real app, cutting, before/after |
| 8 review | `film_dump_review.py`; (`course-tools`) `dump_course.py`, `student_view.py` | text for reviewers |
| 9 fixes | (`course-tools`) `fixlib.py` | exact replacement in the generator |
| 10 publish | (`course-tools`) `fetch_course.py`, `add_unit.py`, `publish.py` | download the course as the server holds it, add the unit (old ids kept, lost ids listed), send it to the catalog (`extract_ids.py` reads a local database and is only a fallback) |

Working files of one film live in a folder of its own (for example `film-<name>/`) outside the kit: transcript, readers' tables, generator, pictures, audio, the zip.
Scripts take paths from the current folder; run them from that folder.

## Variant: a course from a video

The path is the same; what differs (first video, TBPN podcast):
- one video = one unit of a **new** course (not a unit of Movies English); the quote plate of a topic is titled "In the video" (the checks accept both titles);
- a topic: one picked word plus generated neighbours that can really be confused (3–4 words); words of the video the user did not pick are never neighbours;
  the 40% cap of generated words was relaxed for the first video;
- the ranker of `film_merge.py` is trained on the first film and fails on a new transcript: use the reader's list alone;
- `film_pick_page.py` keeps its picks under a key with a hash of the transcript, so picks of another film do not mix in.
