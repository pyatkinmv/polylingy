# The theory of a topic

The theory page is the topic's `explanation`. The app shows it after **every** answered exercise, under the exercise's own explanation, so it must be compact.

## Required and chosen blocks

- **Always: Key Difference** (a `tip` of kind `rule`): every word of the topic with a tone mark `=={n}word==` (n = 1, 2, 3 … one tone per word), American IPA, the meaning, a pattern or an example; forms in brackets (*(noun: indictment)*).
- **Always: In the film** (a `tip` of kind `culture`, terracotta): every neutral line of the transcript that has a word of the topic, quoted **verbatim** from `transcript.txt` (`tq()` cuts the exact piece and checks it), the word in bold, a one-line grey gloss under it. If no line is neutral (no plot fact in its own words), there is no block; the plan says why (`no_film_reason`).
- **4–6 blocks in total.** The others are chosen for what the words of this topic need, from the menu below, or invented. **Never one skeleton for all topics**: the same sequence of block kinds in at most 3 topics and never in two topics in a row. The variety comes from the middle blocks.
- **Plan first**; the check enforces it. For every new topic `topic_plan.json` has `why` (what the words need and why these blocks), `visual_kind` / `visual_why`, and, if present, `warning_reason`, `no_film_reason`, `separator`, `known_overlaps`. Show the user a table topic → blocks → why before generating.
- **One visual is enough.** Do not add a second scheme or a block only to look different or to reach four blocks. A picture topic is carried by its pictures with a short caption under each; a scheme is added only when it shows something the pictures cannot.
- **Phrases**: when there is a block of phrases it covers **all** words of the topic, as a short list (never a table), 3–5 lines, one line each, an example only when the meaning is not obvious. If a word has no common set expressions, **do not invent them**: drop the block and put something the words really need.
- **Tables** only where something is compared or a word has two senses; not several in a row. Word forms go in brackets in Key Difference, not in a table.
- **A warning** (amber) only for a real mistake or a rude word; never a "Common mistake" made up to fill a template. Etymology only when certain (*scot-free*: *scot* = a tax).
- No second language inside the course (no notes, no tables of equivalents). The text of the theory and of exercises says nothing about the film's plot or the source, except in the In the film plate.

## Picture or scheme: two questions

Asked of every topic; the answers go into the plan as `visual_kind` and `visual_why`.

1. Can a recognisable scene or object be named for **every** word, one a viewer understands without a caption? If yes, generate pictures (a row with a caption under each).
2. Does the picture show the **difference** between the words? If the words differ by an attitude, an order, a scale, a register or who does what to whom (a timeline of a case, a scale of strength, roles, formal and informal), a picture shows a scene but not the difference: draw a scheme or a table.

**The axis test for a scale scheme.** A scale (an arrow with the words on it) is allowed only when **one** thing is measured and **every** word lies on it: size, intensity, formal to casual, warm to insulting. Write that thing in one line in the plan (`scale_axis`: "formal to casual", "how big"). If the words differ in what they mean (a weak body, a coward, an easy mark), in the sentence pattern they take (*vastly better*, *by far the best*) or in who says them to whom, there is no axis: use a row of pictures, a table, or small dialogues. Two words that sit almost in the same place, or a label that has to say "also …", mean the same: not a scale. Three scales of the Dune unit (*pushover / weakling / wimp*, *warfare / battle / hostilities*, *hell of a / tidy / hefty*) were stretched this way and redrawn.

A scheme whose shapes imitate objects (squares for pieces, dots for amounts) is a sign that pictures were needed. People may be generated when the scene needs them, as faceless types in the same flat style; never a real person, a celebrity or a character of the film. Details: `05-media.md`.

## Height and look

- **Height of the theory: 750–1400 px** at a window width of 832. A shorter one is a topic that was not thought through. `film_check_course.py --full` measures every topic in the real app and fails outside the range. Do not guess.
- Images are `large` in all the film courses made so far: schemes, and the row of Gemini pictures with captions (1200–1290 px wide). A single square picture may be `medium`.
- Plates: green (`rule`, `note`, `tip`), blue (`fact`, used **only** for "Why this answer"), amber (`warning`), terracotta (`culture`, "In the film"). Tone marks `=={n}word==` give each word its colour.
- **IPA**: American, from CMUdict (`film_ipa.py`), never from memory. Where the big dictionaries disagree with CMUdict they win (`OVERRIDES` in `film_ipa.py`, e.g. *evasive* /ɪˈveɪsɪv/). Words missing from CMUdict (*batshit*, *ain't*) are written by hand. A word has **one primary stress** (a compound or phrase: one ˈ, the other stresses ˌ). The font draws IPA fine.
- **American English**: spelling (*neighbor*, *favor*, *criticize*), vocabulary (*trash*, *vacation*, *senator*, *in the fall*), the label "American" where a region is named.

## Menu of blocks

Open list: if the words need something that is not here, invent it and add it here. Mandatory: 1 and 31.

**A. Differences and rules**
1. Key Difference (mandatory): the words, IPA, meaning, an example, the pattern or preposition.
2. A comparison table (word / about / goes with / example).
3. "Look at…": which words in the sentence show which word to choose (clue → word).
4. A decision scheme: 2–3 yes/no questions lead to the word.
5. A scale (strength, degree, formality).
6. An overlap diagram: where both words fit, where only one.
7. A zone of interchangeability: when both words do, when not (honestly).
8. A quick test: one trick for choosing.
9. A table of patterns: preposition, government, transitivity, number (*convicted of*, *sentenced to*).
10. Colour: positive, neutral, negative.

**B. Mistakes**
11. A typical mistake of learners (a real one): ✗ → ✓.
12. False friends of the learner's language: the double that misleads.
13. A map of equivalents: one word of the learner's language, several English words (only if the plan says why; the course text stays English).

**C. Forms and sound**
14. A table of word forms (verb, noun, adjective, adverb) with IPA.
15. Transcription and stress (inside Key Difference).
16. Say it right: silent letters, a stress shift, words that sound alike.
17. How it sounds in speech (weak forms, linking), when the word is known for it.
18. A word taken apart (prefix, root, suffix), only when it helps.
19. A phrase or idiom taken apart (*put + a pin + in it*).
20. Etymology (only if certain).
21. An association or mnemonic (an image, a sentence).

**D. Use**
22. Phrases and set expressions with a gloss (all words of the topic).
23. Idioms and phrasal verbs on the theme.
24. Proverbs and set sayings.
25. Register and variety: formal/informal, American/British, news/court/slang.
26. Where the word is found (a courtroom, a kitchen, a meeting).
27. Frequency: common, rare, old-fashioned.
28. A ladder of synonyms and antonyms.
29. A table "other meanings" (one word, several senses).
30. Related words (*grand jury*, *indictment*).

**E. Context**
31. In the film (mandatory when a neutral line exists): a quote for each word that is in the transcript.
32. A mini-scene with the words highlighted.
33. A sample dialogue (bubbles).
34. A newspaper clipping, a letter or a chat with the words highlighted.
35. News headlines: the pattern in which the word occurs.
36. A cultural note.
37. Background: what the realia means.

**F. Visual elements** (almost obligatory; if none fits, write why in the plan)
38. A scheme of a process by code (*indict → trial → …*).
39. A timeline.
40. Gemini pictures (objects, actions).
41. A row of pictures with captions.
42. A comic scene (Gemini).
43. A table as a visual (coloured header).
44. A map of collocations (the word in the centre, partners around).
45. A before/after pair.

**G. Links**
46. A link to related topics (`seeAlso`).
47. A self-check card: a question to ask yourself.
