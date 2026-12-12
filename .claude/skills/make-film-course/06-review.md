# Review by isolated readers

`film_check_course.py` proves the form (blocks, quotes, counts, answer leaks). This proves that **the English is right and that every exercise has one answer**, which only a reader who did not write the course can judge. Plan **two rounds**: on the second film the second round still found real defects.

## What a reviewer checks

1. **One right answer.** Does another option also fit? The commonest defect, above all in close pairs. A sentence in which two options fit is rewritten with a marker that excludes the other; if none can (real synonyms) it stays only as a `known_overlaps` case (`04-exercises.md`).
2. **Facts in the explanations** (the topic's theory and each "Why this answer"): untrue, overstated (*always*, *never*, *the only*), invented (an origin, a rule). Region and register claims (*British*, *formal*) with care.
3. **Form and text**: the form the sentence needs, a misspelled option, a broken sentence, a verb that does not agree, a stray quote.
4. **Natural and at the level of the topic**: would a native say it; is it too rare or odd to teach with.
5. **Matching and sorting**: can another pairing, group or order be defended? Is one item in two groups?
6. **The theory against the exercises**: does the theory say what the exercises need?

7. **Scales** (the description of a picture that says "a scale from … to …"): what single thing does the axis measure, and does every word of the topic lie on it? If not, say it as a defect of the scheme: it is a content question, not a look.

Not a reviewer's business: the choice of topics, the look, the pictures, the order. If they say so, it is a proposal, not a defect. Reviewers cannot judge pictures, schemes or sound: the author looks at those in screenshots. A reviewer's "picture description is cut off" is an artifact of the dump.

## Steps

1. **Texts.** `dump_course.py unit.json review/` (the whole unit with the key marked), `student_view.py unit.json review/` (every exercise as the learner sees it, no key), `film_dump_review.py unit.json shards --per-shard 3 [--topics "a,b"]` (shards: questions first, then the key, then theory and explanations; all four click types).
2. **Four fresh agents** (strongest model, no history), each with a topic range of about ten topics. Say the number of agents and the cost to the user first. Never continue an old reviewer; never tell it what was fixed. Give the dump, the student view and the prompt below.
3. **Triage** every finding yourself before changing anything, into `review-decisions.md`:
   - *fix*: a second answer, a wrong key or fact, a bad form;
   - *reject*: the reviewer is wrong (say why); check a quoted film line against `transcript.txt` before believing "this quote is wrong";
   - *ask the user*: taste, or both unsure.
   A finding made by two reviewers is almost always real.
4. **Fix in the generator** (never in `unit.json`) with `fixlib.py`: `R(old, new)` replaces exactly one place and reports a miss, `G(old, new)` every place, `done()` writes. One `fix_<letter>.py` per batch. Reviewers number topics from 1 in their dump; the generator's `t<N>` numbers differ after a dropped topic: match by title.
5. **Round 2** with new reviewers on the fixed course. Stop when what is left is taste or "unsure"; write the open items at the end of `review-decisions.md`.
6. **A topic that cannot be made to hold** after two rounds is dropped (`history.md`: *roll the dice / take a gamble*).

## Defects that repeat (look for them before the review)

- An item with **two right answers** (in every topic of the second film): *coax* fits a flattering item, *petty* fits a burglar, *kidnap* does not need a ransom, *transient* is a police word in American English.
- A theory or explanation that is **too narrow or false** ("only", "always", "usually", an invented rule such as "shrewdness is about people").
- The definition stands in the stem and gives the answer away; the same scenario repeated in two items.
- British spelling or vocabulary in an American course; IPA with two primary stresses.
- Hyphenated or absurd distractors; a newspaper headline that does not match the sentence.
- A topic whose words cannot be told apart by meaning.

## The prompt (one per range)

> You are a native speaker of English and an experienced teacher of English as a foreign language (upper-intermediate to advanced learners). You have never seen how this course was made and know nothing of its authors; judge only what is on the page. You may not use the web; rely on your own knowledge, and say "unsure" where you are not sure instead of guessing.
>
> Read <path>: topics of a vocabulary course made from a film, each with its exercises. All exercises are done by clicking. In `choice` the options of each blank are listed alphabetically and ONE is right; in `match` the right column is shuffled; in `sort` the items are in one list and go into the groups; in `order` the parts are shown shuffled and go into one sequence. Under the questions come the KEY, the topic's theory and the explanation of each exercise.
>
> For each topic: 1. Solve every exercise from the QUESTIONS part alone, BEFORE you read the key; write down every exercise where a second option, pairing, group or order can also be defended. 2. Read the key, the theory and the explanations and check: (a) one right answer; (b) every claim in the theory and in each explanation (untrue, overstated, invented, region or register wrong); (c) the form of the word and the text; (d) is the sentence natural and at the topic's level; (e) does the theory fit the exercises.
>
> Report, per topic, only real problems: exercise number, what is wrong, a concrete fix (a replacement sentence when the exercise has to go: one answer, a situation that excludes the other options, not a definition). Mark each "certain" or "unsure". No redesign, no proposals about the order or choice of topics. Under 700 words per topic.
