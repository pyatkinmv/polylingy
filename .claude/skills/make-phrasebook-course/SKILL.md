---
name: make-phrasebook-course
description: Make or extend the phrasebook course of Polylingy ("Слова на каждый день"): one course, one unit per language, each unit a set of short social phrases (greetings, thanks, introductions, wishes) with sound, dialogues and click-only exercises. Use when the user wants to add a language (Polish, Ukrainian, Spanish, Arabic, Urdu, Hindi, Buryat…) or change the French unit.
---

# Phrasebook course kit

Read **`PLAYBOOK.md`** first: what the course is, every decision the user made and why, the anatomy of a topic, the rules of sound and pictures, how a unit is built,
reviewed and published, and what is still open. Then use:

| Path | What |
|---|---|
| `PLAYBOOK.md` | the decisions, the rules, the steps, the state of the French unit, the pitfalls |
| `templates/phrase_lib.py` | helpers of a unit (blocks, exercises, sound with ElevenLabs, context voicing); copy it into the language's work folder, change `LANG`, `VOICE`, `IN_CONTEXT` |
| `templates/gen_unit.py` | builds `unit.json` and `unit.zip` (course id and unit id are uuid5 of fixed strings, topic and exercise ids derive from them) |
| `templates/scheme_*.py` | schemes drawn by code (time of day, tu/vous): the style to copy |
| `build-notes/phrases-fr/` | the French unit as built (git-ignored, not in the repository): `topic1.py`, `topics_2_4.py`, `topics_5_8.py`, `prompts.json`, `style.txt`, `review-decisions.md`, `audio/`, `images/`; the model to read before writing a new language |

Shared tools are in `course-tools` (publish, fetch, add_unit, pictures with sheets, sheets, mp3cut, tts_eleven, shots, dump_course, student_view).
The work folder of a language is outside git (`build-notes/phrases-<lang>/`); copy the templates there.
