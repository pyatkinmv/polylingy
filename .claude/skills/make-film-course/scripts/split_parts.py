# Film courses only (Movies English and courses made with .claude/skills/make-film-course). Not for the Buryat course or any other: it is kept apart on purpose.
"""split_parts.py <transcript.txt> <out dir> [--parts 5]: cuts a transcript into equal numbered parts for the readers of select.md.

Empty lines are dropped; every line of a part is written as `<its number in the whole film><TAB><text>`, so the numbers the readers give are the numbers merge.py
and pick_page.py use. Writes part1.txt ... partN.txt."""
import os
import sys


def main():
    src, out = sys.argv[1], sys.argv[2]
    k = int(sys.argv[sys.argv.index("--parts") + 1]) if "--parts" in sys.argv else 5
    lines = [l.strip() for l in open(src, encoding="utf8").read().splitlines() if l.strip()]
    os.makedirs(out, exist_ok=True)
    size = -(-len(lines) // k)
    for i in range(k):
        a, b = i * size, min(len(lines), (i + 1) * size)
        with open(os.path.join(out, f"part{i + 1}.txt"), "w", encoding="utf8") as f:
            for j in range(a, b):
                f.write(f"{j + 1}\t{lines[j]}\n")
        print(f"part{i + 1}: lines {a + 1}-{b}")


if __name__ == "__main__":
    main()
