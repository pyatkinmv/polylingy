# Logo and icons

The logo of Polylingy is `logo.svg`: a tree that is a person (head, arms as branches, leaves) on a cream tile. It was chosen from four candidates
(`candidates/`, A book with a sprout, B tree on teal, C tree-person, D book with three leaves) that were traced from a generated sheet and
redrawn as exact shapes (mirror-symmetric, leaves as a formula; the tools are in `tools/`).

Every icon is made from `logo.svg` by one script, so a change of the logo is one edit and one command:

```
python -I docs/branding/tools/make_assets.py     # needs: pip install pillow resvg_py
```

It writes (commit the result):

| What | File |
|---|---|
| Windows installer and shortcut | `app/icons/polylingy.ico` (16 to 256 px) |
| macOS | `app/icons/polylingy.icns` (tile with the usual margin) |
| Window icon | `app/src/desktopMain/resources/polylingy.png` (256 px) |
| The site (favicon, home screen) | `server/src/main/resources/static/logo.svg`, `favicon.ico`, `apple-touch-icon.png` |
| In the app (sign-in screen, top bar) | `app/src/commonMain/kotlin/com/polylingy/app/ui/AppLogo.kt` (generated, do not edit) |
| Android / iOS later | `png/logo-<size>.png` (16 to 1024) and `png/logo-macos-1024.png` |

Not in the repository: the logo on Google's consent screen is set by hand in the Google Cloud console (OAuth consent screen, "App logo", 120 px,
use `png/logo-128.png`).

`tools/trace_logos.py` (with `bezfit.py`, `symmetry.py`, `lens.py`, `compare.py` and the crops in `tools/src/`) is how the candidates were made
from the generated pictures; it is kept for the record and is not needed to change the icons.
