# Environment: publish, update, keys, platforms

## Where a course lives now

Courses are kept **on the server** (`https://polylingy.com`), not in a learner's folder. The installed app (0.9.0 and later) starts with no courses; a learner signs in with Google, opens the **Library** tab and adds a course from the catalog. A course reaches the app only by being **published** to the catalog; there is no import button and no importing into the installed app's database (that path is for tools run from sources).

- The catalog is open for reading: `GET /api/v1/catalog/courses` (list with `id`, `name`, `version`), `GET /api/v1/catalog/courses/<id>/download` (the whole zip). No sign-in needed.
- Each publication is a new `version` (1, 2, 3 …) and keeps its own archive in the bucket (`courses/<slug>/v<N>.zip`).
- Progress of a learner is the journal of answers, tied to the ids of topics and exercises, and syncs with the account. It does not live in the course file.

## What the kit needs from the Polylingy repository

The scripts of the kit are independent. These need the app's repository (a checkout of Polylingy; set `POLYLINGY_ROOT` to it, or run from inside it):

| Need | Command (from the repository root) |
|---|---|
| Check a course file exactly as the server reads it | `./gradlew :client:checkCourse -Pcourse=<absolute path to .json or .zip>` |
| Sign in for publishing (once per machine) | `./gradlew :client:signIn -Pserver=https://polylingy.com` (Google sign-in in the browser; writes `publisher-session.txt` into the data folder and never prints it) |
| Screenshots of real pages, heights of the theory | `FilmShotsUiTest` (run by `shots.py` and `film_check_course.py --full`); it runs the app **from sources**, on the development data |
| Start the app from sources | `scripts/relaunch.ps1` (Windows), `scripts/relaunch.sh` (macOS) |

`:client:importCourse` still exists but writes into the database of a run from sources; it does not change what the installed app shows. Use it only to look at a course in a development build.

Gradle runs with the repository root as its working directory, so **give `-Pcourse` an absolute path**. On Windows use `gradlew.bat` in PowerShell or `./gradlew` in Git Bash; on macOS and Linux `./gradlew`. A JDK is provisioned by Gradle (the version is in `gradle/libs.versions.toml`).

## Publishing: the right and the session

- Publishing is a right of an account: the role of the account: `users.role` is `user` by default and only `admin` may publish (any course, whoever first published it). It is set by hand in the server's database (`docs/vm-deploy.md`, "Publishing courses to the catalog"). Without it the server answers 403. A new person or a new Google account must be made `admin` before they publish.
- The session of `signIn` appears in the app's list of devices as "curl"; ending it there ends publishing from that machine.
- Only the owner of a course (the account that first published its `id`) may publish a new version of it.
- **Windows note:** a process started from the Claude desktop app (Store build) may see a virtual copy of `%LOCALAPPDATA%`. If `signIn` was run from there, pass the real path of the session file with `--session`, or run the command in your own terminal.

## Update a course (the safe order)

1. **Base.** `python -X utf8 $TOOLS/scripts/fetch_course.py "Movies English" --out base.zip` downloads the course as the server holds it and prints its units, their ids, topic counts and the server version. Never build the base from a local database or from an old zip in Downloads: the server's archive is the truth.
2. **Add the unit.** In the new film's folder: `python -X utf8 $TOOLS/scripts/add_unit.py /path/to/base.zip` writes `course_next.zip`. It keeps every id of the old units, adds the new unit and says how many ids are kept and whether any are lost (a lost id means lost progress on it).
3. **Check.** `./gradlew :client:checkCourse -Pcourse=<abs path>/course_next.zip`, and `film_check_course.py`.
4. **Publish.** `python -X utf8 $TOOLS/scripts/publish.py course_next.zip --base base.zip.version --dry` first, then without `--dry`. `--base` makes the script refuse when the server is already on a newer version than the one the file was built on (another session may have published, for example covers or text fixes); then rebuild on the newer course, never publish over it. If you patch a published course, take it from the server again right before. Answers:
   - `201`: a new version, numbered by the server. The `version` inside the file is ignored; do not edit it.
   - `200`: the same content as the last version, nothing changed (safe to repeat).
   - `409 confirmation-required`: ids that learners' progress relies on are missing. Read the list; if it is not meant, fix the file. If it is meant, repeat with `--code <code>` (one use, one hour, for this file only).
   - `422 invalid-course`: the file does not read; the problems are listed with paths. Fix them in the generator.
   - `403`: the role is not `admin`; `401`: the session ended, sign in again; `413`: over 400 MB.
   A file over 100 MB cannot pass Cloudflare: send it with `curl --resolve polylingy.com:443:<IP of the server>` (`docs/vm-deploy.md`).
5. **See it in the app.** In the installed app (signed in with the same Google account) the course tile in "My Courses" shows an update arrow; after updating, the version on the course page ("v<N>") is the new one and the progress of every topic and exercise that kept its id is intact. Say what you saw.
6. **The installed program** is a build of its own date and needs a new installer for new features of the app (`./gradlew :app:releaseMsi` / `:app:releaseDmg`); courses do not need it, except that `minAppVersion` (set by the server) may require a newer app.

If a unit goes in with a **renamed** topic, that topic starts from zero (its id comes from its title); `add_unit.py` reports it as lost ids.

## Where the app keeps its data (for checks from sources)

| System | Installed app | Run from sources |
|---|---|---|
| Windows | `%LOCALAPPDATA%\Polylingy data` | `<Documents>\polylingy` |
| macOS | `~/Library/Application Support/Polylingy data` | `~/Documents/polylingy` |
| any | `-Dpolylingy.dataDir=<folder>` overrides both | |

The folder holds `polylingy.db` (courses, settings, the journal of answers), `backups/`, `images/<course id>/` and `logs/`. Do not write into the installed app's folder from a script. Quote the path (it contains a space). `extract_ids.py` reads that database read-only if a copy of a learner's course is ever needed; for building a unit use `fetch_course.py`.

## Keys (`.env` in the film's folder or a parent; never printed or committed)

```
GEMINI_API_TOKEN=…
ELEVENLABS_API_KEY=…
ELEVENLABS_VOICE_ID=…
ELEVENLABS_VOICE_ID_LADY=…
```

## Platform notes for the scripts

- `fonts.py` looks for Segoe UI (Windows), Arial (macOS), DejaVu Sans (Linux); set `FILM_FONT` and `FILM_FONT_BOLD` to any `.ttf` that draws IPA to override.
- Run Python with `-X utf8` on Windows (the course text has non-ASCII characters; the default console code page fails on IPA).
- Commands in `01-workflow.md` are written for bash; in PowerShell set variables with `$KIT = "…"` and use `python -X utf8 "$KIT\scripts\…"`.
