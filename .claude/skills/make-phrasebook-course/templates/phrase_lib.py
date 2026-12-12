"""Helpers of a phrase course (unit = a language; topic = a social situation with 5-6 phrases). Plain dicts of the course format; sound by ElevenLabs.
Environment: COURSE_TOOLS = scripts folder of the skill course-tools. NO_SOUND=1 builds without calling ElevenLabs (the audio files that exist are used)."""
import hashlib
import json
import os
import re
import sys
import uuid

sys.path.insert(0, os.environ["COURSE_TOOLS"])
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import tts_eleven as tts  # noqa: E402

LANG = "fr"
VOICE = {"marc": 0, "lea": 1}   # voice 0 is a man's, voice 1 a woman's
AUDIO_USED, CHARS, SAID = [], [0], {}
os.makedirs("audio", exist_ok=True)


# Short words the cloned voices read badly alone ("Salut" with a Russian "т"): voiced inside a sentence of their own and cut out by the timestamps.
# text, voice -> (before, after); None = the default CTX. Cut out by the timestamps: from the first letter to the last letter + 0.12 s (0.2 s for a short word).
IN_CONTEXT = {k: None for k in [("Salut, Marc !", "lea"), ("Salut", "marc"), ("Salut !", "marc"), ("Salut, Léa !", "marc"),
    ("Bon appétit !", "marc"), ("Bravo !", "marc"), ("Enchanté", "marc"), ("Enchanté !", "marc"), ("Enchanté.", "marc"), ("Enchanté. Vous êtes d'où ?", "marc"),
    ("Enchantée.", "marc"), ("Enchantée. Je m'appelle Léa.", "lea"), ("Oh, pardon !", "marc"), ("Oh, pardon, Mademoiselle !", "marc"), ("Pardon ?", "marc"),
    ("Pardon ? Pouvez-vous répéter ?", "marc"), ("Pardon ? Pouvez-vous répéter, s'il vous plaît ?", "marc")]}
IN_CONTEXT[("Pardon", "marc")] = ("Merci. ", ".")          # a short French word and a full stop: the sentence of its own, no long frame (user's choice 4)
CTX = ("Deux amis se rencontrent. ", " Ils sourient.")


def _speak_in_context(text, vid, path, frame=None):
    import base64
    import urllib.request
    from mp3cut import cut
    pre, suf = frame or CTX
    body = json.dumps({"text": pre + text + suf, "model_id": tts.MODEL, "language_code": LANG}).encode("utf8")
    req = urllib.request.Request(f"https://api.elevenlabs.io/v1/text-to-speech/{vid}/with-timestamps?output_format={tts.FORMAT}", body,
                                 {"xi-api-key": tts.env()["ELEVENLABS_API_KEY"], "Content-Type": "application/json"})
    r = json.load(urllib.request.urlopen(req, timeout=180))
    al = r["alignment"]
    i0 = len(pre); i1 = i0 + max(i for i, ch in enumerate(text) if ch.isalpha())     # the last LETTER, not the "!" (its time includes the pause)
    open(path, "wb").write(cut(base64.b64decode(r["audio_base64"]), max(0, al["character_start_times_seconds"][i0] - (0.08 if frame else 0.06)),
                               al["character_end_times_seconds"][i1] + (0.2 if frame else 0.12)))
    return len(pre + text + suf)


def say(text, who="marc"):
    """The French text as a sound: audio/fr_<hash>.mp3 (cached by the text and the voice). Returns the path inside the course."""
    shown = text
    text = re.sub(r"\s*/\s*\S+$", "", text).replace("(e)", "").replace("…", "").strip()      # what is read aloud: no "/", "(e)", "…" of the displayed text
    vid = tts.voice_ids()[VOICE[who]]
    ctx = (text, who) in IN_CONTEXT
    name = "fr_" + hashlib.sha1((who + "|" + text + (("|ctx1" + str(IN_CONTEXT[(text, who)] or "")) if ctx else "")).encode("utf8")).hexdigest()[:10] + ".mp3"
    path = "audio/" + name
    SAID[path] = (text, who)
    if not os.path.exists(path):
        if os.environ.get("NO_SOUND"):
            return path
        CHARS[0] += _speak_in_context(text, vid, path, IN_CONTEXT[(text, who)]) if ctx else tts.speak(text, vid, path, language=LANG)
    if path not in AUDIO_USED:
        AUDIO_USED.append(path)
    return path


def say_lines(lines, name_hint=""):
    """A talk: [(who, text)] with the voice of each speaker, joined in one mp3."""
    key = "|".join(w + ":" + t for w, t in lines)
    path = "audio/fr_talk_" + hashlib.sha1(key.encode("utf8")).hexdigest()[:10] + ".mp3"
    if not os.path.exists(path):
        if os.environ.get("NO_SOUND"):
            return path
        CHARS[0] += tts.speak_lines([(VOICE[w], t) for w, t in lines], path)
    if path not in AUDIO_USED:
        AUDIO_USED.append(path)
    return path


# ------------------------------------------------------------------ theory
def T(t):
    return {"type": "text", "text": t}


def tip(kind, title, *blocks):
    return {"type": "tip", "kind": kind, "title": title, "blocks": [T(b) if isinstance(b, str) else b for b in blocks]}


def short(*items):
    return {"type": "examples", "items": [{"text": i} for i in items]}


def _info():
    p = os.path.join(os.getcwd(), "image_info.json")
    return json.load(open(p, encoding="utf8")) if os.path.exists(p) else {}


def img(name, alt, size="medium", caption=None):
    d = {"type": "image", "src": f"images/{name}.png", "alt": alt, "size": size}
    if caption:
        d["caption"] = caption
    info = _info().get(name, {})
    for k in ("description", "made"):
        if info.get(k):
            d[k] = info[k][:2000]
    return d


def phrases(*rows):
    """The table of the phrases of a topic: (french, how it is read, meaning, when). The French cell has a play button."""
    head = ["Фраза", "Читается", "Значит", "С кем и когда"]
    out = []
    for fr, read, mean, when in rows:
        out.append([{"text": "**" + fr + "**", "audio": say(fr)}, read, mean, when])
    return {"type": "table", "head": head, "rows": out, "appearance": {"widthOfTable": "fullWidth", "headerRow": "highlighted"}}


def talk(portraits, *lines):
    """A dialogue in bubbles with sound: lines = (who, french, russian)."""
    return {"type": "dialogue", "look": "bubbles", "portraits": portraits,
            "lines": [{"who": w, "text": fr, "translation": ru, "audio": say(fr, w.lower().replace("é", "e"))} for w, fr, ru in lines]}


# ------------------------------------------------------------------ exercises (click only)
def paras(*texts, track=None):
    blocks = [T(t) if isinstance(t, str) else t for t in texts]
    if track:
        blocks.append({"type": "track", "title": "Послушать", "audio": track})
    return {"format": "blocks", "blocks": [{"type": "tip", "kind": "fact", "title": "Почему так", "blocks": blocks}]}


def _sound_of(e_say):
    """e_say: a French string (one voice), or [(who, text)] for a talk."""
    if not e_say:
        return None
    if isinstance(e_say, str):
        return say(e_say)
    return say_lines(e_say)


def e_choice(instr, text, *why, say_=None, look=None):
    e = {"type": "choice", "instruction": instr, "items": [{"text": text}], "explanation": paras(*why, track=_sound_of(say_))}
    if look:
        e["look"] = look
    return e


def e_listen(instr, french, text, *why, who="marc"):
    """Listen first (the sound is over the exercise), then choose. `text` carries the blank {{right|other|other}}."""
    return {"type": "choice", "instruction": instr, "audio": say(french, who), "items": [{"text": text}], "explanation": paras(*why)}


def e_talk(instr, lines, *why):
    """lines: [(who, text)]; a blank {{right|wrong|wrong}} in a line is the choice; the talk is read aloud after the check."""
    text = "\n".join("**" + w + "** " + t for w, t in lines)
    plain = [(w.lower().replace("é", "e"), re.sub(r"\{\{(.*?)\}\}", lambda m: m.group(1).split("|")[0], t)) for w, t in lines]
    return {"type": "choice", "instruction": instr, "items": [{"text": text}], "explanation": paras(*why, track=say_lines(plain))}


def e_match(instr, pairs, *why):
    return {"type": "match", "instruction": instr, "pairs": pairs, "explanation": paras(*why)}


def e_sort(instr, groups, *why):
    return {"type": "sort", "instruction": instr, "groups": [{"title": t, "items": i} for t, i in groups], "explanation": paras(*why)}


def e_order(instr, parts, *why, say_=None):
    return {"type": "order", "instruction": instr, "items": [{"parts": parts}], "explanation": paras(*why, track=_sound_of(say_))}


# ------------------------------------------------------------------ ids (progress hangs on them)
def ekey(e):
    def blanks(tx):
        return re.sub(r"\{\{(.*?)\}\}", lambda m: m.group(1).split("|")[0], tx)
    if e["type"] == "choice":
        return "C|" + ";".join(blanks(i["text"]) for i in e["items"])
    if e["type"] == "match":
        return "M|" + ";".join(json.dumps(p[0], ensure_ascii=False) for p in e["pairs"])
    if e["type"] == "sort":
        return "S|" + ";".join(g["title"] + ":" + ",".join(g["items"]) for g in e["groups"])
    if e["type"] == "order":
        return "O|" + ";".join("/".join(i["parts"]) for i in e["items"])
    return e["type"] + "|" + json.dumps(e, ensure_ascii=False)[:80]


def mail(frm, to, subject, *pairs):
    """A letter or a card in the theory: pairs = (french, russian); the Russian goes under each French paragraph."""
    blocks = []
    for fr, ru in pairs:
        blocks += [T(fr), T("*" + ru + "*")]
    return {"type": "situation", "blocks": blocks, "frame": {"type": "email", "from": frm, "to": to, "subject": subject}}
