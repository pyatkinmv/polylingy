"""Levels an mp3 (mono, MPEG-1 layer III, as ElevenLabs makes it) to a target loudness by changing global_gain in every granule (1 step = 1.5 dB, no re-encoding).
The loudness of the speech frames and the peak are measured by JLayer (the decoder the app uses) through tools/Meas.java."""
import os, subprocess, glob

HERE = os.path.dirname(os.path.abspath(__file__))
JL = glob.glob(os.path.expanduser("~/.gradle/caches/modules-2/files-2.1/javazoom/jlayer/1.0.1/*/jlayer-1.0.1.jar"))[0]
TARGET = -19.5      # dBFS rms of the speech frames: between our two clones (-18.2 and -19.9)
PEAK_CAP = -1.0     # dBFS: never push a peak above it
BR = [0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320]
SR = [44100, 48000, 32000]


def measure(paths):
    out = subprocess.run(["java", "-cp", HERE + os.pathsep + JL, "Meas"] + list(paths), capture_output=True, text=True).stdout.strip().split("\n")
    return [tuple(map(float, l.rsplit(" ", 2)[1:])) for l in out]


def _get(b, pos, n):
    v = 0
    for i in range(n):
        byte = b[(pos + i) >> 3]
        v = (v << 1) | ((byte >> (7 - ((pos + i) & 7))) & 1)
    return v


def _put(b, pos, n, v):
    for i in range(n):
        bit = (v >> (n - 1 - i)) & 1
        k = (pos + i) >> 3
        m = 1 << (7 - ((pos + i) & 7))
        b[k] = (b[k] | m) if bit else (b[k] & ~m)


def shift(data, steps):
    b = bytearray(data)
    i = 0
    if b[:3] == b"ID3":
        i = 10 + ((b[6] << 21) | (b[7] << 14) | (b[8] << 7) | b[9])
    while i + 4 <= len(b):
        if b[i] != 0xFF or (b[i + 1] & 0xE0) != 0xE0:
            i += 1
            continue
        ver, layer, prot = (b[i + 1] >> 3) & 3, (b[i + 1] >> 1) & 3, b[i + 1] & 1
        br, sr, pad = (b[i + 2] >> 4) & 15, (b[i + 2] >> 2) & 3, (b[i + 2] >> 1) & 1
        mode = (b[i + 3] >> 6) & 3
        if ver != 3 or layer != 1 or br in (0, 15) or sr == 3:
            i += 1
            continue
        n = 144 * BR[br] * 1000 // SR[sr] + pad
        side = i + 4 + (2 if prot == 0 else 0)
        base = side * 8
        chans = 1 if mode == 3 else 2
        head = 18 if chans == 1 else 20
        for g in range(2):
            for c in range(chans):
                pos = base + head + (g * chans + c) * 59 + 21
                gg = _get(b, pos, 8)
                _put(b, pos, 8, max(0, min(255, gg + steps)))
        i += n
    return bytes(b)


def level(path):
    """Levels the file in place (up to 3 tries: the speech-frame measure moves a little as quiet frames get louder); returns the dB applied."""
    orig = open(path, "rb").read()
    total = 0
    for _ in range(3):
        rms, peak = measure([path])[0]
        steps = round((TARGET - rms) / 1.5)
        steps = min(steps, int((PEAK_CAP - peak) // 1.5))
        if steps == 0:
            break
        total += steps
        open(path, "wb").write(shift(orig, total))
    return total * 1.5
