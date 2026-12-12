# Media: pictures, schemes, sound

All tools run from the film's own folder; keys are read from a `.env` file of that folder or a parent and are never printed.

## Pictures (Gemini)

- Decide per topic with the two questions of `03-topics-theory.md` ("Picture or scheme") and write the answer into the plan.
- **Ask the user for the number before generating** (it is paid). There is no fixed cap per unit; the need of each topic sets the number. The second film has 25 generated pictures in 37 topics, four of the topics redrawn from schemes to pictures at the user's request.
- Style: `pictures.py` has a default style line (cream background, one object); a film may put its own whole style line into `style.txt` in the unit's folder (the Dune unit uses a desert palette and scenes). Test two or three pictures first, look at them, then run the rest.
- Prompts: `prompts.json` = `{"<id>": "<scene>"}` (see `templates/prompts.example.json`); one clear object per picture, flat style, plain background, **no text, no letters, no numbers**; `pictures.py` appends the style line. Run `python -X utf8 $TOOLS/scripts/pictures.py [id …]` → `raw/<id>.png` (1:1). A redraw keeps the old file as `<id>.prevNNN.png`.
- **People** may be drawn when a scene needs them (a nurse and a child, hikers on a path), as faceless types in the same flat style; never a real person, a celebrity or a character of the film.
- Gemini cannot draw text, holds exact positions badly (a dart a little off the target, a rapier as a plain line) and sometimes draws the wrong thing (a knot instead of a splice, a trumpet bell instead of a mouthpiece). **Look at every picture at full size** and regenerate once or twice before changing the idea. Write the scene so that the thing that differs is the main object.
- **Rows**: `strips.json` = `{"<name>": [["<raw id>", "<caption>", "<gloss>"], …]}` (`templates/strips.example.json`); `python $TOOLS/scripts/strips.py` makes `images/<name>.png`: pictures in one row with a caption under each and a short grey gloss, transparent background, so a row never turns into a column. Use the row as a `large` image of the theory (as in the course: all topic images are `large`); the alt text describes every tile.
- Replacing code-drawn cards of a published unit (a worked example with scripts: `example/dune-pictures/`) with pictures: swap the `src`/`alt`/`size` of the first block of the topic by topic id in the zip of the course on the server and republish; ids of topics and exercises stay (done for 8 topics of the Dune unit, version 3). Exercises with pictures are not added: the course has none and is click-only.
- Image files of one unit get unique names (`images/<unit>_*.png` or distinct ids): `add_unit.py` stops on a clash with an earlier unit.
- A picture is never an exercise that its own caption answers.

## Schemes (by code)

- `$TOOLS/scripts/diagrams/*.py` (PIL): transparent background, free-standing text neutral grey, meaning colours in chips. Copy the nearest one and edit it; check the PNG after drawing. `fonts.py` finds a font on Windows, macOS and Linux (`FILM_FONT` and `FILM_FONT_BOLD` override).
- A scheme is for relations, scales, orders, registers, "who does what to whom". Shapes that imitate objects are a sign that pictures were needed.
- Images `large` only for schemes.

## Sound (ElevenLabs)

- The app needs **no change**: a `track` block put in the blue "Why this answer" block of an exercise plays a file of the course and shows after the answer.
- **Model `eleven_v4` with `language_code: "en"`** (chosen by ear: multilingual v2 gave a cloned voice a strong accent). Cost by characters: v4 1.0, v4 Turbo 0.5. About 11 400 characters for 129 exercises of the first film; the second film voices three exercises per topic.
- Voices: `ELEVENLABS_VOICE_ID` for the first speaker, `ELEVENLABS_VOICE_ID_LADY` for the second one in talks; `ELEVENLABS_API_KEY` (permissions: Text to Speech, Voices read, Models; set a credit cap).
- `tts_eleven.py`: `text_for(exercise)` (a choice: the sentence with the right answers; a talk: lines by speaker; `order`: the sentence or the talk; `match` and `sort` are not voiced), `speak_lines(lines, out)`; cache by (model, voice, settings, text) in `audio_cache/`, so only changed text is paid for. Voice samples: `python -X utf8 tts_eleven.py samples`.
- In the generator (`templates/gen_unit.py`, `VOICED_PER_TOPIC = 3`): make `audio/<exercise id>.mp3`, append `{"type": "track", "title": "Listen", "audio": "audio/<id>.mp3"}` to the blue block, add the files to the zip. The file name is the exercise id, so audio survives updates. Say the cost first.
