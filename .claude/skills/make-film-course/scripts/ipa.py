"""American IPA from CMUdict (the dictionary of US pronunciations), never from memory.
ipa("indict") -> /ɪnˈdaɪt/ ; ipa("convict", 1) picks the second pronunciation (the verb) ; phrase("put a pin in it", stress="pin")."""
import cmudict

_D = cmudict.dict()

VOWELS = {"AA": "ɑ", "AE": "æ", "AH": "ʌ", "AO": "ɔ", "AW": "aʊ", "AY": "aɪ", "EH": "ɛ", "ER": "ɝ", "EY": "eɪ", "IH": "ɪ", "IY": "i", "OW": "oʊ", "OY": "ɔɪ", "UH": "ʊ", "UW": "u"}
CONS = {"B": "b", "CH": "tʃ", "D": "d", "DH": "ð", "F": "f", "G": "ɡ", "HH": "h", "JH": "dʒ", "K": "k", "L": "l", "M": "m", "N": "n", "NG": "ŋ", "P": "p", "R": "r", "S": "s", "SH": "ʃ", "T": "t", "TH": "θ", "V": "v", "W": "w", "Y": "j", "Z": "z", "ZH": "ʒ"}
ONSETS = {"pl", "pr", "bl", "br", "tr", "dr", "kl", "kr", "gl", "gr", "fl", "fr", "sp", "st", "sk", "sw", "tw", "kw", "sm", "sn", "sl", "θr", "ʃr", "spr", "str", "skr", "spl", "skw"}


def _vowel(ph):
    base, stress = ph[:-1], ph[-1]
    if base == "AH":
        return "ə" if stress == "0" else "ʌ"
    if base == "ER":
        return "ɚ" if stress == "0" else "ɝ"
    return VOWELS[base]


# CMUdict is a machine-made list; where the dictionaries (Merriam-Webster, Oxford, Cambridge) disagree with it, they win:
OVERRIDES = {"evasive": "ɪˈveɪsɪv"}


def ipa(word, variant=0, stress=True):
    if word.lower() in OVERRIDES:
        return "/" + OVERRIDES[word.lower()] + "/"
    phones = _D[word.lower()][variant]
    syl = []  # (onset consonants, vowel ipa, stress digit)
    cons = []
    for ph in phones:
        if ph[-1].isdigit():
            syl.append([cons, _vowel(ph), ph[-1], []])
            cons = []
        else:
            cons.append(CONS[ph])
    coda_tail = cons
    # the consonants between two vowels: the longest valid onset goes to the next syllable, the rest is the coda of the previous
    for i in range(1, len(syl)):
        c = syl[i][0]
        take = 1 if c else 0
        for n in range(min(3, len(c)), 0, -1):
            if "".join(c[-n:]) in ONSETS or n == 1:
                take = n
                break
        syl[i - 1][3] = c[:len(c) - take]
        syl[i][0] = c[len(c) - take:]
    if syl:
        syl[-1][3] = coda_tail
    out = ""
    for onset, v, st, coda in syl:
        mark = "ˈ" if (stress and st == "1") else ""
        out += mark + "".join(onset) + v + "".join(coda)
    return "/" + out + "/"


def phrase(words, stressed, variants=None):
    """IPA of a phrase: only the word(s) in `stressed` keep their stress mark."""
    parts = []
    for w in words.split():
        parts.append(ipa(w, (variants or {}).get(w, 0), stress=w in stressed).strip("/"))
    return "/" + " ".join(parts) + "/"


if __name__ == "__main__":
    for w, v in [("indict", 0), ("convict", 1), ("acquit", 0), ("sentence", 0), ("indictment", 0), ("conviction", 0), ("acquittal", 0),
                 ("guarded", 1), ("cryptic", 0), ("evasive", 0), ("vague", 0), ("stir", 0), ("whisk", 0), ("beat", 0), ("shelve", 0), ("drop", 0)]:
        print(w, ipa(w, v))
    print(phrase("put a pin in it", {"pin"}))
