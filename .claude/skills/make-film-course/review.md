# Isolated review of the exercises of a film course

For `Movies English` and other courses made with this skill. It is **not** `review-english` (made for the course `English Usage Exercises`: another format, other blocks)
and not `review-course` (Buryat). The checklist below was taken from `review-english` and cut to what fits a film course.

`check_course.py` proves the form (blocks, quotes, exercise counts, article and answer leaks). This proves that **the English is right and that every exercise has one
answer**, which only a reader who did not write it can judge.

## What a reviewer checks

1. **One right answer.** Does another option also fit the sentence? This is the commonest defect, above all in close pairs. A sentence in which two options fit is
   rewritten with a marker that excludes the other; if no marker can (real synonyms), it stays only as a `known_overlaps` case (SKILL.md) and the explanation says so (SKILL.md, close pairs): a formal or a casual situation, a British or an American detail, a fixed partner.
   The cue must be a situation, not the definition of the word.
2. **Facts in the explanations** (the topic's theory and each "Why this answer"): untrue, overstated (*always*, *never*, *the only*), invented (an origin, a rule).
   Region and register claims (*British*, *formal*) are checked with care.
3. **Form and text**: the form the sentence needs, a misspelled option, a broken sentence, a verb that does not agree, a stray quote.
4. **Natural and at the level of the topic**: would a native say it; is it too rare or odd to teach with.
5. **Matching and sorting**: in `match`, `sort` and `order`, can another pairing, group or order also be defended? Is one item in two groups?
6. **The theory against the exercises**: does the theory say what the exercises need, and do the exercises not need what it leaves out?

Not a reviewer's business: the choice of topics, the look, the pictures, the order of topics. If they say so anyway, it is a proposal, not a defect.

## Steps

1. Make shards: `python -X utf8 .claude/skills/make-film-course/scripts/dump_review.py build-notes/film/film.json build-notes/film/review-shards --per-shard 3 [--topics "ruse /,bring up"]`.
2. One new `Agent` per shard (`general-purpose`, background, a strong model), no history, with the prompt below. Say the number of reviewers and the cost to the user first.
   Never continue an old reviewer; never tell it what was fixed.
3. **Triage** every finding yourself before changing anything: *fix* (a second answer, a wrong key or fact, a bad form), *reject* (the reviewer is wrong: say why),
   *ask the user* (taste, or both unsure). Write the triage into `build-notes/film/review-decisions.md`.
4. Fix in the generator (never in `film.json`), rebuild (`check_course.py` runs), raise the course `version`, update by id.
5. A second round with new reviewers on the fixed shards only. Stop when what is left is taste or "unsure".

## The prompt (one per shard)

> You are a native speaker of English and an experienced teacher of English as a foreign language (upper-intermediate to advanced learners). You have never seen how
> this course was made and know nothing of its authors; judge only what is on the page. You may not use the web; rely on your own knowledge, and say "unsure" where
> you are not sure instead of guessing.
>
> Read <path>\shardNN.txt: topics of a vocabulary course made from a film, each with its exercises. All exercises are done by clicking. In `choice` the options of each
> blank are listed alphabetically and ONE is right; in `match` the right column is shuffled; in `sort` the items are in one list and go into the groups; in `order` the
> parts are shown shuffled and go into one sequence. Under the questions come the KEY, the topic's theory and the explanation of each exercise.
>
> For each topic: 1. Solve every exercise from the QUESTIONS part alone, BEFORE you read the key; write down every exercise where a second option, pairing, group or
> order can also be defended. 2. Read the key, the theory and the explanations and check: (a) one right answer; (b) every claim in the theory and in each explanation
> (untrue, overstated, invented, region or register wrong); (c) the form of the word and the text; (d) is the sentence natural and at the topic's level; (e) does the
> theory fit the exercises.
>
> Report, per topic, only real problems: exercise number, what is wrong, a concrete fix (a replacement sentence when the exercise has to go: one answer, a situation
> that excludes the other options, not a definition). Mark each "certain" or "unsure". No redesign, no proposals about the order or choice of topics. Under 700 words
> per topic.
