# The course file, as film courses use it

A course is one JSON document (`course.json`, alone or inside a zip together with `images/…` and `audio/…`). This file lists only what film courses use; two finished courses in `example/` show every shape. If you work next to the Polylingy repository, its `docs/course.schema.json` (formal) and `docs/content-format.md` (full description) are the authority; the importer rejects anything outside the format, so do not invent fields.

## Shape

```json
{ "formatVersion": 13, "name": "Movies English", "description": "…", "version": 40,
  "units": [ { "id": "<uuid>", "title": "The Silence of the Lambs (1991)",
               "topics": [ { "id": "<uuid>", "title": "burn / set off / get under someone's skin",
                             "explanation": { "format": "blocks", "blocks": [ … ] },
                             "exercises": [ { "type": "choice", … } ] } ] } ] }
```

- `version` of the course: whole number; the app accepts an update of an installed course (same course `id`) only with a **higher** version. Raise it by 1 on every update.
- Ids are UUIDs and must stay stable (`01-workflow.md`, phase 1). The course `id` comes from the installed course (`extract_ids.py`).
- Every `{{…}}` variant is at most 60 characters.

## Text markup (inside any `text`, `translation`, option, explanation)

`*italic*`, `**bold**`, `=={n}word==` colours a word with tone `n` (1–5; roles, not colours: the same word keeps its tone through the page), `{{right|other|other}}` is a blank with inline options (the first option is the right one), a newline `\n` inside an exercise text separates lines of a talk.

## Theory blocks (`explanation.blocks`)

| `type` | Fields | Use |
|---|---|---|
| `text` | `text` | a paragraph (Key Difference lines are `text` blocks) |
| `examples` | `items`: `[{ "text", "translation"? }]` | a short list; with `translation` it is the grey gloss under a line (In the film) |
| `tip` | `kind` (`rule` `note` `tip` `fact` `warning` `culture`), `title`, `blocks` | a coloured plate holding other blocks |
| `table` | `head`, `rows`, `appearance` (`widthOfTable`: `fullWidth`; `headerRow`: `highlighted`) | a comparison |
| `image` | `src` (`images/…`), `alt` (required), `size` (`medium` or `large`), `caption`? | picture or scheme |
| `track` | `title`, `audio` (`audio/<id>.mp3`) | a sound; inside the blue "Why this answer" block it shows after the check |

`film_lib.py` builds these dicts: `T`, `tip`, `ex`/`short`/`lines`, `table`, `img`, `kd` (Key Difference line with IPA), `film` (In the film), `tq` (a verbatim quote with the word in bold).

## Exercises (`exercises[]`)

Every exercise has `type`, `instruction`, `explanation` (a `blocks` object with the "Why this answer" `tip` of kind `fact`) and optional `look`.

| `type` | Fields |
|---|---|
| `choice` | `items: [{ "text": "… {{right\|a\|b}} …" }]`; several blanks in one item are a talk |
| `match` | `pairs: [["left", "right"], …]`; the app shuffles the right column |
| `sort` | `groups: [{ "title", "items": ["…"] }]`; the app shuffles the items |
| `order` | `items: [{ "parts": ["…", "…"] }]` (or `answer` for the words of one sentence) |

`look`: `{ "type": "newspaper", "headline": "…\n…", "source": "…" }` shows the sentence as a clipping.

## Pictures and sound in the zip

`images/<name>.png` and `audio/<exercise id>.mp3`; the paths in the JSON are exactly these. Names must be unique across the units of one course. The examples in `example/` have no picture and sound files: their paths point to nothing.

## Checks

`python check_course.py unit.json topic_plan.json` (the kit) checks form and rules; the app's own check is `./gradlew :client:checkCourse -Pcourse=<file>` from the repository (`08-environment.md`).
