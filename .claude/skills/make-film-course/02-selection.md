# Selection: from a transcript to a list of topics

## 1. Candidates (phase 2)

Goal: up to 400 candidates, each with its meaning in the line, on one page of the transcript where the user clicks what to take. One pass, no second model pass.
The candidate page has no "good/bad" groups, only "take / not". The groups 1/2/3 of the calibration files are **priorities** of words the user found useful (group 3 is not negative).

1. **Split**: `film_split_parts.py transcript.txt chunks --parts 5` writes five equal numbered parts. A reader finds the middle of a long text worst (in a test it found 52 % of the known words in the middle third of a film against 75 % in the first and last thirds), so the film is read in parts.
2. **Readers**: one isolated agent reads parts 2–5 one after another, writing each table before the next part; part 1 may be a separate run. Prompt: `reader-prompt.md` and the part files only, no other file. 60–70 items per part, strict maximum; output a tab table `rank, item, line, type, meaning in Russian` (the meaning is for the user, who reads Russian; change the language in the prompt for another user).
   Five agents, one per part, cost about three times more (the start of an agent is its main cost); the whole film in one pass finds fewer items.
3. **Merge**: `film_merge.py transcript.txt <tables> marks.json --merged merged.tsv`. The program (spaCy items + a random forest trained on the calibration words of the first film, `film_suggest.py`) ranks every item. An item found by both comes first, then the reader's, then the program's best single words, in an equal share for each part, up to 400 in all. The program's items have no meaning.
4. **Page**: `film_pick_page.py transcript.txt marks.json choose.html`. Green = both found it, blue = reader only, orange = program only. One click takes a place, the meaning shows under the word when pointed at; "Add selection" adds a place that is not marked; "Copy picks" copies the result. Give the file to the user to open in a normal browser (a preview pane may not run scripts).
5. **Check against known words** (only while calibration exists for the film): `film_check_picks.py`.

Results to calibrate against:
- First film (90 known words): readers in five parts, 335 items, found 71 (group 1: 36 of 37); with the program, up to 400 items, 73. One pass over the whole film found 55 alone. The program alone found about 13 of 40 hidden words. More program items add little.
- Second film: the user picked 108 items from 400 candidates; 107 were among the candidates (loose text match). See `calibration/silence-of-the-lambs-selection.md`.
- The words missed are mostly group 3 and plain words that the learner half-knows.

Lessons for the reader prompt (each cost a run): say **what the items are for** (each becomes a topic: theory and exercises); a single word stays a single word and a sentence is never an item; never put words of the calibration list into the prompt as examples (they come back as "found"); the beginning and the end of a prompt weigh most, so the priority is said in both; when asked to condense, do not shrink 13 principles to 4: 6 to 8 is meant.

To improve the ranking for the third film and later, retrain the program on the picks of all earlier films (`film_suggest.py` reads `calibration/you-can-see-everything-selection.json`; the second film's picks are in `calibration/silence-of-the-lambs-picks.tsv`: add them as known targets when you have time).

## 2. From picks to topics (phases 3–4)

Principles (from the first film's second iteration, confirmed on the second film):

1. **The words of a topic are close enough to be confused**: the same part of speech and the same grammatical frame, close or neighbouring meaning. Then the exercise makes the learner choose by meaning. Words that differ in form (a verb with two nouns) or in field (*warden / conjugal visit / strip search*) are answered from the form and the context: rejected.
2. **A topic is a contrast, not a theme.** A list "about prison" or "formal words" is not a topic.
3. **Generated words** (neighbours the film does not contain) are written in [square brackets] in the menu. **At most 40 % of all words, counted over all topics together**, not in each topic. They are not simpler than the film's words and are not there to teach English in general; the aim is to take the film apart.
4. **Size of a topic: three words are enough** (median 3, sometimes 2 or 4); never pad to four. Number of topics by proportion: about 45–75 topics per 100 film words (1.3–2.2 film words per topic). 25–40 topics for a film.
5. A topic with a word of group 1 and a word of group 2 counts as group 1; topics made only of group 2 words are optional.
6. A film word with no partner among the film's words may get its own topic with generated neighbours (counts against the 40 %), or is left out. A word with several meanings (*bring up*) is taught in all of them.
7. Words are taught in the **neutral form** (*obscure*, not *obscuring*); the first exercise carries the film's line in the film's form.
8. **Every topic has at least one word from the transcript**; the other words are equally important.
9. A topic whose words cannot be told apart by meaning (reviewers cannot find a sentence that excludes the neighbour) is **dropped**, not patched. A line of the film that is not English vocabulary (a pun, a name) is not a topic word.
10. No grammar topics, no reductions (*gonna*, *wanna*), no filler words, no wordplay. Colloquial forms like *ain't* are fine. Cultural references are not exercises: they go into the examples and the explanations.
