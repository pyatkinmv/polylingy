# Environment: install, update, keys, platforms

## What the kit needs from the Polylingy repository

The scripts of the kit are independent. Four things need the app's repository (a checkout of Polylingy; set `POLYLINGY_ROOT` to it, or run from inside it):

| Need | Command (from the repository root) |
|---|---|
| Check a course file exactly as the importer does | `./gradlew :client:checkCourse -Pcourse=<absolute path to .json or .zip>` |
| Import or update a course in the app's database | `./gradlew :client:importCourse -Pupdate=<course id> -Pcourse=<absolute path>` |
| Screenshots of real pages, heights of the theory | `FilmShotsUiTest` (run by `shots.py` and `check_course.py --full`) |
| Start the app from sources | `scripts/relaunch.ps1` (Windows), `scripts/relaunch.sh` (macOS) |

Gradle runs with the repository root as its working directory, so **give `-Pcourse` an absolute path**. On Windows use `gradlew.bat` in PowerShell or `./gradlew` in Git Bash; on macOS and Linux `./gradlew`. A JDK is provisioned by Gradle (the version is in the repository's `gradle/libs.versions.toml`).

## Where the app keeps its data

| System | Installed app | Run from sources |
|---|---|---|
| Windows | `%LOCALAPPDATA%\Polylingy data` | `<Documents>\polylingy` |
| macOS | `~/Library/Application Support/Polylingy data` | `~/Documents/polylingy` |
| any | `-Dpolylingy.dataDir=<folder>` overrides both | |

The folder holds `polylingy.db` (courses, settings, the journal of answers), `backups/`, `images/<course id>/` and `logs/`. The app is built and checked on Windows; the macOS port follows the same layout. The path of the installed data contains a space: quote it.

**Importing into the installed app's data** (not into the development data): the `importCourse` task opens the development folder by default, so point it at the installed one.

- bash / zsh (macOS, Git Bash):
  ```bash
  JAVA_TOOL_OPTIONS="\"-Dpolylingy.dataDir=$HOME/Library/Application Support/Polylingy data\"" ./gradlew :client:importCourse -Pupdate=<course id> -Pcourse=/abs/path/course_next.zip
  ```
  The inner quotes keep the space in the path (the JVM splits this variable on spaces). In Git Bash on Windows the value is `"\"-Dpolylingy.dataDir=C:\Users\<user>\AppData\Local\Polylingy data\""`. The Windows forms were run; the macOS form was not.
- PowerShell:
  ```powershell
  $env:JAVA_TOOL_OPTIONS = '"-Dpolylingy.dataDir=C:\Users\<user>\AppData\Local\Polylingy data"'
  .\gradlew.bat :client:importCourse "-Pupdate=<course id>" "-Pcourse=C:\abs\path\course_next.zip"
  Remove-Item Env:JAVA_TOOL_OPTIONS
  ```

## Update an installed course (the safe order)

1. **Version**: the new course file needs the same course `id` and a `version` higher than the installed one (`extract_ids.py` prints it; the app shows it in the course menu).
2. **Close the app**: only Polylingy's own processes (`Polylingy.exe` / `Polylingy.app`, or `java` whose command line has `com.polylingy.app.MainKt`). Never stop other processes.
3. **Back up** `polylingy.db` to `backups/polylingy-before-v<N>.db` in the data folder.
4. **Import** with `-Pupdate=<course id>` (above). The result line says the version and the number of topics. The update keeps the progress of every topic and exercise that keeps its id and replaces the content.
5. **Start the app** and say which version is running. From sources: `scripts/relaunch.ps1` (Windows; when the execution policy blocks it: `Start-Process powershell -ArgumentList '-NoProfile','-ExecutionPolicy','Bypass','-File','scripts\relaunch.ps1'`) or `scripts/relaunch.sh` (macOS). It closes any running Polylingy, builds and starts the current code on the data folder you pointed to; the window title says "(from sources)".
6. The installed program (`Polylingy.exe` / `.app`) is a build of its own date: it lacks newer features of the app until a new installer is built (`./gradlew :app:releaseMsi` / `:app:releaseDmg`). The course data is the same for both.

If a unit goes in with a **renamed** topic, that topic starts from zero; check the list of titles against the installed course before importing.

## Reading the ids of the installed course

`python $KIT/scripts/extract_ids.py "Movies English" [data dir]` reads the database read-only and writes `current_db_course.json` (the course as the app holds it). It is the base for `add_unit.py`: export or rebuild the zip of the course so far, with its images and sound, and pass it as `base.zip`.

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
