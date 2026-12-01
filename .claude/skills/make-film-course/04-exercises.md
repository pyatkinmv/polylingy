# Exercises

**Click only**: `choice`, `match`, `sort`, `order`. Never typing (`gaps`, `fix`, `expand`, `table`, typed `pictures`). The course is for quick clicking. JSON of each type: `07-course-format.md`; a topic of `example/silence-of-the-lambs.json` shows all four.

## Counts and order

- **10–15 exercises per topic, at least 10 plain `choice`**; the rest `match`, `sort`, `order`, and **one talk with several gaps** (a short dialogue in plain text, three gaps, in the middle of the list).
- The first exercise is a plain sentence that carries a line of the film (if it has no spoiler); the other exercises use any natural forms of the words.
- Not more than two plain choices in a row; more plain ones towards the end (`arrange()` in `film_lib.py` orders them). The course has `picker.exercise: in-order`, so the order of the list is the order of the lesson.
- A newspaper clipping (`look: newspaper`) at most once per topic, never first or last. Emails and chats are too narrow.
- Sound: the first three exercises of a topic are voiced (`05-media.md`). `match` and `sort` are not voiced.

## `choice` (the main kind)

`{{right|other|other}}` inside one sentence; the first option is the right one (the app shuffles). A good sentence:
- has **one right answer** among the options: read it with each option; the context excludes the others but does not name the answer;
- is natural, with people and places of ordinary life, and self-contained;
- uses as options **only the words of the topic**, in the form the sentence needs (*stirred / whisked / beaten*). Two options when only two of the words can fit. **Never a word from outside the topic** (an outside option makes the exercise guessable; `stems_only()` fails the build on one);
- where two words of the topic really fit, changes the sentence or is dropped; an exercise whose explanation says "also possible" is wrong (the only exception is below);
- never asks to choose a whole sentence (the layout breaks).

## `match`, `sort`, `order`

- `match`: definitions (word ↔ meaning) or phrase ↔ meaning; no extra options from outside the topic; every pair is explained.
- `sort`: clues, endings or situations into groups named by the words of the topic (3–6 groups, a few items each); the explanation goes group by group. Sorting on clues was praised.
- `order`: events of a process (*indict → trial → verdict → sentence*) or lines of a short talk; `parts` for phrases, `answer` for words of a sentence (no `accept` unless the same tiles).

## Close pairs: say so, and still give each word an exercise that only it fits

When words are near-synonyms, the theory says honestly that they are close and what separates them: **register** (formal or informal), **region** (British or American) or **collocation** (what it goes with). Then each separating feature gets at least one exercise with a **marker** that makes only one word possible: a formal letter or a court against a text message; a London tailor against a Texas ranch; a fixed partner (*file a patent*, *lodge a protest*).

- **Try hard for one answer**: rewrite the sentence or drop it before accepting two.
- The cue is a situation or a marker, never the definition of the word (*She stayed late to help every patient*, not *kindness that makes you want to help*).
- Honest limit: for words that really are interchangeable in some use (*file* or *lodge* a complaint, *bring up* or *broach* a subject) a clean exercise sometimes does not exist. An exercise with two defensible answers is then allowed **only** if the theory says the two are interchangeable there, the "Why this answer" says the other word would also do and what the chosen one adds, and the plan lists it under `known_overlaps` (topic, exercise, reason). At most two per topic, never the first exercise; the others must still separate the words.
- The plan says by which feature each close pair is told apart (`separator`: `register`, `region`, `collocation`) and which exercises carry it.

## Words and forms

- Key Difference teaches the neutral form of a word (*obscure*, not *obscuring*; *lead someone on*, not *led these men on*). The first exercise carries the film's own form.
- Do not state in a definition or a stem what the answer is: no question that names the answer, no repeated word that gives it away, no hyphenated or absurd distractors.
- Do not repeat the same scenario in two items of a topic. Contractions in the lines of a talk are natural; keep them.
- Every claim in a stem or an explanation is true for American English (check with a dictionary): "only", "always", "usually" are the usual sources of error.

## Explanation of an exercise ("Why this answer")

Always a blue `fact` block "Why this answer", 2–4 sentences about **this** exercise: which words of the sentence point to the answer, why the nearest option does not fit here. `match`: why each pair; `sort`: each group and the hard items; `order`: why this order; talk: each gap. A picture can sit inside it (after the answer, so it does not give the answer away).

## Ids

An exercise keeps its id when its text and its right answers stay (`ekey` in `film_lib.py`): rewriting the explanation does not lose progress; a changed sentence is a new exercise.
