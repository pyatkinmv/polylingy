# Why the rules are what they are

Not needed to work. Read it when a rule is questioned, and add to it when a new rule comes out of a film (with the reason and the numbers).

## Theory

- **The skeleton "picture first, Key Difference second, In the film last" in every topic** was rejected: it made the first film's topics read as one template. Hence the 4–6 blocks chosen per topic, the limit of the same skeleton in 3 topics, never two in a row, and the written plan (`why`) per topic.
- **The theory once doubled in height** after a remark "too short" was over-applied. Hence the cap of 1400 px and the floor of 750 px, measured in the real app, and the rule "one remark is not a new law".
- **A "Common mistake" made up to fill a template** was refused by the user; a warning plate is for a real mistake or a rude word. Same for an invented etymology.
- **A card that mixed unrelated things** (*a port in the storm / any port in a storm / safe haven / refuge*) was found artificial and rebuilt. Words that differ only by habit are not a topic.
- **The one-word-two-meanings table** (*set off*: a person, a thing, a journey) was praised: use a table where a word has several senses, not everywhere.
- **Phrases invented for a word that has none** were rejected: drop the block.
- **Schemes of squares and dots imitating objects** were a sign that pictures were needed; four such topics of the second film were redrawn as picture rows at the user's request.

## Exercises

- **Typing was removed**: the course is for quick clicking.
- **Outside options** (*tax haven*, *sluggish*, *amn't*) made exercises guessable: options only from the words of the topic (`stems_only`).
- **Two right answers** was the main defect of every topic of the second film in the first review round. Hence the close-pair method (separating marker, `separator`, `known_overlaps`) and the rule to read each item with every option.
- A cue that is the definition of the word ("kindness that makes you want to help") gives the answer away; use a situation.
- The talk with several gaps (a short dialogue with bold names) was liked; a sort on clues was praised.

## Selection

- **By-eye choice found about a third of the words the user would take** (25 of ~81 on the first film), all of them accepted: high precision, low recall. Hence the readers + program method and a page where the user clicks.
- **Reading the film in five parts**: the middle of a long text is read worst (52 % of known words in the middle third against 75 % in the first and last thirds).
- **Five agents cost about three times one agent in sequence** (79k tokens each; the start of an agent is its main cost). One reader on parts 2–5 in sequence, part 1 apart.
- **The program alone** found about 13 of 40 hidden words; more than 400 candidates add little.
- **Generated words**: the first film was built at 50 %, the user lowered it to 40 % of all words (counted over all topics together). Generated words are not simpler than the film's words and do not teach English in general.
- **Topic proportions**: 49 topics for 54 film words (one film word each, rest generated) was too many; 19 topics (2.8 film words each, four words forced into a topic) too dense; 25 topics was accepted. About 45–75 topics per 100 film words.
- **Groups 1/2/3** of the calibration are priorities of useful words, not good and bad; group 3 is not negative. The target level of the learner is B2–C1.
- **Words in the prompt as examples came back as "found"**: never put calibration words into a prompt.

## Media

- **ElevenLabs model**: multilingual v2 gave a cloned voice a strong Russian accent; v4 with the language forced to English fixed it.
- **Gemini people**: allowed as faceless types; the first idea "no people" was a copied rule, not the user's. Real people, celebrities and film characters are never drawn.
- **"10 pictures per unit"**: not a rule of film courses. The second film has 25 generated pictures in 37 topics.
- Paid generation only after the user names or agrees the number.

## Media after publication

- **Dune unit, 8 topics (version 3 of Movies English, 2026-12-06):** 31 Gemini pictures (desert palette, faceless people) replaced the code-drawn cards where the words are objects, scenes or actions (scattered/scant/parched/sparse, shatter/chip/crack, dock/land/take off, plume/cloud/puff, harvester/crawler/silo/beacon, breach/trespass/encroach, spotter/scout/lookout, sift/winnow/vet). Five pictures were drawn again (too small, a cloud like a mushroom). Abstract topics (defy, yield, plain to see) stay with the code-drawn cards.

- **Scale schemes that were not scales (found 2026-12-07):** 6 of 6 scales in the Dune unit and about half of those in units 4 and 5 put words on one arrow that do not differ in one thing (*pushover / weakling / wimp* are three kinds of weakness; *warfare* is a way of fighting, not a bigger war; *vastly / by far* differ in sentence pattern). Hence the axis test in `03-topics-theory.md`, `scale_axis` in the plan (checked by `film_check_course.py`) and point 7 of the reviewers' list. Eight scales of register and tone were kept: they were real.

## Review and updates

- **Courses live on the server (since app 0.9.0).** The installed app has no import; a course reaches it through the catalog (Library). Importing into the installed app's folder caused two data folders (a Store build of the desktop client sees a virtual copy of `%LOCALAPPDATA%`) and a "lost" course; hence the rule: the base of an update is the server's archive (`fetch_course.py`) and the way in is `publish.py`.
- **State on 2026-12-06:** Movies English on the server is version 2 with five units: *You Can See Everything* (38 topics; its unit id is a random UUID from before the slug rule), *The Silence of the Lambs* (37), *Dune: Part One* (42), *One Flew Over the Cuckoo's Nest* (38), *The Green Mile* (45): 200 topics, 2884 exercises. Units 3–5 were made on another machine in other sessions with the same kit; their unit ids equal `uuid5(NAMESPACE_URL, "polylingy/movies-english/<slug>")` for the slugs `dune-part-one`, `one-flew-over-the-cuckoos-nest`, `the-green-mile` (checked), and the slug of unit 2 is `the-silence-of-the-lambs`. The generators of units 1 and 3–5 are not in the kit; only the finished units are on the server. The example in `example/course.json` (13 topics) is an earlier build of the first film.

- **Two rounds**: the first round of the second film found two right answers, false "only/always" statements, IPA and spelling faults; the second still found real defects (coax can flatter, kidnap needs no ransom, nemesis is also the standard word for a hero's chief enemy). A third round would find taste.
- **Dropped**: *roll the dice / take a gamble* (two rounds: the phrases cannot be told apart by meaning). **Rebuilt**: *stink of the lamp / rube / bumpkin* became *rube / bumpkin / hick* (the film's phrase is not English vocabulary).
- **Kept although doubtful**: buildings (*barn / chapel / orphanage / dispensary*) and body parts: the words are not confusable, the exercises are plain vocabulary with pictures.
- **Reviewers redesign**: their proposals about topics, order and look are proposals, not defects.
- **Quotes**: a reviewer called a real film line wrong twice; always check the transcript first.
- **Renaming a topic after the first publication resets its progress** (ids come from titles). The same holds for rewriting the sentence of an exercise.
- **Spelling**: the second unit was converted to American spelling after review; the first unit was written earlier and has not been checked.
- **Unit 2 sound**: three exercises per topic; unit 1 has the first only.
