"""Cut an mp3 (CBR, no tags) at frame boundaries: cut(data, start_s, end_s) -> bytes. Pure Python, no ffmpeg."""
BR = [0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320]
SR = [44100, 48000, 32000]


def frames(d):
    i, out = 0, []
    while i + 4 <= len(d):
        if d[i] == 0xFF and (d[i + 1] & 0xE0) == 0xE0:
            br = BR[d[i + 2] >> 4] * 1000; sr = SR[(d[i + 2] >> 2) & 3]; pad = (d[i + 2] >> 1) & 1
            n = 144 * br // sr + pad
            out.append((i, n, 1152 / sr)); i += n
        else:
            i += 1
    return out


def cut(d, a, b):
    t, keep = 0.0, []
    for off, n, dur in frames(d):
        if t + dur > a - 0.0001 and t < b:
            keep.append(d[off:off + n])
        t += dur
    return b"".join(keep)
