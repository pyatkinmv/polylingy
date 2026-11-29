# Exercises of a film course

Only four types, all by clicking: `choice`, `match`, `sort`, `order`. Examples are in `example/course.json`.

## `choice` (the main kind, at least 10 per topic)

`{{right|other|other}}` inside one sentence; the first option is the right one. Several gaps in one text are a "talk": a short dialogue with bold names and `\n` between lines,
three gaps, in the middle of the list.

Good sentence:
- one right answer among the options (read it with each); the context excludes the others, but does not name the answer;
- natural, with people and places of ordinary life; self-contained; the sentence of the first exercise carries a line of the film;
- the options are the words of the topic in the form the sentence needs (*stirred / whisked / beaten*; *put a pin in it / shelve it / drop it*). Two options when only two of the words
  can fit; **never a word from outside the topic**;
- where two words of the topic really fit, change the sentence or drop it; an exercise whose explanation says "also possible" is wrong.

## `match`, `sort`, `order`

- `match`: definitions (word ↔ meaning) or phrase ↔ meaning; no `extra` options from outside the topic; every pair is explained.
- `sort`: clues, endings or situations into groups named by the words of the topic (3–6 groups, no more than a few items each); the explanation goes group by group. A sort on clues was praised.
- `order`: events of a process (indict → trial → verdict → sentence) or lines of a short talk; `parts` for phrases, `answer` for words of a sentence (no `accept` unless the same tiles).

## Explanation of an exercise

Always a blue "Why this answer" block with 2–4 sentences about this exercise. Pictures of the topic may sit in it, after the answer.
`match`: why each pair; `sort`: each group and the hard items; `order`: why this order; talk: each gap.

## Order and count

10–15 per topic; first a plain choice with the film's line; then plain choices mixed with the special ones, not more than two plain ones in a row; at least ten plain ones; one talk;
a newspaper clipping at most once per topic, never first or last. The course has `picker.exercise: "in-order"`, so the order of the list is the order of the lesson.

## Ids

An exercise keeps its id when its sentence keeps its right answers (`ekey`): rewriting the options or the explanation does not lose the progress. A changed sentence is a new exercise.
