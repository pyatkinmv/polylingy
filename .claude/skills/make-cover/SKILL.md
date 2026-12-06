---
name: make-cover
description: Make covers for Polylingy courses and units (the `cover` field, D40) - Gemini pictures in one style, cropped and shrunk under 250 KB, put into the course archive. Use when the user wants a logo or cover for a course or a unit, or a set of covers for the library.
---

# Covers of courses and units

A cover is a small picture on the tile of a course (My Courses, Library) or a unit. Format: `docs/content-format.md` (`cover`), rules in `CourseValidation.kt`
(a file of the archive under `images/`, png/jpg/webp, at most 250 KB). The server keeps a course cover once by its hash and the catalog serves it (D40 in `docs/server-and-sync.md`).

## Steps

1. **Prompts.** In a working folder (for example `build-notes/covers/`, which git ignores) write `prompts.json`: `{"<id>": "<one central emblem of the course and the colour of its background>"}`.
   One emblem, a symbol of the subject, no people's faces, no text. The ids are yours (a course id is fine, or `unit_<name>`). `prompts-library.json` here is the set made for the first ten courses: copy its tone.
   Style is `style.txt` (flat vector, one emblem, one solid tinted background, no text); a working folder may carry its own `style.txt`. Do not dig deep into the content: the subject and a recognisable symbol.
2. **Generate.** `python .claude/skills/make-cover/covers.py gen` from the working folder (key `GEMINI_API_TOKEN` in a `.env` of it or a parent). Already drawn ids are skipped; `gen <id>` redraws one (the old file is kept as `.prev`).
3. **Finish.** `covers.py finish` crops 7% from each side (Gemini often draws a rounded frame or black corners to the edge) and shrinks to 256 px into `out/`; `--margin`, `--size` change it. 256 px is about 45 KB, a quarter of the limit. `covers.py sheet` makes `sheet.png`: look at all covers together and redraw what is off (a frame inside the picture: add "the scene is full-bleed, edge to edge, no frame, no border, no rounded rectangle" to that prompt).
4. **Put into the course.** Take the current archive from the server (never from an old local copy: the server's version may be newer), add `images/cover.png` (and `images/cover_<unit>.png`), set `cover` in `course.json` (and in each unit), keep the course id. `./gradlew :client:checkCourse -Pcourse=<zip>` must say OK.
5. **Publish** (`curl -X PUT .../api/v1/publish`, see `docs/vm-deploy.md`) is the user's to run. Then check the catalog: `cover` in `GET /api/v1/catalog/courses` and the picture in `GET /api/v1/catalog/covers?ids=`.

Faceless pictures only: never a real person or a character of a film. A published course gets a new version for a cover change, and its progress is kept as with any update.
