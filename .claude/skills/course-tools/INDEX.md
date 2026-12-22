# Course tools: index

Tools that do not depend on where a course comes from (a film, a book, an own text). They take everything specific from the course's **work folder** (the folder
the command is run in): a style line, prompts, a transcript, a cast. Nothing about one kind of course is written into them. A kind of course (`make-film-course`,
`make-course` for books, the painting and AI courses) adds its own rules and its own scripts around them; its own scripts are named after the kind
(`film_…`), so a name tells whether a script is shared or not.

`export TOOLS=<this folder>` ; the scripts are in `$TOOLS/scripts`. Python 3.10+, `pip install -r $TOOLS/scripts/requirements.txt`. Keys in a `.env` of the work folder
or of a parent: `GEMINI_API_TOKEN`, `ELEVENLABS_API_KEY`, `ELEVENLABS_VOICE_ID` (never printed, never written into a course or a script).

## The tools

| Area | Script | What it does |
|---|---|---|
| Server | `fetch_course.py <name or id>` | downloads the course as the server holds it (`base.zip`, its version in `base.zip.version`); the catalog is open, no sign-in |
| | `add_unit.py <base.zip>` | puts the unit of `unit.json` after the units of the course so far; ids of old units stay |
| | `publish.py <zip> --base "<course id> <version>"` | sends the course (needs a session of `./gradlew :client:signIn` and the role `admin`); refuses to overwrite a newer version; lists lost ids (the answer 409 and a one-time code) |
| | `extract_ids.py <name>` | reads a course out of the local database to keep its ids; only a fallback |
| Pictures | `pictures.py [id…]` | Gemini (`gemini-2.5-flash-image`): `prompts.json` + `style.txt` of the work folder → `raw/<id>.png`; records every picture in `image_info.json` |
| | `sheets.py <sheet.png> <rows> <cols> <names…>` | cuts a sheet of several pictures (one Gemini request) into panels; `pictures.py` does it for a sheet spec of `prompts.json` |
| | `strips.py [name…]` | a row of pictures with captions (`strips.json`) → `images/<name>.png`; records the row in `image_info.json` |
| | `diagrams/*.py`, `fonts.py` | schemes by code (PIL, transparent, text in neutral grey, meaning colours in chips); examples to copy |
| Sound | `tts_eleven.py` | ElevenLabs: the text of an exercise (a sentence with the answers filled in, a talk by its speakers) → mp3; cached by text, so only changed texts are paid for |
| Look | `shots.py`, `crop.py`, `compare.py`, `measure.py` | screenshots of the real pages through the app's UI test (`FilmShotsUiTest`, despite the name it takes any course), cutting, before/after, the height of a theory |
| Review | `dump_course.py`, `student_view.py` | text of the course as a reviewer sees it (with the key) and as the learner sees it (without); the method is in the skill `review-course` |
| Fixes | `fixlib.py` | exact replacement in a generator: `R(old, new)` one place, `G(old, new)` every place |

## Rules that hold for every course

1. **A picture carries its record.** Every picture of a course has `description` (what is on it) and `made` (the model, aspect ratio, the full prompt, or the script and its
   data for a picture drawn by code) in its `image` block: hidden fields of the format (`docs/content-format.md`, section 7), up to 2000 characters, not shown by the app.
   `pictures.py` and `strips.py` write them into `image_info.json`; the generator of a course copies them into the blocks (`film_lib.img` does). A picture drawn by
   code writes its own record. A kind of course may add fields to the record (the Buryat course adds who is on the picture and which samples were given).
2. **Paid generation is asked for first** (pictures, sound): say how many and what it costs.
3. **Look at every picture** at the size the app shows it, and read the exercise that uses it. A model draws no text in a script it does not know: leave labels out of the prompt and draw them over the picture.
4. **Publishing is the user's decision.** Take the course from the server first, never from an old local copy; keep every id that progress relies on.
5. **The style belongs to the course.** The default style line in `pictures.py` is a fallback; a course puts its own into `style.txt`.

## How a kind of course extends this

- Its skill (or playbook) says which tools it uses and what it fixes: the style line, the palette, the limits (how many pictures, how many voiced exercises), who may be drawn.
- Its scripts live with it and carry its name; they call these tools by path (`$TOOLS/scripts/…` or `COURSE_TOOLS` for a generator) and never copy them.
- A change of a shared tool must keep every kind of course working: say in the commit which kinds were tried.

Sound cutting: `mp3cut.py` cuts a CBR mp3 at frame boundaries (no ffmpeg); used to voice a short phrase inside a sentence and cut it out by timestamps (`make-phrasebook-course/PLAYBOOK.md` §3).
