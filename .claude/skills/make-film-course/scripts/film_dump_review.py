"""film_dump_review.py <film.json> <folder> [--per-shard 3] [--topics "ruse,bring up"] [--light]: shards of a film course for isolated reviewers (see review.md).

Each topic is written as QUESTIONS first (no key: choice options listed alphabetically, match columns shuffled, sort items in one list, order parts in
one list), then the KEY, then the theory and the explanations. All four click types of a film course are handled (choice, match, sort, order).
"""
import json
import os
import random
import re
import sys


def text_of(block, out):
    t = block.get("type")
    if t == "text":
        out.append(block["text"])
    elif t == "examples":
        for it in block["items"]:
            out.append("- " + it["text"] + (f"  ({it['translation']})" if it.get("translation") else ""))
    elif t == "table":
        out.append(" | ".join(block["head"]))
        for r in block["rows"]:
            out.append(" | ".join(r))
    elif t == "tip":
        out.append(f"[{block.get('kind')}] {block.get('title', '')}")
    elif t == "image":
        out.append(f"[picture: {block.get('alt', '')}]")
    for b in block.get("blocks", []):
        text_of(b, out)


def explanation_text(ex):
    out = []
    for b in (ex or {}).get("blocks", []):
        text_of(b, out)
    return "\n".join(out)


def question_choice(text):
    blanks = []

    def sub(m):
        opts = m.group(1).split("|")
        blanks.append(sorted(opts, key=str.lower))
        return f"[#{len(blanks)}]"

    q = re.sub(r"\{\{(.*?)\}\}", sub, text)
    return q + "".join(f"\n      #{i}: " + " / ".join(o) for i, o in enumerate(blanks, 1))


def key_choice(text):
    return ", ".join(m.group(1).split("|")[0] for m in re.finditer(r"\{\{(.*?)\}\}", text))


def dump_topic(t, rnd, light=False):
    lines = [f"=== TOPIC: {t['title']} ===", "", "QUESTIONS (solve them before you read the key)"]
    keys, whys = [], []
    for n, e in enumerate(t["exercises"], 1):
        ty = e["type"]
        head = f"{n}. [{ty}] {e.get('instruction', '')}"
        if ty == "choice":
            lines.append(head)
            for it in e["items"]:
                lines.append("   " + question_choice(it["text"]).replace("\n", "\n   "))
            keys.append(f"{n}. " + " ; ".join(key_choice(it["text"]) for it in e["items"]))
        elif ty == "match":
            left = [p[0] for p in e["pairs"]]
            right = [p[1] for p in e["pairs"]]
            rnd.shuffle(right)
            lines.append(head)
            lines.append("   left: " + " / ".join(left))
            lines.append("   right (shuffled): " + " / ".join(right))
            keys.append(f"{n}. " + " ; ".join(f"{a} = {b}" for a, b in e["pairs"]))
        elif ty == "sort":
            items = [i for g in e["groups"] for i in g["items"]]
            rnd.shuffle(items)
            lines.append(head)
            lines.append("   groups: " + " / ".join(g["title"] for g in e["groups"]))
            lines.append("   items (shuffled): " + " / ".join(items))
            keys.append(f"{n}. " + " ; ".join(g["title"] + ": " + ", ".join(g["items"]) for g in e["groups"]))
        elif ty == "order":
            for it in e["items"]:
                parts = list(it["parts"])
                shown = parts[:]
                rnd.shuffle(shown)
                lines.append(head)
                lines.append("   put in order: " + " / ".join(shown))
                keys.append(f"{n}. " + " / ".join(parts))
        else:
            lines.append(head + "  (type not shown)")
        whys.append(f"{n}. " + explanation_text(e.get("explanation")).replace("\n", " "))
    if light:  # the cheap pass: questions and key only (no theory, no explanations)
        return "\n".join(lines + ["", "KEY"] + keys + [""])
    lines += ["", "KEY"] + keys + ["", "THEORY OF THE TOPIC (shown after every answer)", explanation_text(t.get("explanation")), "", "EXPLANATION OF EACH EXERCISE"] + whys + [""]
    return "\n".join(lines)


def main():
    a = [x for x in sys.argv[1:] if not x.startswith("--")]
    per = int(sys.argv[sys.argv.index("--per-shard") + 1]) if "--per-shard" in sys.argv else 3
    only = sys.argv[sys.argv.index("--topics") + 1].split(",") if "--topics" in sys.argv else None
    course = json.load(open(a[0], encoding="utf8"))
    os.makedirs(a[1], exist_ok=True)
    topics = [t for t in course["units"][0]["topics"] if not only or any(o.strip().lower() in t["title"].lower() for o in only)]
    rnd = random.Random(7)
    for k in range(0, len(topics), per):
        shard = topics[k:k + per]
        path = os.path.join(a[1], f"shard{k // per + 1:02d}.txt")
        open(path, "w", encoding="utf8").write("\n\n".join(dump_topic(t, rnd, light="--light" in sys.argv) for t in shard))
        print(path, [t["title"] for t in shard])


if __name__ == "__main__":
    main()
