# How courses are made: map

An index for everyone who makes courses (people and agents). It holds what is the same for every course: the words, the shape of the file, the steps
shared by all kinds, the tools anyone may use, and where to find the rules of each kind. Rules of one kind of course (its source, how topics are chosen,
how exercises look, what pictures are for) live with that kind and are not repeated or made common here.

## Words

| Word | Meaning | Defined in |
|---|---|---|
| **Course** | one document with a `version`: units (or topics directly), settings in `rules`, optional `cover` | `content-format.md` §2 |
| **Unit** | a part of a course with its own title, `theory` and a list of topics | `content-format.md` §2, `learning-model.md` §7 |
| **Theory** | blocks (text, tip, table, grid, dialogue, image…) shown on the unit's page; a topic's own explanation is shown after a check | `content-format.md` §4, §6 |
| **Topic** | the unit of learning and of repetition: has a title, an explanation and exercises; progress is kept per topic | `learning-model.md` §2, §7 |
| **Exercise** | a task of one type (`gaps`, `choice`, `match`, `order`, `sort`, `table`, `expand`, `fix`, `pictures`…) made of layers (`look`, `aside`, `passage`, `audio`…) | `content-format.md` §5 |
| **Journal** | every answer, append-only; progress is always derived from it (`replay`) | `architecture.md`, `learning-model.md` §3 |
| **Policies** | how answers are graded, scheduled, picked and when a topic is learned; set apart from the document | `learning-model.md` §4 |

Ids of units, topics and exercises are what learners' progress hangs on: they are never changed when a course is updated.

## The file

A course is `course.json`, alone or in a zip with `images/`, `audio/` (a picture or sound is named in the course by its path in the zip).
The format is the app's contract: `content-format.md` (what everything means), `course.schema.json` (the formal schema), `CourseValidation.kt` (what
import refuses). A kind of course chooses which blocks and exercise types it uses and what it adds around them; it cannot add what the format does not have
(a format change goes through the code, schema, samples and docs together; see `CLAUDE.md`, "Course Format Changes").

## Steps shared by every kind of course

1. **Check the file as the app reads it:** `./gradlew :client:checkCourse -Pcourse=<abs path of the zip>` must say OK. Checks of the kind come first.
2. **Review by isolated readers** (subagents with no history, only a text dump of the course): the skill `review-course` describes the method (the same for every kind;
   what is specific to a kind is in the kind's own file). The triage is written down; fixes go to the generator, never to the finished `course.json`.
3. **Covers** of a course and of units: skill `make-cover`.
4. **Publishing and updating on the server:** take the course as the server holds it (`course-tools/scripts/fetch_course.py`), change it, send it
   (`publish.py --base "<course id> <version>"`: refuses to overwrite a newer version, lists lost ids). Environment, session file and keys:
   `make-film-course/08-environment.md`, `vm-deploy.md`. Publishing is the user's decision.
5. **Trial without the server:** `./gradlew :client:importCourse -Pupdate=<course id> -Pcourse=<zip>`, then `scripts/relaunch.ps1`.

## Tools anyone may use

The skill `course-tools` (`.claude/skills/course-tools/INDEX.md`) holds the tools that do not depend on the source of a course: fetching, adding a unit and publishing on
the server; pictures by a model (with a record of the prompt in `image_info.json`, copied into the `description` and `made` fields of the `image` block);
rows of pictures; schemes by code; sound by a model; screenshots of real pages; text dumps for reviewers; exact replacement in a generator. They are tools, not
rules: every kind of course sets its own style, limits and what may be drawn. Its own scripts are named after it (`film_…`), so a name tells whether a script is
shared. Also shared: `make-cover` (covers), `review-course` (the method of review). Specific to a kind: for films `make-film-course/scripts/film_*.py`; for the
Buryat course `build-notes/buryat/pictures` (cast, samples, sheets of heroes) and `make-course/review-buryat.md`.

## Kinds of courses

Each has its own source, rules and generator. Read the rules first, then the tools.

| Kind | Rules and tools | Work folder (git-ignored) | Lives |
|---|---|---|---|
| Film or video (words of a transcript; one unit per film or video) | skill `make-film-course` (`INDEX.md`) | `build-notes/film*`, `video1-tbpn` | server: "Movies English", "English from Videos" |
| Phrasebook (basic social phrases, one unit per language) | skill `make-phrasebook-course` (`PLAYBOOK.md`) | `build-notes/phrases-<lang>` | server: "Слова на каждый день" (unit Français) |
| Book (Buryat, Arabic, Chinese…) | skill `make-course` | `build-notes/buryat` (own repository), `arabic-*` | see its notes |
| History of painting | `build-notes/painting/RULES.md`, `QUALITY-PLAYBOOK.md` | `build-notes/painting` | local only |
| AI: how it works and where it goes | `build-notes/ai-course/AI-COURSE-PLAYBOOK.md`, `ai_check.py` | `build-notes/ai-course` | local only |
| Anki decks | `build-notes/anki` | `build-notes/anki` | see its notes |
| English usage drills | skill `review-english` | — | see the skill |

The work folders are outside git: their generators exist on one computer. Skills and `docs/` are in git, changed through a branch like any code; a change
only to skills, tools and docs does not bump the app version.
