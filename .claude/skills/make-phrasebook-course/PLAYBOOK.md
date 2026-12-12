# Phrasebook course: playbook

State on 2026-12-12: course **«Слова на каждый день»** published on the server (id `7cea13f0-9e1b-521c-b941-2084920f7854`, server version 1), unit **Français**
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

## 7. Open points and ideas

- **Voices for the other languages**: native voices per language (a must for Arabic, Urdu, Hindi) or clones; decide with the user before voicing. Ask for a trial of 4–5 phrases first.
- "Non merci, ça suffit" was replaced by "Non merci, je n'ai plus faim" (the first sounds like "enough!"). Same care is needed for every refusal or request.
- The topic "Не понял, повторите" would be useful earlier, but it uses words of topic 3; keep the order unless those words move.
- The description of the course and covers exist; a cover of every new unit: one panel in a sheet.
- The app idea: voice sets chosen in settings. Not planned.
- The 9 pictures of the video course "English from Videos" still have no description fields (not related).
