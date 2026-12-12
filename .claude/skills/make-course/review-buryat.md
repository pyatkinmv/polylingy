# Review of the Buryat course (the part of `review-course` that is only for it)

Read together with `.claude/skills/review-course/SKILL.md` (the method, the same for every course). Here is what is specific to the Buryat course and its books.

- **Persona in the prompt:** a native speaker of Buryat and an experienced teacher of it to Russian-speaking beginners; ask for a check of every word, sign, form, gender, plural,
  spelling, reading and translation. Say that `‹…›` is a Latin reading shown above a word and that "added by the course author, not in the source" marks exercises the author invented.
- **Checks before the reviewers and after the fixes:** `checkCourse`, `lint.py` (0 suspicious texts), `sanity.py` (it also catches "пропуск без подсказки": a blank that hides a whole word with nothing to derive it from).
- **A doubt about a word or form** is settled by `checking-forms.md` (books, dictionary, the two corpora, websites, a native speaker) before it is fixed or rejected.
  What touches the source is checked against the source: the book's answer key settles a key, a reviewer's memory does not.
- **Forms derived by a rule** rather than taken from a source go to a generated list (`course2/review_log.py` -> `review-forms-by-rule.md`).
- **Where the triage is written:** `build-notes/buryat/review-decisions.md` (accepted, rejected with the reason, open for a native speaker).
- Reviewers also judge the order of topics, including small vocabulary topics, and name sections where a picture would help (`pictures.md`, "Visualise where it helps").
