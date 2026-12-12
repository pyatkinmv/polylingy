# Phrasebook course: playbook

State on 2026-12-12: course **«Слова на каждый день»** published on the server (id `7cea13f0-9e1b-521c-b941-2084920f7854`, server version 4), units **Français** and **Polski**
(unit id `uuid5(URL, "polylingy/basic-phrases/fr")`; the course id is `uuid5(URL, "polylingy/basic-phrases")`: both are fixed in `gen_unit.py`, never change them).
Work folder of the French unit: `build-notes/phrases-fr/` (git-ignored: the topics, generator, sound and pictures are NOT in the repository by the user's decision; the published course on the server is the copy: `fetch_course.py` brings it back as a zip, but the generator and the decisions would be lost with the folder, so keep a copy of the folder).

## 1. What the course is (the user's decisions)

- **One course, one unit per language.** The unit is titled in its own language ("Français"). Planned next: Polish, Ukrainian, Spanish, Arabic, Urdu, Hindi, Buryat (last, no sound possible).
  Ukrainian may be a little broader, since it is close to Russian.
- **Purpose: contact with people, not travel.** Basic words and phrases that soften communication: hello and goodbye, how are you, thanks and sorry, introductions,
  congratulations and praise, at the table, wishes, "I did not understand". No transport, tickets, restaurants as logistics.
- **Explanations, translations and instructions in Russian.**
- **Every phrase is shown as:** the original (original script if not Latin), a Cyrillic reading (stress = a capital vowel, nasals as `(н)`), a Russian meaning, "when to use", plus a
  note on pronunciation, and **sound (mandatory)**. Arabic, Urdu, Hindi: original script + transcription + pronunciation features + sound.
- **Volume of a unit: compact, 8 topics, 5–6 phrases each (about 40–45).** Topics of French: 1 Здороваемся и прощаемся, 2 Как дела?, 3 Спасибо, пожалуйста, извините,
  4 Знакомимся, 5 Поздравляем и хвалим, 6 За столом, 7 Пожелания, 8 Не понял, повторите. A new language follows the same menu, adapted (not translated word for word).
- **Exercises: click only, no typing; they must make the learner think** (the user doubted plain "phrase → translation"): situation → phrase, choose the reply in a dialogue
  (`**Name** text` lines with a blank), listen and choose the meaning (audio layer), order the lines of a dialogue, match phrase ↔ situation, sort situations into phrases,
  a letter or message with a blank in an `email` frame, a "what to do" question (culture). 10–13 per topic. Distractors are plausible; the answer is not visible from the task.
- **Theory elements the user asked for:** bubble dialogues with portraits and sound, letters and cards (`situation` with `frame: email`), schemes (tu/vous, time of day), a scene
  picture in every topic, culture notes.
- **Heroes:** Léa (female, voice 2) and Marc (male, voice 1), faceless flat portraits; the same two in every language.
- **Name and cover (decided):** the course name "Слова на каждый день"; covers: two overlapping speech bubbles (course), a speech bubble in the colours of the language's flag (unit).

## 2. Anatomy of a topic (`topic = {"title", "explanation": {"format": "blocks", "blocks": […]}, "exercises": […]}`)

1. a scene picture (one per topic, from a sheet);
2. `tip rule` "Главное" (what to say when, in two or three lines);
3. the table of phrases: `Фраза` (with a play button) | `Читается` | `Значит` | `С кем и когда`;
4. a scheme drawn by code where it helps (time of day in topic 1, tu/vous in topic 2);
5. `tip tip` "Как это звучит": three or four notes on pronunciation;
6. two or three short bubble dialogues with Léa and Marc, a sound and a translation on every line;
7. a letter or card in a frame (topics 3, 5, 7), a `tip culture`.
Exercises end with an explanation "Почему так" and a `track` "Послушать" of the French sentence or the whole dialogue.

## 3. Sound (ElevenLabs): what we learned

- Voices of the user's account are **clones of Russian speakers**. A French text read by them carries a Russian accent: the Russian trilled "р", final "т" (salut, bon appétit),
  nasals dropped. Setting `language_code="fr"` is sent and is correct: the language is not the problem, the voice is. Voice 2 ("Настя") is milder than voice 1.
- **The user decided to keep their voices for French** and fix single phrases locally. For the next languages this is open (see §7). Native voices exist (tested: Victor Belair
  `Bb0LeFwVTiJxXB9sE5K6`, Paula M `r77acJhQ7tAysM3mQTBA`, both parisian, free to use); they sound better but would be other people than Marc and Léa. For Arabic, Urdu, Hindi, native voices are a must.
- **Context voicing** (the working local fix): the phrase is voiced inside a sentence of its own and cut out by the timestamps (`/with-timestamps`, `mp3cut.py`): from the first letter
  −0.06 s to the **last letter** +0.12 s (not the "!": its time includes the pause and the next sentence leaks in). The long frame "Deux amis se rencontrent. … Ils sourient." works
  but burns characters; a **short French word and a full stop** works as well for one word (`Pardon` = «Merci. Pardon.», tail +0.2 s; chosen by the user). The user does not like a frame
  with a colon or a quotation («… : « X »») because the word comes out short and hurried. Phrases to voice so are listed in `IN_CONTEXT` of `phrase_lib.py` (each entry is a decision the user approved by ear).
- **Spoken ≠ shown.** The text on the page may carry `/`, `(e)`, `…` ("Enchanté / Enchantée"); `say()` strips them before voicing (the user heard "слэш" once).
- A clip is named by the hash of voice + text (+ the frame), so changing a text creates a new clip and the old one stays in `audio/`; never delete `audio_cache/` (a clip costs characters).
- Format `mp3_44100_64`, model `eleven_v4`. The app plays the files with JLayer.
- Costs so far (French): about 8000 characters for the whole unit with all comparisons and redo.
- **How the user approves sound:** an HTML page with two players per row (was / is, or ours / native). A page over ~1 MB did not play in the viewer: make pages of ≤20 rows (~600 KB).
  Compare pages are built from the same dict `SAID` that `say()` fills.
- An idea of the user, not built: a **setting in the app to choose a voice set**, and a second set generated beforehand. Systemic, not now.

## 4. Pictures (Gemini) and schemes

- Style in `build-notes/phrases-fr/style.txt` (flat vector, muted dusty blue / terracotta / mustard / sage, cream background, faceless people, no text).
- **One request = one sheet** (the user's economy rule): heroes (1×2), scenes (2×2, four topics per sheet), covers (1×2). `pictures.py` takes a sheet spec in `prompts.json`
  (`{"prompt", "ratio", "sheet": {"rows","cols","names"}}`); `sheets.py` cuts the panels (the bounding box of what differs from the background inside each cell). For cutting to work the
  panels must stand on a background different from the sheet's. Portraits came out with a faint frame and had to be cropped by hand; ask for tiles with a solid coloured background.
- A scene panel comes out at about 350×350 px: fine on screen. Look at every sheet at full size before using it.
- Covers: a tile filled to the edge, then 7 % cut from each side and shrunk to 256 px (about 50 KB, the limit is 250 KB).
- Schemes (time of day, tu/vous) are drawn by code (`templates/scheme_*.py`) with `course-tools/scripts/fonts.py`: transparent background, neutral grey text, meaning colours in chips.
- `image_info.json` records the prompt and description of every picture; `img()` copies them into the `image` block.

## 5. Build, check, review, publish (the steps)

1. `export COURSE_TOOLS=<repo>/.claude/skills/course-tools/scripts`, work in `build-notes/phrases-<lang>/`. Copy `templates/*` and write the topics (`topic1.py`…) with the helpers.
2. **`NO_SOUND=1 python gen_unit.py`** to build without calling ElevenLabs (missing clips are skipped). **Careful:** the flag must be in the environment of every python that imports the
   topics; a helper script that `exec`s them without it voices everything for real (it happened once, ~400 characters).
3. `python gen_unit.py` builds `unit.json`, `unit.zip` and prints the number of new characters voiced. Bump `"version"` in `gen_unit.py` with every change that goes to the dev database.
4. `./gradlew :client:checkCourse -Pcourse=<abs path>/unit.zip` must say OK.
5. Preview in the app: `./gradlew :client:importCourse -Pupdate=<course id> -Pcourse=<zip>` (a plain import of a known id makes a copy; an update needs a higher version), then
   `scripts/relaunch.ps1` if the app has to be restarted. Screenshots of the real page: `python $COURSE_TOOLS/shots.py full <topic numbers>` (then cut the tall PNG).
6. **Isolated review:** `dump_course.py` and `student_view.py` into a folder, two reviewers (`opus`, general-purpose), one going topics 1→8 and one 8→1, prompt as in `review-course` adapted
   to the language; triage in `review-decisions.md` of the work folder (fix / reject / ask the user). Two reviewers found the same Cyrillic-reading errors and two-right-answer exercises: take agreements as real.
   Reviewers cannot hear sound or see pictures.
7. **Publish** (only on the user's clear yes): a new course `python $COURSE_TOOLS/publish.py unit.zip --session <publisher-session.txt>` (a dry run with `--dry` first); the session file is
   `Documents\polylingy\publisher-session.txt` of the user. A new language is a new unit added to the **same** course: fetch the current archive from the server (`fetch_course.py`), add the unit
   (`add_unit.py`), publish with `--base` so that nothing a learner relies on is lost.

## 6. Rules of content found in review (keep them)

- Readings: stress as a capital vowel in **every** topic; nasals as `(н)` everywhere; liaison written together ("жуайЁзанивэрсЭр"); silent letters not written. A tip that states a rule
  ("stress is on the last syllable") must be true for the phrases of the unit.
- No two defensible answers (bonsoir as a farewell in the evening; "Je suis Marc"; "magnifique" for a dish). A distractor must not be a correct reply in real life.
- A letter written after an event uses the past tense (C'était délicieux). `Mademoiselle` is outdated: use Madame.
- A word used in an exercise or a dialogue is taught before it. "Sort" exercises: all groups of the same kind (situations into phrases, or phrases into types), never phrases mixed with situations.
- An exercise about the difference only visible in writing (enchanté / enchantée) is a written message, not speech.
- "Tu / vous" is advice for beginners, not a law: "Ça va ?" is not only for close friends; the course says "малознакомым и старшим — vous".
- A short topic title says what is inside; the unit title is the language's own name.

## 7. Lessons of the Polish unit (do not repeat the mistakes)

The first Polish build copied the French unit (same block skeleton, same six exercise kinds, most topics mirrored, phrases translated word by word). The user noticed; two native reviewers confirmed calques and a broken cast. The unit was rewritten. For a new language:

- **Do not translate the French unit.** Start from what people really say in that language and where (call, neighbour, shop, abroad). List the phrases first, check each one is idiomatic (not a calque from Russian, English or French), then topics. Vary the kinds of exercise: reading a sign, an email invitation in a `look` frame, a three-person dialogue, an `order` ladder of politeness, sorts whose groups cannot overlap.
- **One cast, one story, fixed before writing.** Who is on "ty" with whom, who is a stranger, who is the learner. Write it down. In review we found a native speaker saying "I don't understand" to a native, a neighbour used as a stranger, friends introducing themselves, a conference meeting contradicted by a later introduction. The learner has an avatar hero (a Russian-speaker learning the language) who says all the learner phrases.
- **Local colour must be true and small.** Soften custom claims ("many people", "older generation"); no invented "rituals"; check register claims (does "co słychać" need pan/pani? is the vocative of a foreign name declined? yes, Alex → Aleksie).
- **Readings in Cyrillic are only for hard places, but must be right:** stress, nasals before consonants, a preposition before a voiceless consonant is pronounced together ("ф чым"), the same sound written the same way across the unit. Names in Russian prose are declined; the `who` keys stay Latin.
- **Exercises:** the context (weather, hour, who speaks) must be in the prompt or the blank has many right answers; two sorts or matches must not both fit one item (hand over "proszę" vs reply "proszę bardzo"); keys must agree between exercises (a finished project cannot be both a congratulation and a "good work" item); the prompt must not name the speech act it asks about; options say "ты", not "вы", when the phrase is on "ty".
- **Cost control that worked:** build silently first (`NO_SOUND=1`), count exactly the new clips and characters (clip name = sha1(who|text), so unchanged phrases reuse the cache), tell the user, then voice. Review fixes cost ~350 characters the second time.
- **Pictures:** a new hero and a new scene in one Gemini request as a 1×2 sheet; cut with connected components (`scipy.ndimage`), not an even grid; the portrait stays faceless.
- **Adding the unit to the published course:** scene pictures of two units share names (`sc_greet`, `sc_meet`…): prefix the new unit's pictures (`pl_sc_…`) before `add_unit.py`, which refuses a taken name. `add_unit.py` copies only `image` blocks and sounds: copy portraits, the unit cover and any other referenced `images/…` into the archive yourself, then run `checkCourse` on `course_next.zip`, `publish.py --dry`, publish with `--base base.zip.version`.
- **Voices per character, not per sex.** Two clones for the whole cast made a young woman and an old neighbour sound the same. Give the two main heroes the user's clones and every other character its own library voice (`GET /v1/shared-voices?language=xx&gender=…`, add the chosen ones, trial 3 lines per candidate first: ~770 characters for 10 voices). In `phrase_lib.py`: `VOICE_ID` (who → library voice id) and `VOICE_TAG` (added to the clip's hash, so old clips are not reused under a new voice; talk clips hash the tag too, and only talks with a changed speaker are re-voiced). Count the characters of the talks too: our estimate of 3100 was 3508 in fact (every talk with a changed speaker is voiced again as a whole). Decide the voices before the first voicing.
- **Level the loudness of every voice.** Library voices came out 12–14 dB quieter than the user's clones (clones about −18…−20 dBFS rms, Marek −32, Zofia −34, Jan −21), which hurt the ear in a dialogue. Measure first (`scripts/Meas.java`, compiled with the JLayer jar from the Gradle cache `~/.gradle/caches/modules-2/files-2.1/javazoom/jlayer/…`: rms of the speech frames and the peak per clip), then level each clip of the quiet voices to −19.5 dBFS with `scripts/mp3level.py` (copy both into the unit's `tools/`): it changes `global_gain` in every granule (1 step ≈ 1.5 dB, no re-encoding, mono MPEG-1 layer III as ElevenLabs makes it), repeats up to 3 times because the speech-frame measure moves, and never lets a peak pass −1 dBFS. Do it per piece of a talk before the pieces are joined (`phrase_lib.say_lines`), and change the clip's voice tag (`VOICE_TAG`) so the old quiet files are not reused: the raw clips come from `audio_cache`, so releveling costs no characters (the "new characters" counter still counts cache hits). Measure again afterwards, including the talk clips. No ffmpeg or pip packages are needed.
- **Replacing a unit that is already published** (new voices, fixes): `add_unit.py` refuses, because the unit's audio names are already in the course. Build the archive yourself: fetch the course, replace the unit in `course.json` by `unit.json` (same unit id; check that no topic/exercise id is lost), write only the files that `course.json` refers to (`audio/…`, `images/…`: sounds and pictures of the new unit from the work folder, the rest from the fetched archive), `checkCourse`, then `publish.py --base`. Files no longer referenced stay out.
- **Reviewers:** two isolated native-speaker reviewers (one going forward, one backward through the topics) on `dump_course.py` + `student_view.py` (both in `course-tools/scripts`); what both find is almost always real. Log the triage in `review-decisions.md`.

## 7a. Lessons of the Spanish unit (Spain, 10 topics)

- **Order of work that went smoothly:** copy the previous unit's folder (tools, `phrase_lib.py`, `gen_unit.py`, portraits of the cast under new names), write the topics, silent build (`NO_SOUND=1`) + `checkCourse` with placeholder media, state the exact paid numbers, pictures, voice trial, voicing, two reviewers, fix, re-voice only what changed, publish. Cast: two heroes on the user's clones (Alex male, Lucía female), the rest on library voices of the language's own accent.
- **Voice trial:** `GET /v1/shared-voices?language=es&accent=…` lists voices with gender, age, accent; filter `peninsular` for Spain. Try 3 candidates per role with 3 phrases each (684 characters in all) as one HTML page of base64 `<audio>`; leave the choice to the user or pick by description. The library voices came out near −19.5 dBFS right away with the per-piece leveling in `phrase_lib.py`, no extra step.
- **Pictures:** 10 scenes in two sheets (2×3 and 2×2) plus a cover = 3 Gemini requests. A cover request may paint a small extra scene under the square: crop to the emblem before use. Prefix scene names with the language (`es_sc_*`) from the start.
- **Reviewers found the same classes of problem again:** a second right answer in greetings and farewells (`¿Qué tal?` also fits older people, `hasta luego` after arranging a meeting), times of day that depend on the season (dark at 7 pm in winter; say the hour or the season), a culture note that contradicts an exercise (`ya veremos` = polite "no"), a Russian gloss that contradicts the real use (`no entiendo` covers both "did not hear" and "did not understand"), distractors that are the right phrase in disguise, dialogue titles that name the answer. Check these before the review.
- **Phrases a beginner needs in the first topics** and the reviewers missed in the table: `por favor`, `¿Cómo te llamas?`, `mucho gusto`, `perdón`; put "I do not understand" earlier. Keep ≤6 phrases per topic, so add them by splitting or by replacing weak rows, not by widening the table.
- **Publishing a new unit:** `add_unit.py` skips portraits, cover and schemes; build the archive by hand (replace/append the unit in `course.json`, write only the files that `course.json` references from `unit.zip` and the base), check "lost ids = 0", `checkCourse`, `publish.py course.zip --session … --base base.zip.version --dry`, then for real. `--base` takes the version file (or "id version").

## 7b. Lessons of the Arabic unit (MSA, 11 topics)

- **Written the other way round from French/Polish/Spanish:** the main text of a phrase is the **Cyrillic transcription** (capital vowel = stress), the **Arabic script with harakat** is a caption. In tables it is its own column ("По-арабски"); in dialogues and everywhere else it is an annotation over the whole phrase, `[кириллица](арабица)`. The sound is made from the **Arabic** text, never from the Cyrillic: keep a lexicon `LEX` (Cyrillic -> Arabic) and a helper `L(cyr, ar)` that registers a phrase once; `say()` refuses an unregistered Cyrillic text. Build each exercise from the lexicon variables with f-strings so the key and the voiced phrase cannot drift apart.
- **Transcription conventions** (put them in the first topic, and write them in the top of `lex.py`): ъ = ع, ҳ = ح, х = خ, һ = ه, гъ = غ, къ = ق, дж = ج; emphatic ص ض ط ظ written с д т з, ث ذ written с з; long vowels not marked. Reviewers found the mistakes of this kind: ه and ح mixed up, ق written as к, ع dropped, **л + я/ю used for a plain l + a/u** (write «ла», «кАйфа», «ҳАлука», not «ля», «кЯйфа», «ҳАлюка»: a Russian reader palatalises), stress put by feel instead of the rule (heavy penultimate syllable takes it, else the antepenultimate), the hamza written like ayn. Say in topic 1 that «л» and «к» are hard.
- **First topic = sounds.** Six words that contain the six hardest sounds (ع ح خ غ ق ص), each with its sound described, one scheme of 12 letters. Pillow without libraqm cannot shape Arabic words, but **single isolated letters draw fine** (use a Windows font such as Segoe UI): schemes may show letters, not words.
- **Gender is the main trap:** "to a man", "to a woman", "to a group" change the ending (-ка / -ки / -кум), the request («мин фАдлика/и»), the apology (Асиф/Асифа). Every prompt must say who is addressed; check dialogues (the reviewer found Alex using the masculine form to a woman). "Антум" is for three or more or a mixed group; two people take the dual (антумА), a group of women антУнна.
- **Say what MSA is:** one line in topic 1 that this is the literary language understood everywhere and that real speech has local forms. «ас-салАму ъалАйкум» is a religious greeting (mostly between Muslims); for a stranger or a non-Muslim «мАрҳабан» is safer.
- **Voices:** all from the library (`language=ar`, accent `modern standard`), 3 candidates per role, trial of 570 characters; the library voices came out near −19.7 dBFS with the per-piece leveling. Five voices were enough.
- **Check in the real app:** `course-tools/scripts/shots.py theory 1 2 4` takes screenshots through the app; Arabic in a table column and in annotations over dialogue lines draws well (right-to-left order kept); the annotation is small (a global size of the app).
- **Pictures, 5 Gemini requests instead of 4:** a sheet with an empty cell broke the grid cutter of `pictures.py` ("panel 1,2 is empty") after the sheet was already paid for; cut such sheets with connected components, or fill every cell. A cover may come with extra scenes around the emblem: crop to the emblem.
- **Sound topics, not one topic.** A single "sounds" topic was too much and trained nothing. Four topics instead, placed after the first two greeting topics: throat sounds (ъ ҳ һ), deep sounds (х гъ къ), heavy and interdental sounds, stress with long vowels and hard л/к. Words for them are taken from the later topics of the course, so the sounds come back. One scheme of letters per topic, drawn by code.
- **Exercises of a sound topic must need the ear.** Not "which word has ъ" (the letter is printed), not "sort by sound" (the letters sort it), not "build the word from syllables". Good: audio plays, options are the sound names (`ъ | ҳ | һ`), or the meanings of a minimal pair (собака / сердце, лето / меч), or "which syllable is stressed" for an unmarked word. Make every option class correct at least once (add an ordinary с/т/д next to the heavy and interdental ones), and give the same word a different distractor set each time. A two-tile `order` is always readable; give the meaning in the instruction of the others.
- **The voice reads the Arabic text, so the Arabic text must be what you transcribe.** Sent fully vowelled (`صَبَاحٌ`, `حَالُكَ`) the voice says «сабАҳун», «ҳАлука», while the Cyrillic has no endings. Rule: pausal form (no case endings, a sukun on the last consonant, ta marbuta bare) in the Arabic that is both voiced and shown; keep only endings that belong to the word (`كَيْفَ`, `أَنْتَ`, `-an` of adverbs, `كَتَبْتُ`) and the gender ending `-ki`. `phrase_lib.pausal()` does it at registration (`L()`); review its output once for every phrase. Write a long ā that the vowel marks do not show (`هَٰذَا`) or the voice may read it short. The voice also renders the diphthong ay as «ей»: the literary transcription stays «ай».
- **Count the cost before voicing, on a copy.** Copy the unit folder, replace `tts.speak` with a stub that copies an old mp3 and adds `len(text)`, run the generator: exact number of clips and characters, no money spent.
- **Check the transcription against the Arabic with a reviewer whose only job it is** (letters, stress, endings, wrong ح/ه, ق as к, ج as г) and the exercises with another whose only job is "can the answer be read off the task". Both found real things after three ordinary rounds.
- **Exercise ids must be unique inside a unit.** Ids come from the answer text; sound exercises with the same answer (`ҳ`) on different words collided, the server gave the duplicates random ids at every read, the hash of the file changed on every upload and a confirmation code never matched ("one use, for this file only"). Add the explanation text to the key when a key repeats, and check for duplicate ids before publishing.
- Same publishing path as Spanish (section 7a): archive built by hand, `lost ids = 0`, `checkCourse`, `publish.py ... --base base.zip.version --dry` then for real.

## 8. Open points and ideas

- **Voices for the other languages**: native voices per language (a must for Arabic, Urdu, Hindi) or clones; decide with the user before voicing. Ask for a trial of 4–5 phrases first.
- "Non merci, ça suffit" was replaced by "Non merci, je n'ai plus faim" (the first sounds like "enough!"). Same care is needed for every refusal or request.
- The topic "Не понял, повторите" would be useful earlier, but it uses words of topic 3; keep the order unless those words move.
- The description of the course and covers exist; a cover of every new unit: one panel in a sheet.
- The app idea: voice sets chosen in settings. Not planned.
- The 9 pictures of the video course "English from Videos" still have no description fields (not related).
