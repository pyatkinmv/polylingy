# Prompt of the reader agent

Give this file and the part file(s) to an isolated reader agent (no other file of the kit or the repository). The quota per part and the output file come in the task message:
"Read reader-prompt.md fully, then your part file(s) (every line: its number in the whole film, a tab, the text). Quota per part: 60–70 items, never more than 70. Use the line numbers as written. Read no other file. Write the table (rank, item, line, type, meaning in Russian; tab-separated, no header) to `<output>`; reply with the row counts only."

---
# Choosing what to teach from a film transcript

**What this is for.** An author is building an English course from a film. Every item you choose becomes **one topic** of the course: a short page of theory (what it means, how it is used, examples from the film) and 10–15 exercises. So an item must be something that can be taught and tested on its own: **a word, or an expression that has a meaning of its own**. A piece of ordinary speech is not an item, however it sounds in the scene.

**Task.** A film is read in equal parts, one reader per part, so that the end of the film gets the same attention as the start. You get one part: every line starts with its number in the whole film. Give one list for your part, best first, with the meaning of each item in this line. **The size of the list is set in the task message** (for a whole film about 300–350 items in all; a part gets its equal share, and the maximum is strict, never exceed it; fall short of the minimum only if the part really has fewer items worth a teacher's attention). The learner is B2–C1. The author reads the list and takes 25–40 topics from it, so a short list of good items is better than a long one padded with weak ones. Do not spend the quota on the first lines of your part: the best items are spread through it. **At the top put expressions whose meaning is not the sum of their words** (idioms, set phrases, phrasal verbs, a verb with a surprising object or preposition): a program cannot see these, and the author needs you for exactly that.

## What makes an item (strongest first)

1. **Meaning not from the parts.** An idiom, a set phrase, a phrasal verb, a fixed construction, a common word in a transferred or second sense.
2. **Formal, book or evaluative word.** Written, legal, public speech; a word that judges or feels; an exact abstract word, or the formal twin of a plain one (the learner knows *start*, should know *commence*). A B2 learner half-knows it and does not own it.
3. **Carries the film, travels, or is vivid.** Needed to understand the scene, likely to be met in other films and texts, or sits in a line worth quoting.
4. **An ordinary-looking word or compound in a narrow, professional or special role.** A ready-made compound or adjective whose meaning is more specific than its parts (*hand-me-down*, *state-of-the-art*); a plain verb or noun in a legal, business or technical sense (*serve* a notice, *lodge* a complaint); a quantity phrase (*a bunch of*); a *get*-passive that says something happens to a person (*get fired*, *get stuck*). The learner knows every word and still misses the meaning or the use.
5. **A thing, a role, a mood or a way of speaking** (lower, but take them): a concrete object, garment or place the learner lacks a word for; a person's role or institution; an adjective of mood or attitude (*wistful*, *smug*); a spoken or non-standard form.

One reason is enough. A word that is not yet solid at B2 is an item even if it is not unusual. Words of one narrow field, names and brands go lower, never off. Coarse language and slang are allowed and ranked by the same rules. Leave out what a B1 learner already owns.

## The form of an item (strict)

- **A single word stays a single word.** Write `obscuring`, not `obscuring his identity`; `vigorously`, not `mixing them vigorously`; `stirred`, not `well stirred`. Keep the form as it sounds in the film, not the dictionary form.
- **A phrase is an item only when its meaning is not the sum of its words** and the learner who knows every word still cannot understand it. Then write the whole phrase, with the words that belong to the meaning and no more.
- **A sentence, a quotation or a piece of ordinary speech is never an item.** If the learner understands it word by word, it is not a phrase to teach. Do not label such a thing an idiom to bring it nearer the top; a wrong label is worse than leaving it out.
- One item per idea; two senses of one word are two items.

## What to write for each item

A table, one item per line, tab-separated, **no header**:
`rank<TAB>item<TAB>line number<TAB>type<TAB>meaning`

- **line number**: the position of the line in the file, counted from 1, empty lines not counted.
- **type**: one word from `idiom`, `phrasal`, `formal`, `evaluative`, `word`, `thing`, `role`, `speech`.
- **meaning**: what the item means **in this line**, in Russian, at most 12 words, the sense that is used here (not a list of senses). It is shown to the author when they point at the item, so it must be enough to decide.

Read **every line of your part to the end**. Use the line numbers as they are written in the part. Sort by value, not by appearance, and do not make groups.

## Remember

Each item is a future topic: a word, or an expression with a meaning of its own, never a piece of ordinary speech. A single word stays a single word. The number of items is the one set in the task message, never more. The top of the list is meaning not from the parts, then formal and evaluative words; things, roles, moods and speech forms come below. Every row ends with its meaning in this line, in Russian. The output is the table only.
