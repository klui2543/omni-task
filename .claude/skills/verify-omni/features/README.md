# Omni Task verification map

The maintained source for checking what the owner sees and does in Omni Task. Read this index before driving the
app, then use the matching feature file as the recipe. Each file is written from the owner's point of view: what the
feature does, how to reach it, how to drive it with `control-omni`, and what proves it worked.

What this harness drives: the web app (`web/`), the same screens the iPad and the Obsidian tab show, built from the same
vault logic as Android (`shared/`). It runs over the stand-in Google Drive and Calendar that `web/tests` use, so
nothing reaches the owner's real vault or calendar.

## Baseline preconditions

- `control-omni launch` (default: iPad size 820x1180, clock fixed at Thu 8 Oct 2026 09:20 Bangkok, seed `default`).
- The seed vault is `seed/default/vault/`: `Omni note.md` (17 tasks: overdue, today, a 🔁 daily, a `#รอ/พี่เอ`, the
  `#peddose` project with a ⛔ wait chain and branches, `#อนาคต`, done ones), `Bucket list.md` (a list note),
  `โปรไฟล์.md` (the assistant interview already answered). `seed/default/calendar.json` holds 3 events that show only
  after the owner allows the calendar (or `launch --calendar`).
- `control-omni doctor` prints `DOCTOR OK` before the first drive and after any failed one.
- The page opens signed in, on the Focus page (`โฟกัส`).

## Driving conventions

- Put the CLI on `PATH` once per shell: `export PATH="$(git rev-parse --show-toplevel)/.claude/skills/verify-omni:$PATH"`.
  Every command below is then literal: `control-omni <cmd>`. After `launch`, `export VERIFY_OMNI_RUN=<run id>` as it
  prints; commands refuse to guess the run. Touch things by role and accessible name
  (`--role button --name "เพิ่มงาน" --exact`), by label (`--label`), or by visible text (`--text`). Names are the Thai
  the owner sees; copy them from a `snapshot`, never translate.
- `--within "<dialog name>"` keeps a touch inside one sheet; `--withinRole main` (no name) keeps it inside the page,
  away from the bottom bar, which repeats names like `ตั้งค่า` and `งาน`.
- Below 1000 px wide (phone, iPad) the menu is a bottom bar, `navigation "เมนูหลัก"`: `โฟกัส`, `งาน`, `เพิ่มงาน` (+),
  `โปรเจกต์`, `ตั้งค่า`. At 1000 px or wider (`--viewport desktop`) the same navigation is a sidebar with `+ เพิ่มงาน`,
  `โปรเจกต์/ลิสต์` and a direct `ผู้ช่วย`; the recipes are written for the default iPad width. The assistant is
  reached from `ตั้งค่า` > `ผู้ช่วย` (or the `ถามผู้ช่วย` line under every page). `goto '#/tasks'` jumps straight
  to a page (`focus`, `tasks`, `projects`, `assistant`, `settings`) when the route itself is not what is being checked.
- A run's state carries over between recipes. Start a feature from a fresh `launch` when its preconditions need the
  seed as it was.

## Proof and skip reporting

- Capture the owner's action and the result: `snapshot --path <feature>/<step>.aria.txt` and
  `screenshot --path <feature>/<step>.png` after the action.
- Any change the owner makes must be proved in the vault too: `note ['<note name>'] --path <feature>/<note>.md` shows
  the note's text as Drive now holds it, and `writes` lists every write the app sent. A changed screen with an
  unchanged note is a failure.
- Record the feature file and the entry point used beside every artifact. Do not report an entry point as verified
  through a different one.
- Report a path that cannot be reached with the command tried and the missing precondition.

## Feature entry contract

Each feature file starts with an H1 title and one paragraph on what the owner sees. It then has exactly four H2
sections in this order: `Sub-features` (short IDs, one line each), `How to get to it (user POV)` (every entry point),
`Driving it with control-omni` (starts with `Preconditions:`, then labeled steps pairing an action, the exact command
and the observable result), and `Gotchas`. Keep code paths out; `FEATURE_MAP.md` at the repo root maps screens to files.

## Features

- [Focus page](./focus.md): the day plan, ticking, the calendar, logging why a task is stuck, sleep.
- [Task list](./tasks.md): every task by when it is due, search, filters, the edit sheet, subtasks and status.
- [Task views](./task-views.md): Kanban, Matrix, Timeline and the calendar views of the task list.
- [Quick add](./quick-add.md): the + sheet that turns a typed line into a task in `Omni note.md`.
- [Projects and lists](./projects.md): projects with progress, one project's page, Project Ygdrasil, list notes.
- [Assistant](./assistant.md): asking for a time for something, the answer's slots, writing it as a task.
- [Settings](./settings.md): sleep times saved to the profile, archive, theme, font, task kinds.

## Not driven by this harness

These are real features with no web surface; prove them on the owner's phone or in Obsidian, not here.

- Android only (needs the APK from the Build APK workflow and an Android device): home widgets (today, week, month
  with tap), the lock-screen card, system notifications for ⏰ 🎯 and the watch, voice notes by long press on +.
- Web, but needs a microphone and a browser with speech recognition, which the headless browser lacks: `พูด` in quick add.
- Obsidian only (needs Obsidian with Excalidraw and the plugin): the Ygdrasil drawing page and its side panel.
  `npm run preview` in `obsidian/` shows the Omni Task tab layout only.

## Known gaps (web surfaces with no recipe yet)

Found by the source pass of 2026-12-05. They are listed as sub-features but no step drives them; write a step before
calling them verified.

- The in-page reminder banner (`web/src/ui/Reminders.tsx`) and the `การแจ้งเตือน` settings card (`set-notify`).
- The stuck-log sheet `บันทึกงานค้าง` and the review queue (`web/src/ui/Stuck.tsx`).
- Image attach and note linking in the edit sheet (`web/src/ui/EditPanel.tsx`).
- Sign-in errors, the vault picker's folder browser and the conflict banner (`web/src/App.tsx`, `web/src/Home.tsx`).
- The Ygdrasil tray `งานที่ยังไม่มีบ้าน` (`web/src/ui/projects/StrayTray.tsx`, `proj-stray`).
