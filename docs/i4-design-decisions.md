# I4: decisions of the mockup rounds

Mockups are shown as screenshots; each round is a few separate decisions, each choosing one of several variants of the same thing.

## Round 1 — account and sign-in (decided)
- Where the account lives once signed in: **A1** — an avatar in the top bar; a menu with sync status, devices and sign-out (not a tab, not Settings, not a status bar).
- How a guest learns they can sign in: **B1** — nothing pushed; a dashed avatar in the bar, the offer appears when it is clicked.
- Fixed steps, not chosen: waiting for the browser during Google sign-in, a summary of the merge on a device that already has data, and three kinds of messages (offline, wrong clock, signed out on another device).

## Round 2 — how the app tells things (decided)
- A sync problem (wrong clock, offline, signed out elsewhere): **C2** — a dot on the avatar, the details and "Retry" in the avatar's menu.
- A new version of a course: **D3** — an arrows icon on the course's tile with a tooltip; click updates, progress kept.

## Round 3 — adding a course (decided)
- Where the catalog lives: **E3** — a "Library" tab in the top bar; the old "Courses" tab is renamed "My Courses"; no "Add course" button.
- Courses you already have: **F2** — one list; each course has a button by its state: Add, Update (only when a newer version exists) or the label "Added" (not clickable).
- Download: **G1** — the Add button turns into a progress bar on the row; when done the course appears in My Courses at once and shows "Added" in the Library.

## Round 4 — special states of a course (decided)
- A course that needs a newer app: **H2** — a button "Update the app" in the same green as "Add" (primary), in place of Add/Update.
- A course removed from the library: **I2** — a "!" icon on the tile with a tooltip ("No longer in the library. It stays on this device, your progress is kept."); the tooltip must not cover the icon. Only the user removes such a course from the device.

## Round 5 — what remains after import is removed (decided)
- Import, export, "Update from file…", the bundled course and the JSON editor are removed (D14, D18).
- Empty My Courses: **K1** — an empty screen with one big "Open the Library" button.
- Removing a course from the device: **L1** — a "···" menu on the tile (Admin, Study settings, Remove from my courses).

## Round 6 — mandatory sign-in (decided 2026-12-06, mockups on the canvas, page Round 32)
- The app works only with an account: **MA1** — a short sign-in screen instead of the app, no "without an account".
- Signing out: **MB0** a short question; **MB1** "Saving your answers…" (everything is sent first, then this computer is cleared); with no connection **MB3** — signing out is off, the menu says why, nothing is lost. No backups in the interface.
- The session ended on another device: **MR2** — the sign-in screen again ("Sign in again", as the same account, with the number of answers waiting); the answers stay on the computer until then; "Discard these answers and start over" is the only way to delete them. Another person signing in over unsent answers: **MC2** (discard, or go back and sign in as the first one).
- Not built: carrying over data from before accounts (MD1/MD2).

All five mockup rounds above are decided. Built (0.9.0): the foundation, the account, the My Courses and Library tabs and the removal of import, export, "Update from file…", the editing of a course and the JSON editor. Sync results are told in a small notice at the bottom of the window (courses added or removed, answers from other devices; wording not mocked up). The update icon (D3) is built: arrows on the tile of a course the library has a newer version of, tooltip above, a click updates and keeps progress; offline there is no icon. The "removed from the library" state (I2) is built: a "!" on the tile of a course that came from the library (it is in "my courses") and is no longer in the catalog; so Add records the course in "my courses" for a guest too. Admin of a whole course is built (the menu item of L1 and a button on the course page: every unit with its theory and exercises on one page). Google sign-in is built on the app side: "Continue with Google" opens the browser (loopback + PKCE), the app waits with a Cancel button and sends the ID token to the server; the client comes from `GoogleOAuthConfig.find` (system properties, env `POLYLINGY_GOOGLE_CLIENT_ID`/`_SECRET`, `<data dir>/google-oauth.json`, then a `google-oauth.json` bundled in `client/src/desktopMain/resources`, git-ignored). Checked only against a stand-in for Google: no client id exists yet.
