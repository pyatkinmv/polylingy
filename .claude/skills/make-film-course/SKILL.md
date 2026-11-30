---
name: make-film-course
description: Make or extend a film course for Polylingy (unit = one film, topics = words and phrases of its transcript that the learner needs to understand the film): how topics are chosen, the block standard of the theory (Key Difference, In the film, 4–6 blocks chosen for the words, a visual, a hard height cap), the click-only exercises, IPA from CMUdict, schemes drawn by code, and the tools to check, screenshot and update a course without losing progress. Use when the user wants a course from a film, a video or any transcript, or when changing Movies English.
---

# A course from a film (Movies English)

One **unit = one film** (title with the year: *You Can See Everything (2026)*). The learner watches the film and wants to understand it: the topics are the words,
phrases and contrasts of its transcript that are hard to follow. The example is the course **Movies English** (unit with 13 topics, `example/course.json`; the
generator and the working tools are in `build-notes/film/`, not in git). Read `block-menu.md` (the menu of theory blocks) and `exercises.md` (exercises) with this file.
The format of the course file is the one of `make-course` (`docs/content-format.md`); this skill only adds the standard of a film course.

## 0. Rules of work with the user (learned the hard way)

- **Menu before material.** From a transcript I never generate topics at once: I first offer a menu of candidates, the user ticks, then I build. For every candidate: the
  place in the film (beginning / middle / end), why it is hard, what the exercise trains, usefulness, spoiler risk (none / low / medium; never describe the spoiler itself).
  Words that are not in the transcript (neighbours added for a contrast) go in [square brackets] in the menu. **The candidate list is made by the method of 1a** (a reader model per part of the film plus a program,
  merged into one page where the user clicks what to take); the calibration set is `calibration/you-can-see-everything-selection.md`. The by-eye choice found only about a third of the words the user would take.
- **Spoilers: none.** Never name them in a reply (the user reads and gets spoiled). A film line is taken only if its own words reveal no event of the plot; a line that
  names a plot fact is skipped, silently. The course is for the user only (quotes are fine).
- **Calibrate, do not over-react.** One remark is not a new law. After each remark ask what it was really about and change only that; do not swing from "too short" to
  "everything in" (that is how the theory doubled in height once) or shrink a menu to what the last version used.
- **Show before and after** as screenshots of exactly the same places (see Tools), side by side, before on the left.
- **Never lose the progress:** keep the ids (see Tools, "update by id").
- Explain when asked "why", change only when asked. Analysis first when the user says "do not change yet".

## 1. Topics

- A topic is **3–4 close words** (median 3) whose contrast the learner must work out; never a list of unrelated words. A topic of one idiom gets its neighbours
  ([table it], [shelve it]) from outside the transcript, marked as generated in the menu.
- **Every topic has at least one word from the transcript.** The other words of the topic are equally important and get the same treatment.
- Words that differ only by habit are not a topic. A card that mixes unrelated things is rebuilt (the user found "a port in the storm / any port in a storm / safe haven / refuge" artificial).
- **How topics are made from the picked words** (close enough to be confused, same part of speech, at most 40 percent generated words over all topics, median 3 words, 25 to 40 topics) is written with the reasons in the second iteration of `calibration/you-can-see-everything-selection.md`: read it before proposing topics.
- No grammar topics, no reductions (gonna, wanna), no filler words, no wordplay. Colloquial forms like *ain't* are fine.
- Cultural references are not exercises: they go into the examples and the explanations.

## 1a. Candidate list from a transcript (select.md, merge.py, pick_page.py)

Goal: up to 400 candidates, each with its meaning in the line, on one page of the transcript where the user clicks what to take into the menu. One pass, no second model pass.
Groups 1/2/3 of the calibration are **priorities** of words the user already found useful, never good and bad; the candidate page has no groups, only "take / not".

1. `scripts/split_parts.py transcript.txt chunks --parts 5`: five equal numbered parts (the model reads the middle of a long text worst; in a test the reader found 52 percent of the known words in the middle third of a film against 75 in the first and last thirds).
2. **One reader agent (Sonnet, isolated) takes parts 2 to 5 one after another, writing each table before the next part; part 1 may be a separate run.** Prompt: `select.md` and the part files only, no other file of the repository; 60–70 items per part, strict maximum; the output is a tab table `rank, item, line, type, meaning in Russian`. Five agents, one per part, cost about 3 times more (79k tokens each: the start of an agent is the main cost; the whole film in one pass was about 124k, parts in sequence about 196k).
3. `scripts/merge.py transcript.txt part1.tsv,part2.tsv,… marks.json --merged merged.tsv`: the program (spaCy items and a random forest learned from the calibration words, `suggest.py`) ranks every item; an item found by both goes first, then the reader's, then the program's best single words, in an equal share for each part, up to 400 in all. The program's items have no meaning.
4. `scripts/pick_page.py transcript.txt marks.json choose.html`: one offline page; green = both, blue = reader only, orange = program only; one click takes a place, the meaning shows under the word on hover; "Add selection" for a place that is not marked; "Copy picks". Give the file to the user to open in a normal browser (a preview pane may not run scripts).
5. Check against the known words of the first film: `scripts/check_picks.py merged3.tsv` (`cut -f1-3 merged.tsv`).

**The commands in order** (run from `build-notes/film/`; `S` is `../../.claude/skills/make-film-course/scripts`; the reader runs are agents, not commands):

```bash
S=../../.claude/skills/make-film-course/scripts
python $S/split_parts.py transcript.txt chunks --parts 5          # chunks/part1.txt … part5.txt, lines numbered in the whole film
# agent run A (Sonnet, isolated): select.md + chunks/part1.txt  -> reader_p1.tsv   (60-70 items)
# agent run B (Sonnet, isolated): select.md + chunks/part2..5.txt, one after another, each table written before the next part -> reader_p2.tsv … reader_p5.tsv
python $S/merge.py transcript.txt reader_p1.tsv,reader_p2.tsv,reader_p3.tsv,reader_p4.tsv,reader_p5.tsv marks.json --merged merged.tsv   # up to 400 in all
python $S/pick_page.py transcript.txt marks.json choose.html      # add --known <selection.json> only on the first film
# first film only, a check against the known words:
cut -f1-3 merged.tsv > merged3.tsv && python $S/check_picks.py merged3.tsv 100 200 300 400
```

Prompt for a reader run (fill the part files and the output names): "You are an English teacher choosing what to teach from a film transcript. Read `.claude/skills/make-film-course/select.md` fully, then your part file(s) (every line: its number in the whole film, a tab, the text). Quota per part: 60–70 items, never more than 70. Use the line numbers as written. Read no other file of the repository. Write the table (rank, item, line, type, meaning in Russian; tab-separated, no header) to `<output>`; reply with the row counts only." Send the finished `choose.html` to the user as a file; they open it in Chrome or Edge.

Results on the first film (90 known words: 65 of groups 1–3 and 25 already in the course): the reader in five parts, 335 items, found 71 (group 1: 36 of 37); with the program up to 400 items, 73 (300 items: 70). One pass over the whole film (263 items) found 55 alone and 64 merged; the program alone in its best list found about 13 of 40 hidden words. More program items add little (350 to 600 in all: 62 to 66). The words missed are mostly group 3 and plain words of the "already in the course" kind.

Lessons for the prompt (each one cost a run): state **what the items are for** (each becomes a topic: theory and exercises); a single word stays a single word and a sentence is never an item (without this the reader writes pieces of speech and labels them idioms); never put words of the calibration list into the prompt as examples (they come back as "found"); the beginning and the end of a prompt weigh most, so the priority is said in both; do not shrink 13 principles to 4 when the user asks to condense, 6 to 8 is meant.

## 2. The theory of a topic (the explanation of the topic)

It is shown after **every** answered exercise, under the exercise's own explanation. So it must be compact.

- **Always:** **Key Difference** (every word of the topic: tone mark `=={n}word==`, American IPA, meaning, a pattern or an example; forms in brackets, e.g. *(noun: indictment)*)
  and **In the film** (terracotta plate; every neutral line of the transcript with a word of the topic, quoted **verbatim** from `transcript.txt` with `tq()`, the word in bold,
  and a one-line grey gloss under it; if there is no neutral line there is no block).
- **4–6 blocks in total.** All the others are chosen for what the words of this topic need, from the whole `block-menu.md` (47 items) or invented. **Never copy one skeleton to
  all topics**: visual + Key Difference + phrases + film for every topic was rejected. Write down, for each topic, why these blocks (e.g. words in one chain → a scheme of the
  process; a preposition pattern differs → a small table; a rude word → a warning; a word with two senses → a table "the thing itself / figurative"; a prefix explains the family → "re- means again").
- **Plan first, and the check enforces it.** Before generating a topic, show the user a short table in the chat: topic → its blocks → why each one (what the words of the topic need). Then put the same
  `why` into `build-notes/film/topic_plan.json` (`{"<title>": {"why": "...", "visual_reason": "...", "warning_reason": "...", "no_film_reason": "..."}}`); old topics carry `"legacy": true`.
  `scripts/check_course.py` runs inside `gen.py` and **writes no zip when it fails**: 4–6 blocks, Key Difference, In the film, a visual, Phrases covering every word (3–5 lines), a warning only with a reason, no two tables
  in a row, the same skeleton in at most 3 topics and never in two in a row, a `why` for every new topic. Do not copy the blocks of the last topic: start from what the words need.
- **One visual is enough.** Do not draw a second scheme or add a block only to look different or to reach 4 blocks: a picture topic (clothes, objects) is carried by its generated pictures with a short caption under each, and a drawn scheme is added only when it shows something the pictures cannot. The block count and the skeleton rule serve variety; they never justify filler.
- **Picture or scheme: two questions** (asked of every topic; the answers go into `topic_plan.json` as `visual_kind: "picture" | "scheme"` and `visual_why`).
  1. *Can a recognisable scene or object be named for **every** word, one a viewer understands without a caption?* If yes, the picture is generated (Gemini, a `strip()` with a short caption under each).
  2. *Does the picture show the **difference** between the words?* If the words differ only by an attitude, an order, a scale, a register or who does what to whom (a timeline of a case, a scale of strength, roles, formal and informal), a picture shows a scene but not the difference: draw a scheme or a table.
  A scheme whose shapes imitate objects (squares for pieces, dots for amounts) is the sign that pictures were needed. People may be generated when the scene needs them (a nurse and a child, hikers on a path) as faceless types in the same flat style; never a real person, a celebrity or a character of the film.
  Gemini cannot draw text, holds exact positions badly (a dart a little off a target) and sometimes draws the wrong thing (a knot instead of a splice): look at every picture at full size and regenerate once or twice before changing the idea.
- **A visual element is almost obligatory** (a scheme drawn by code, a word or phrase taken apart, or generated pictures). If none fits, write the reason in the notes.
  Pictures that already exist stay; generate with Gemini sparingly (the user asked: only what is needed), schemes by code are preferred.
- **Phrases**: when there are phrases they cover **all** words of the topic (the words are equally important; the user's rule), as a **short list** (never a table), 3–5 lines, one line each, an example only when the meaning is not obvious.
  If some word has no common phrases (set expressions that people really use with it), **do not invent them: drop the block** and put something the words really need instead. `check_course.py` only checks coverage when the block exists; whether a phrase is common is a matter of the language and is judged by the author.
- **Tables** only where something is compared or has two senses (the "one word, two meanings" table was praised); not several in a row, not everywhere. Word forms go in brackets in Key Difference, not in a table.
- **A real mistake** (amber `warning`) only if it is a real one; a "Common mistake" made up to fill a template is forbidden. Same for etymology: only when certain (*scot-free*: *scot* = a tax).
- **No Russian in the course at all** (no notes, no tables of equivalents). Everything in English.
- **Height cap: 1400 px** for the theory of a topic at the window width 832 **and a floor of 750 px** (the real heights of the current course are 755–1291; a shorter one is a topic that was not thought through). `check_course.py --full` measures every topic with the real app and fails outside 750–1400; run it before every install. Do not guess.
  Images `large` only for schemes; a square picture is `medium`. Size is not a goal: more information is welcome, but with common sense.
- Colours: only the four kinds of plates the app has (green rule/note/tip, blue fact, amber warning, terracotta culture); blue is used **only** for "Why this answer". Marks `=={n}` give each word its tone.
- Transcription: **American IPA from CMUdict** (`scripts/ipa.py`), never from memory; where the big dictionaries disagree with CMUdict they win (`OVERRIDES`, e.g. *evasive* /ɪˈveɪsɪv/). Missing words (*batshit*, *ain't*) are written by hand.
  The font draws IPA fine.

## 3. Exercises (details in `exercises.md`)

- **Click only**: `choice`, `match`, `sort`, `order`. Never typing (`gaps`, `fix`, `expand`, `table`, typed `pictures`). The course is for quick clicking.
- 10–15 exercises per topic, **at least 10 plain "choose"** exercises, the rest `match`, `sort`, `order` and **one talk with several gaps** (a short dialogue in plain text, the user liked it).
  The first exercise is a plain sentence that carries a line of the film (not a clipping). Not more than two plain choices in a row, more plain ones towards the end (`arrange()`); the course uses
  `picker.exercise: in-order`. A newspaper clipping (`look: newspaper`) at most once per topic, not first and not last; emails and chats are too narrow.
- **Forms.** Key Difference teaches the neutral form of a word (*obscure*, not the film's *obscuring*; *lead someone on*, not *led these men on*). The **first exercise** carries the film's line in the film's own form (if no spoiler); the other exercises use any natural forms of the word: neutral forms are not forced into all of them.
- **Options only from the words of the topic.** The critical rule: an option from outside the topic (*tax haven*, *sluggish*, *amn't*) makes the exercise guessable. `stems_only()` fails the build on one.
  If a sentence does not tell the topic's words apart, delete or rewrite the sentence; if only two of the words fit, offer two. Every exercise has one right answer; read it with each option.
- **Close pairs: say so, and still give each word an exercise that only it fits.** When words are near-synonyms, the theory says honestly that they are close and what separates them: **register** (formal or informal), **region** (British or American) or **collocation** (what it goes with). Then each separating feature gets at least one exercise with a marker that makes only one word possible: a formal letter, a contract or a court against a text message or a chat; a London tailor, a lorry or Savile Row against a Texas ranch, a truck or the Fourth of July; a fixed partner (*file a patent*, *lodge a protest*). **Try hard for one answer: rewrite the sentence or drop it before accepting two.** Honest limit: for words that really are interchangeable in some use (*file* or *lodge* a complaint, *bring up* or *broach* a subject) a clean exercise sometimes does not exist. Then an exercise with two defensible answers is allowed **only** if the theory says that the two are interchangeable there, the "Why this answer" says that the other word would also do and what the chosen one adds (care, formality, region), and the plan lists it under `known_overlaps` (the topic, the exercise and the reason). Keep such exercises few (at most two in a topic) and never in the first exercise of a topic; the other exercises must still separate the words. The cue is a situation or a marker, never the definition of the word (*She stayed late to help every patient*, not *kindness that makes you want to help*). The plan says by which feature each close pair is told apart (`separator`: `register`, `region`, `collocation`) and which exercises carry it.
- **The explanation of an exercise** is a blue `fact` block "Why this answer", 2–4 sentences about **this** exercise: which words of the sentence point to the answer, why the nearest option does not fit here.
  For `match` explain the pairs, for `sort` the groups, for talks every gap, for `order` the logic. A picture can sit inside it (after the answer, so it does not give the answer away).
- No exercise of the kind "choose the whole sentence" (the layout breaks, an open app task). A picture is never an exercise that its caption answers.
- `explanation` of the topic and the wording of exercises say nothing about the film's plot or the source ("in the film" only in the In the film plate).

## 4. Tools (copies in `scripts/`; they run from `build-notes/film/` where the course is built)

| Step | Tool |
|---|---|
| Candidates of a film | `select.md` (prompt of the reader), `scripts/split_parts.py`, `merge.py` + `suggest.py` (the program), `pick_page.py` (the page), `check_picks.py` (the check); see 1a |
| Transcript to a file | `build-notes/film/transcript.txt` (here it was recovered from the session log); `find_words.py <regex> …` lists the lines with a word, with the place in percent |
| IPA | `ipa.py` (`ipa(word, variant)`, `phrase(words, stressed)`); `pip install cmudict` |
| Helpers | `film_lib.py` (`kd`, `tip`, `table`, `film`, `short`, `lines`, `tq`, `e_choice`, `e_match`, `e_sort`, `e_order`, `stems_only`, `arrange`, `apply_ids`) |
| Schemes by code | `scripts/diagrams/*.py`: PIL, transparent background, neutral grey free text, meaning colours in chips; check the PNG after drawing |
| Pictures | `pictures.py` (Gemini through the key in `.env`; plain background, no text; people only as faceless types, never real people or the film's characters) and `strip()` in the generator makes several pictures one image so a row never turns into a column |
| **Check the theory (hard)** | `python -X utf8 scripts/check_course.py film.json topic_plan.json [--full]` (theory in `check_course.py`; exercises, quotes against `transcript.txt`, pictures and the plan against the calibration in `check_exercises.py`: errors for new topics, notes for `legacy` ones and for spoiler and lower-case quotes); gen.py runs it without `--full`; `--full` (a few minutes) measures the heights and **must pass before every update of the installed course** |
| **Review by isolated readers** | `review.md` (the checklist and the prompt; **not** `review-english`, which is for another course) and `scripts/dump_review.py` (shards of the course for the reviewers, all four click types) |
| Check the file | `./gradlew :client:checkCourse -Pcourse=build-notes/film/film.zip` |
| Ids of the course in the app | `extract_ids.py` reads the course out of the installed database (read only) into `ids_base.json`; `apply_ids()` gives the new file the same ids |
| **Update by id (keeps the progress)** | close the installed app, then (the data folder of the installed app has a space, so quote it): `JAVA_TOOL_OPTIONS="\"-Dpolylingy.dataDir=C:\Users\<user>\AppData\Local\Polylingy data\"" ./gradlew :client:importCourse -Pupdate=<course id> -Pcourse=build-notes/film/film.zip`; the file must carry the same course id and a **higher `version`** (raise it by 1 every time) |
| Screenshots before / after | `FilmShotsUiTest` (`app/src/desktopTest/.../ui/`, run with `FILM_SHOTS=<spec.json> ./gradlew :app:desktopTest --tests "*FilmShotsUiTest*" --rerun`): the Admin page of a unit with the answers shown, i.e. exercises solved with their explanations; `subset3.py` makes a course of picked exercises, `crop.py` cuts the page into one picture per exercise, `compare.py` puts before and after side by side |
| Height of the theory | `FilmShotsUiTest` with `titles` writes where each topic's theory starts, `measure.py` prints its height in px |

The new `--update` of `importCourse` and `FilmShotsUiTest` were made on the branch `feat/film-shots` (not merged at the time of writing; check `git log`).


## 4a. Sound of the exercises (ElevenLabs)

The app needs **no change**: a `track` block put in the blue "Why this answer" block of an exercise plays a file of the course and shows only after the answer (the explanation does).

- **Model: `eleven_v4` with `language_code: "en"`** (chosen by ear). Multilingual v2 gave the cloned voice (accent label ru-standard) a strong Russian accent; with v4 and the language forced the accent is fine.
  Costs per character: v4 1.0, v4 Turbo 0.5, v3 1.0, Multilingual v2 1.0, Turbo/Flash 0.5. The whole course is about 11 400 characters (129 voiced exercises).
- **Voices:** `ELEVENLABS_VOICE_ID` (the user's cloned voice) for the first speaker, `ELEVENLABS_VOICE_ID_LADY` for the second one in talks; `.env` also has `ELEVENLABS_API_KEY`
  (permissions of the key: Text to Speech, Voices read, Models; a credit cap is wise). The key is never printed.
- **Script:** `scripts/tts_eleven.py`: `text_for(exercise)` (a choice: the sentence with the right answers; a talk: lines by speakers; order: the sentence or the talk; `match` and `sort` are not voiced),
  `speak_lines(lines, out)`, a cache by (model, voice, settings, text) in `audio_cache/`, so only a changed text is paid for. The file is `audio/<exercise id>.mp3` in the zip, so it survives updates.
- In the generator, after `apply_ids`: for the exercises to voice, make the mp3, append `{"type": "track", "title": "Listen", "audio": "audio/<id>.mp3"}` to the blue block, add the files to the zip.
  The current course voices the first exercise of every topic only (13 files); the rest is a matter of a loop.
- Possible later: a field `listen` on the exercise and a ▶ next to "Next →" after the check (needs a format change); not needed for now.

## 5. Open tasks (the user has more ideas)

- The candidate list of 1a is calibrated on one film only; check it on the second film and keep what works.
- A language review of all exercises by independent reviewers (not done: only the one-answer test by the author).
- App ideas: show the topic's theory after the first answer only (it repeats after every exercise); more colours of plates; the layout of long options in `choice`.
- Port the rules to the next film: transcript to file → menu → topics → check → screenshots → import.
