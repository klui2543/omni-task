# Omni Task verification map

The maintained source for checking what the owner sees and does in Omni Task. Read this index before driving the
app, then use the matching feature file as the recipe. Each file is written from the owner's point of view: what the
feature does, how to reach it, how to drive it with `control-omni`, and what proves it worked.

What this harness drives: the web app (`web/`), the same screens the iPad and the Obsidian tab show, built from the same
vault logic as Android (`shared/`). It runs over the stand-in Google Drive and Calendar that `web/tests` use, so
nothing reaches the owner's real vault or calendar.

## Baseline preconditions

- `control-omni launch` (default: iPad size 820x1180, clock starting at Thu 8 Oct 2026 09:20 Bangkok, seed `default`).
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

13 feature files, written 2026-12-05 and completed 2026-12-06; every recipe in them was driven live on the stand-in.

- [Sign-in and sync](./sign-in-and-sync.md): signing in and out, the vault picker and folder browser, reading again after an outside edit, the undo bar, a line edited elsewhere.
- [Focus page](./focus.md): the day plan, ticking, the calendar, every card, the ⋮ menu and its `ด่วน` rule, countdown, sleep.
- [Stuck and review](./stuck-and-review.md): why a task is stuck (`ติดอะไร`), the stuck-log sheet, the review round for tasks with no deadline.
- [Task list](./tasks.md): every task by when it is due, search, quick and saved filters, sort and group, hide done.
- [Edit a task](./edit-task.md): the `แก้ไขงาน` sheet, every field and the token it writes, subtasks, images, linked notes, delete, the archive bar after ticking.
- [Task views](./task-views.md): Kanban, Matrix, Timeline and the month, 7, 3 and 1 day calendars, on the task list and on a project.
- [Quick add](./quick-add.md): the + sheet, every way of typing a date, time, priority and tag, list mode, hint chips.
- [Projects](./projects.md): project cards, stars and order, turning a tag into a project, one project's page, rename, mind map.
- [Project Ygdrasil](./ygdrasil.md): every project as one tree, filters, zoom, ticking, the tray of tasks with no project.
- [Lists](./lists.md): list notes such as Bucket list: create, add, tick, categories, icon, pull tasks in, delete.
- [Assistant](./assistant.md): the first-visit interview, asking for a time, slots, every shortcut, plans, the calendar write flow.
- [Settings](./settings.md): every card, what each writes (profile note, `omni-settings.json`) and what survives a reload.
- [Reminders](./reminders.md): the in-page reminder bar for ⏰ and 🎯 tasks and its buttons.

## Not driven by this harness

These are real features with no web surface; prove them on the owner's phone or in Obsidian, not here.

- Android only (needs the APK from the Build APK workflow and an Android device): home widgets (today, week, month
  with tap), the lock-screen card, system notifications for ⏰ 🎯 and the watch, voice notes by long press on +.
- Web, but needs a microphone and a browser with speech recognition, which the headless browser lacks: `พูด` in quick add.
- Obsidian only (needs Obsidian with Excalidraw and the plugin): the Ygdrasil drawing page and its side panel.
  `npm run preview` in `obsidian/` shows the Omni Task tab layout only.
- Obsidian tab only: the side menu that swipes in and out inside the Omni Task tab, with `อยู่ใน Obsidian` and
  `อัปเดตล่าสุด` (the web page has the bottom bar or sidebar instead).

## Known gaps (on the web, not driven yet)

Each feature file lists its own under `Gotchas` ("not driven"). The larger ones, and why:

- The harness cannot cut the network, move the clock a day on, or slip a write in between two of the app's own: so the
  offline badge, the 24 hour sign-in expiry and the `การแก้ที่ชนกัน` clash banner stay with `web/tests` (sync and session specs).
- The stand-in Google always says yes: sign-in errors and refused permissions are not seen here.
- Dragging inside Project Ygdrasil does not take the harness's mouse drag; finger holds, pinch and Ctrl + wheel zoom
  are not driven anywhere.
- A reminder that comes due while the page is open, and a snoozed reminder ringing again.
- `ถาม Claude` and event links open new browser tabs; only that they are offered is checked.
