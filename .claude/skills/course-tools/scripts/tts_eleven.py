"""Sound for the exercises of a course through ElevenLabs (REST, the key is read from .env and never printed).

    text_for(exercise)  -> None (not voiced) or a list of (speaker, text): the sentence with the right answers filled in, a talk by its speakers, an order exercise as a sentence or a talk
    speak(text, voice_id, out_path)  -> an mp3; results are cached by (model, voice, settings, text) in audio_cache/, so only changed texts are paid for
    voice_ids()  -> [voice of the first speaker, voice of the second speaker]

Run `python -X utf8 tts_eleven.py samples` to make a few sample files for choosing voices."""
import hashlib
import json
import os
import re
import sys
import urllib.request

HERE = os.getcwd()  # run from the course's work folder: the cache and the .env are looked for here and in the parents


def _find_env():
    d = HERE
    for _ in range(6):
        p = os.path.join(d, ".env")
        if os.path.exists(p):
            return p
        d = os.path.dirname(d)
    raise SystemExit(".env with ELEVENLABS_API_KEY not found")


ENV = _find_env()
CACHE = os.path.join(HERE, "audio_cache")
MODEL = "eleven_v4"          # chosen by ear: v4 with the language forced to en (Multilingual v2 gave a strong Russian accent to the cloned voice)
LANG = "en"
FORMAT = "mp3_44100_64"
SETTINGS = None              # v4: the default voice settings


def env():
    d = {}
    for line in open(ENV, encoding="utf8"):
        if "=" in line and not line.lstrip().startswith("#"):
            k, v = line.split("=", 1)
            d[k.strip()] = v.strip().strip('"').strip("'")
    return d


def voice_ids():
    e = env()
    a = e.get("ELEVENLABS_VOICE_ID")
    b = e.get("ELEVENLABS_VOICE_ID_LADY") or e.get("ELEVENLABS_VOICE_ID_2") or a
    return [a, b]


def speak(text, voice_id, out, pause_after=0.0, model=None, language="default", settings="default"):
    """Make the mp3 of `text` with the voice; cached. `pause_after` seconds of silence are asked for at the end of the line.
    `model` defaults to MODEL; `language` is an ISO code sent as language_code (forces the language); `settings` None leaves the voice settings out."""
    os.makedirs(CACHE, exist_ok=True)
    model = model or MODEL
    language = LANG if language == "default" else language
    settings = SETTINGS if settings == "default" else settings
    said = text + (f' <break time="{pause_after:.1f}s" />' if pause_after else "")
    h = hashlib.sha1("|".join([model, FORMAT, voice_id, json.dumps(settings, sort_keys=True), str(language), said]).encode("utf8")).hexdigest()
    cached = os.path.join(CACHE, h + ".mp3")
    if not os.path.exists(cached):
        key = env()["ELEVENLABS_API_KEY"]
        payload = {"text": said, "model_id": model}
        if settings:
            payload["voice_settings"] = settings
        if language:
            payload["language_code"] = language
        body = json.dumps(payload).encode("utf8")
        req = urllib.request.Request(f"https://api.elevenlabs.io/v1/text-to-speech/{voice_id}?output_format={FORMAT}", body,
                                     {"xi-api-key": key, "Content-Type": "application/json", "Accept": "audio/mpeg"})
        with urllib.request.urlopen(req, timeout=180) as r:
            open(cached, "wb").write(r.read())
    with open(cached, "rb") as src, open(out, "wb") as dst:
        dst.write(src.read())
    return len(text)


def speak_lines(lines, out, voices=None, pause=0.45):
    """lines: [(speaker 0/1, text)]; every line with the voice of its speaker, mp3 pieces joined in one file. Returns the number of characters."""
    voices = voices or voice_ids()
    os.makedirs(os.path.dirname(out), exist_ok=True)
    chars = 0
    with open(out, "wb") as o:
        for i, (who, text) in enumerate(lines):
            piece = out + f".{i}.part"
            chars += speak(text, voices[who], piece, pause_after=pause if i + 1 < len(lines) else 0.0)
            o.write(open(piece, "rb").read())
            os.remove(piece)
    return chars


# ------------------------------------------------------------------ what to say
def plain(t):
    """The text of an exercise as it is read: blanks filled with the right answer, markup removed."""
    t = re.sub(r"\{\{(.*?)\}\}", lambda m: m.group(1).split("|")[0], t)
    t = re.sub(r"\[\[.*?\]\]", "", t)
    t = t.replace("==", "").replace("**", "").replace("*", "").replace("’", "'")
    return re.sub(r"\s+", " ", t).strip()


def text_for(e):
    """None when the exercise is not voiced (match, sort)."""
    if e["type"] == "choice":
        out = []
        for it in e["items"]:
            tx = it["text"]
            if "\n**" in "\n" + tx:   # a talk: **Name** words
                names = []
                for ln in tx.split("\n"):
                    m = re.match(r"\*\*(.+?)\*\*\s*(.*)", ln)
                    if m:
                        if m.group(1) not in names:
                            names.append(m.group(1))
                        out.append((min(names.index(m.group(1)), 1), plain(m.group(2))))
            else:
                out.append((0, plain(tx)))
        return out
    if e["type"] == "order":
        it = e["items"][0]
        if "parts" in it:
            return [(i % 2, plain(p)) for i, p in enumerate(it["parts"])]
        return [(0, plain(i["answer"])) for i in e["items"]]
    return None


if __name__ == "__main__":
    if len(sys.argv) > 1 and sys.argv[1] == "models":
        out = os.path.join(HERE, "voice_samples", "models")
        os.makedirs(out, exist_ok=True)
        sentence = "She was convicted on four counts of fraud for defrauding investors. But she was not found guilty of defrauding patients."
        mine = env()["ELEVENLABS_VOICE_ID"]
        plan = [("1_mine_eleven_v4", mine, "eleven_v4", None, None), ("2_mine_eleven_v4_en", mine, "eleven_v4", "en", None),
                ("3_mine_eleven_v4_turbo_en", mine, "eleven_v4_turbo", "en", None), ("4_mine_eleven_v3_en", mine, "eleven_v3", "en", None),
                ("5_mine_turbo_v2_5_en", mine, "eleven_turbo_v2_5", "en", "default"), ("6_mine_turbo_v2_english_only", mine, "eleven_turbo_v2", None, "default"),
                ("7_Sarah_eleven_v4_en", "EXAVITQu4vr4xnSDxMaL", "eleven_v4", "en", None)]
        total = 0
        for name, vid, model, lang, st in plan:
            try:
                total += speak(sentence, vid, os.path.join(out, name + ".mp3"), model=model, language=lang, settings=st)
                print("ok", name)
            except Exception as ex:
                print("FAILED", name, getattr(ex, "code", ""), ex)
        print("characters spent:", total)
    if len(sys.argv) > 1 and sys.argv[1] == "samples":
        out = os.path.join(HERE, "voice_samples")
        os.makedirs(out, exist_ok=True)
        e = env()
        sentence = "She was convicted on four counts of fraud for defrauding investors. But she was not found guilty of defrauding patients."
        voices = {"1_mine_Maksim": e["ELEVENLABS_VOICE_ID"], "2_Sarah_american_f": "EXAVITQu4vr4xnSDxMaL", "3_Roger_american_m": "CwhRBWXzGAHq8TQ4Fs17", "4_Matilda_american_f": "XrExE9yKIg1WjnnlVkGX"}
        total = 0
        for name, vid in voices.items():
            total += speak(sentence, vid, os.path.join(out, name + ".mp3"))
        talk = [(0, "Did you read about the bakery owner?"), (1, "Yes. A grand jury indicted her in March."), (0, "And the trial?"), (1, "The jury convicted her last week, so she is going to prison.")]
        total += speak_lines(talk, os.path.join(out, "5_talk_Sarah_Roger.mp3"), ["EXAVITQu4vr4xnSDxMaL", "CwhRBWXzGAHq8TQ4Fs17"])
        print("characters spent:", total)
