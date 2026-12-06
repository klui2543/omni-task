---
name: verify-omni
description: Drive the Omni Task web app (the iPad and Obsidian-tab screens, same vault logic as Android) like the owner does, over a stand-in Google Drive and Calendar, and prove a change from the screen and from the vault note it writes. Use after changing web/src or shared/, before saying a user-facing change works, or to check what a feature does today. Feature map in features/.
---

# Verify Omni Task

`control-omni` (in this folder) starts the web app from this checkout, signs in to a stand-in Google that holds a seed
vault, and keeps one browser page open that you drive one command at a time. Every change the app writes lands in the
stand-in Drive, where `control-omni note` reads it back. Nothing reaches the owner's real vault, calendar or phone.

Read `features/README.md` first, then the feature file for what you are checking. Run every command from this folder
(`cd .claude/skills/verify-omni`) or by full path.

## Launch

```
./control-omni launch                  # iPad size, clock Thu 8 Oct 2026 09:20 Bangkok, seed "default"
./control-omni launch --viewport phone --calendar --now 2026-10-12T18:30:00+07:00
export VERIFY_OMNI_RUN=<run id it prints>   # required: commands never guess the run (other sessions share the folder)
```

- First run in a fresh checkout: it runs `npm ci` in `web/`, `npm run core` (Gradle compiles `shared/` to JavaScript,
  about 3 minutes, needs JDK 17) and `npm run build`. Later runs rebuild only when `web/src` is newer than `web/dist`;
  `--build` forces it. A change in `shared/` needs `cd web && npm run core` first, launch cannot see it.
- Ready means: the server answers, the daemon signed in through the stand-in Google, picked `ObsidianVault`, and the
  Focus page shows `สวัสดี...`. Launch prints `ready: <url> (<viewport>, clock ..., build <hash>, git <rev>)`.
- Seeds: `seed/<name>/vault/` mirrors the vault from its root; `seed/<name>/calendar.json` is a list of events on the
  primary calendar, or `{ "events": [...], "others": [{ "id", "name", "selected", "events" }] }` for more calendars.
  Seeds today: `default`, `D-views` (two extra tasks, quick-add hints), `F-noprofile` (no profile note, so the assistant
  interviews), `G-reminders` (tasks at 10:00 for the reminder banner).
- Options: `--id <name>` (the run id; default a timestamp), `--viewport phone|ipad|desktop` (412x915, 820x1180, 1440x900), `--now <ISO>` (where the page's clock starts; it then runs on),
  `--calendar` (calendar already allowed; otherwise the owner presses `อนุญาต`), `--seed <dir under seed/>`, `--port N`.
- Each run is isolated: its own port, its own browser, its own in-memory Drive. Two runs can live side by side.
- Chromium: `$CHROMIUM_PATH`, else `/opt/pw-browsers/chromium`, else Playwright's own.

## Doctor

`./control-omni doctor` before the first drive, and again after anything surprising. It checks that the server and
daemon this run started are alive, that the server serves the Omni web app, that `web/dist` is still the build it
launched with, and that the page is signed in (`navigation "เมนูหลัก"` present). It prints the page URL, the page's
clock, the number of notes and writes, and the last console errors, then `DOCTOR OK`. Exit code 1 and `DOCTOR FAIL`
with reasons otherwise. A rebuilt `web/dist`, or web sources newer than the build being served, fail doctor on purpose: relaunch (it
rebuilds) to drive the new code.

## Drive

```
./control-omni goto '#/tasks'                                  # focus | tasks | projects | assistant | settings
./control-omni click --role button --name "เพิ่มงาน" --exact
./control-omni fill  --role textbox --name "งานใหม่" --value "ซื้อยา พรุ่งนี้"
./control-omni click --role button --name เพิ่ม --exact --within เพิ่มงาน     # inside dialog "เพิ่มงาน"
./control-omni click --role button --name ผู้ช่วย --exact --withinRole main  # inside the page, not the bottom bar
./control-omni fill  --label "ข้อความถึงผู้ช่วย" --value "..."
./control-omni click --role checkbox --name "ติ๊กเสร็จ ซื้อนม"
./control-omni press Enter            # Tab, Escape ...
./control-omni see   --text "เวรเช้า OPD"           # waits up to 10 s; --gone waits for it to leave
./control-omni count --role checkbox --name "ติ๊กเสร็จ"
./control-omni longpress --role button --name "..." [--ms 800]
./control-omni select --label "..." --value "..."
./control-omni upload --label "แนบรูป" --file /path/pic.png     # sets a file input; no picker opens
./control-omni drag --text "ทบทวนเคส" --exact --to-role region --to-name "กำลังทำ"   # held press, then move
./control-omni reload
```

- Handles are roles and accessible names in the owner's Thai, exactly as `snapshot` prints them. Names match as
  substrings unless `--exact`; the first match is used unless `--nth i`.
- `--within "<name>"` scopes to a dialog or confirm (alertdialog) of that name; with `--withinRole <role>` it scopes to
  that role instead (`--withinRole region|navigation|main|group|status` for other containers;
  `--withinRole main` alone scopes to the page). `count` honors the same scoping. The bottom bar is `navigation "เมนูหลัก"`.
- A failed touch prints `FAIL <cmd>: <reason>` and exits 1; the page stays as it was. Run `snapshot` to see why.
- `edit '<note>' --file <path>` replaces a note's text as if Obsidian or the phone had written it (a new Drive version),
  to check how the app takes an outside change.

## Evidence

- Everything goes to `/tmp/verify-omni/evidence/<run id>/` (or `$VERIFY_OMNI_EVIDENCE/<run id>/`), which cleanup never
  touches. Paths you give are relative to it; folders are made as needed.
- `snapshot [--scope css] --path <feature>/<step>.aria.txt` saves the accessibility tree; `screenshot --path
  <feature>/<step>.png [--full]` saves the screen; `note ['<name or vault path>'] --path <feature>/<note>.md` saves a
  note's text as Drive holds it (default `Omni note.md`); `notes` lists every note; `note` on an image prints its kind and size (`(binary: WebP, ...)`), not its bytes; `writes` lists every write the app
  sent to Drive.
- Proof standards: drive the owner's real path (buttons, sheets, the bottom bar), not `goto` or `edit` when the path is
  what you are checking. Capture the action and the state after it, not only the last screen. A change the owner makes
  is proved only when the note shows it too: read `note` after the action and compare whole lines. The stand-in Drive
  and Calendar are the only mocks; they replace Google, the app's own boundary.

## Cleanup

`./control-omni cleanup` (the one live run, or `--run <id>`; `--all` for every run under `/tmp/verify-omni/runs/`)
stops the server, daemon and browser this run started (process ids it recorded, checked against their command lines,
plus the browser's `--verify-omni-run=<id>` mark) and removes the run's folder. It never kills by process name and
never deletes evidence; a failed launch cleans itself up the same way; it prints where the evidence is. Run it after every failed attempt
too.

## What it cannot prove

Android widgets, the lock-screen card, reminders and the watch, voice, and the Obsidian Ygdrasil drawing have no web
surface (see the end of `features/README.md`). Real Google sign-in, Drive conflicts across devices and the service
worker's offline mode are covered by `web/tests` (`npm test` in `web/`), not by this skill.

## What the stand-in does that the owner's devices do not

Proved in a cloud container. These steps exist only here, so behavior that depends on them stays unproved until the
owner checks on the iPad, the phone or Obsidian:

- Google sign-in, Drive and Calendar are the in-memory stand-in from `web/tests/fakeGoogle.ts`; the stand-in also
  makes folders when the app asks (`allowFolders`), as Drive does.
- The app is built with a test Google client ID, and its service worker is blocked (no offline cache).
- `--calendar` writes the calendar permission into the page's storage instead of asking Google.
- The page's clock starts at `--now` (default Thu 8 Oct 2026 09:20) instead of today, and runs at normal speed.

## Keeping it honest

When a screen changes, update its feature file in the same change, and `FEATURE_MAP.md` (screens to files). Run
`/pstack:maintain-verification-skill` to audit the whole map against the source and a live run.
