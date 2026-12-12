# Settings

`ตั้งค่า`: language, the usual sleep and wake times (kept in the profile note the assistant and Focus page read), when
done tasks move to the archive and whether to ask on ticking, theme and colour set, text size, font, task kinds (hide
the built-in ones, add your own), what counts as urgent, the calendars shown, the account and data section, and the
task-reminder card. It also leads to the assistant. Almost every choice is kept in the browser's own storage and is
also written to `omni-settings.json` in the Omni folder (the file Android shares); only the sleep times go to a note.

## Sub-features

- `set-lang` `ภาษา`: `ไทย` is the only choice, `English` is disabled (Android only).
- `set-sleep` `เวลานอนประจำ`, `เวลาตื่นประจำ` write `- นอน:` and `- ตื่น:` in `โปรไฟล์.md`.
- `set-archive` `ย้ายเข้าคลังอัตโนมัติหลัง` (ไม่ย้าย, 1, 3, 7, 14, 30 วัน; default 7) moves finished tasks to `Omni note Archive.md`.
- `set-ask` the switch `ถามเมื่อติ๊กเสร็จ` (default on).
- `set-look` theme (ตามระบบ, สว่าง, มืด), colour set (`สงบ (Graphite)`, `สีเดิม (มืดเท่านั้น)`, which disables สว่าง), text size (90%, 100%, 115%, 130%), font (5 choices).
- `set-kinds` `region "ประเภทงาน"`: hide or show `มีคนรอ`, `ลงทุนอนาคต`, `พักไว้ก่อน`; add or delete a kind of your own (emoji and name, tag `#<name>`).
- `set-urgent` `ด่วน`: `ภายใน 2 วัน`, `ภายใน 3 วัน`, `ภายในสัปดาห์นี้` (default).
- `set-calendars` `region "ปฏิทินที่แสดง"`: one switch per Google calendar; only present once the calendar is allowed.
- `set-account` `บัญชีและข้อมูล`: `โหลดใหม่`, `เปลี่ยน vault` (`เลือกใหม่`), `Google Calendar` (`อนุญาต` until allowed), `ออกจากระบบ`.
- `set-notify` `region "การแจ้งเตือน"`: the reminder switch, device permission, `ทดสอบ`. Driven in [reminders.md](./reminders.md).

## How to get to it (user POV)

- Bottom bar `ตั้งค่า`.
- On a narrow screen the page starts with a `ผู้ช่วย` row that leads to the assistant.

## Driving it with control-omni

Preconditions:

- A fresh `launch --calendar` (the calendar card and the `Google Calendar` row need the calendar allowed), `doctor` OK.
- Scope every touch to the page with `--withinRole main` when the name also appears in the bottom bar.

- **Open.** Run `control-omni click --role button --name ตั้งค่า --exact --within เมนูหลัก --withinRole navigation`.
  Heading `ตั้งค่า`; `textbox "เวลานอนประจำ"` reads `22:30`, `textbox "เวลาตื่นประจำ"` `06:30`. `control-omni notes` has no
  `omni-settings.json` yet.
- **Change sleep time.** Run `control-omni fill --role textbox --name "เวลานอนประจำ" --value "23:00"` and
  `control-omni press Tab`. `control-omni note โปรไฟล์.md --path settings/profile.md` has `- นอน: 23:00`. The Focus
  page then shows it: `control-omni snapshot | grep 'button "นอน 23:00"'` (`see --text` can hit a hidden copy first). `เวลาตื่นประจำ` the same way (`07:00` gave `- ตื่น: 07:00`); one write to the profile each.
- **Archive days.** Run `control-omni click --role radio --name "3 วัน"`. `control-omni note omni-settings.json` now exists
  and has `"archive.days": { "int": 3 }`; the sleep time was not touched. With 3 days nothing moves (the only plain
  done task is 1 day old). Run `control-omni click --role radio --name "1 วัน"`: the page shows the alert
  `ย้ายงานที่เสร็จ 1 งานเข้าคลังแล้ว`, `control-omni notes` lists `Omni note Archive.md` holding
  `- [x] เสร็จแล้วเมื่อวาน ✅ 2026-10-07` under `## 2026-10`, and `Omni note.md` no longer has that line. `สรุป requirement`
  (a `#peddose` project task) stays.
- **Ask switch.** Run `control-omni click --role switch --name "ถามเมื่อติ๊กเสร็จ"`. The switch turns off and
  `omni-settings.json` has `"archive.askOnDone": { "bool": false }`.
- **Urgent rule.** Run `control-omni click --role radio --name "ภายใน 2 วัน"`; `omni-settings.json` has
  `"urgentRule": { "string": "TWO_DAYS" }`.
- **Theme and colour set.** Run `control-omni click --role radio --name มืด` and
  `control-omni click --role radio --name "สีเดิม"`. Both radios are checked and `radio "สว่าง"` is `[disabled]`;
  `control-omni screenshot --path settings/dark.png`. `omni-settings.json` has `"appearance.theme": "DARK"` and
  `"appearance.palette": "MIDNIGHT"`. Then `control-omni click --role radio --name "สงบ"` and
  `control-omni click --role radio --name สว่าง`: `LINEAR` and `LIGHT`.
- **Text size and font.** Run `control-omni click --role radio --name "130%"` and
  `control-omni click --role radio --name "Prompt"`. `omni-settings.json` has `"appearance.scale": { "float": 1.3 }` and
  `"appearance.font": { "string": "PROMPT" }`; `control-omni screenshot --path settings/look.png`.
- **Hide a kind.** Run `control-omni click --role button --name "ซ่อน มีคนรอ"`. The button becomes `แสดง มีคนรอ`;
  `omni-settings.json` has `"hiddenKinds": { "set": ["WAITING"] }`. After `ซ่อน ลงทุนอนาคต`, the Focus page (`goto '#/focus'`)
  has no `ลงทุนอนาคต` card (the card button `ลงทุนอนาคต 1` is gone). `แสดง ...` puts them back.
- **Add and delete a kind.** Run `control-omni fill --label "อีโมจิของประเภท" --value "🧪"` and
  `control-omni fill --label "ชื่อประเภทใหม่" --value "ทดลอง"`; the form says `จะติดแท็ก #ทดลอง`. Run
  `control-omni click --role button --name เพิ่ม --exact --within ประเภทงาน --withinRole region`. The list shows `🧪 ทดลอง #ทดลอง`
  with `ลบ 🧪 ทดลอง`, and `omni-settings.json` has `"customKinds": { "set": ["ทดลอง\t🧪\tทดลอง"] }`. Adding the same name
  again shows `มีประเภทนี้อยู่แล้ว`. `ลบ 🧪 ทดลอง` was not driven (see Gotchas).
- **Calendars shown.** Under `launch --calendar` the card lists `ปฏิทินของฉัน` (`ปฏิทินหลัก`). Run
  `control-omni click --role switch --name "ปฏิทินของฉัน"`: it turns off, and the Focus page no longer shows the
  `ประชุมทีมยา` event (`control-omni snapshot --scope main | grep -c ประชุมทีมยา` gives 1 before, 0 after). Nothing is
  written to Drive. Click it again to restore.
- **Reload (`โหลดใหม่`).** Run `control-omni click --role button --name "โหลดใหม่"` in `บัญชีและข้อมูล`: re-reads the vault, no
  change to the page (sleep time, look and kinds stay).
- **Change vault.** Run `control-omni click --role button --name "เลือกใหม่"`: the page shows `เลือก vault` with one
  button `ObsidianVault`. Run `control-omni click --role button --name "ObsidianVault"` to come back to `ตั้งค่า`.
- **Sign out.** Run `control-omni click --role button --name "ออกจากระบบ"`: the sign-in page (`เข้าสู่ระบบด้วย Google`)
  shows. Sign-in itself belongs to the sign-in feature file; nothing after it was driven here.

### What each choice writes, and whether it survives `control-omni reload`

All of these survived `control-omni reload` then `goto '#/settings'` (each driven once, in one run).

- Sleep and wake times: the profile note `โปรไฟล์.md` only (one write each). Survive: yes, they live in the vault.
- Archive days, ask switch, urgent rule, theme, colour set, text size, font, hidden and custom kinds: the browser's own
  storage and `omni-settings.json` (one debounced write of the whole file a few seconds after the change). Survive: yes.
  The sweep with a new archive day rewrites `Omni note.md` and creates `Omni note Archive.md`.
- Calendars shown: the browser's own storage only, not in the file. Survives reload: not driven (the switch was restored before the reload).
- Language: nothing. `โหลดใหม่`, `เปลี่ยน vault`, `ออกจากระบบ`: nothing in the vault.

## Gotchas

- The time box saves as soon as its value changes; `fill` is enough and `press Tab` is harmless. A value that is not
  a full `HH:MM` time is not saved.
- Changing the sleep time writes the profile note only. The first change of any other choice creates
  `omni-settings.json` with every key Android uses; it is written a second or two later, so `sleep 3` before `note`.
  `omni-behavior.json` is written by reminders and ticking (see reminders.md).
- `เพิ่ม` here belongs to the kinds form; scope it `--within ประเภทงาน --withinRole region`.
- `ปฏิทินที่แสดง` and the `Google Calendar` row exist only with the calendar allowed. The stand-in lists only the
  primary calendar `ปฏิทินของฉัน`: the harness seed has no way to add other calendars (`calendar.json` is events only), so a
  second calendar's switch, the `ปฏิทินที่เพิ่มใหม่` default and the error line are not driven.
- Without `--calendar` the `Google Calendar` row has the `อนุญาต` button; not driven here (calendar allowing is the
  Focus page's recipe).
- Choosing a theme under `สีเดิม` is blocked: `สว่าง` is disabled while the colour set is `สีเดิม`; the page stays dark.
- Not driven: `ลบ ...` on a custom kind, English (disabled), the `อนุญาต` device-notification permission (headless
  browser), the Obsidian variant (`Vault <name>`, `GoogleRow`), the failure notes (`อ่านโปรไฟล์ไม่ได้`,
  `บันทึกโปรไฟล์ไม่ได้`).
- The kind `มีคนรอ` hidden: Focus still shows a nudge sentence about `มีคนรอ` tasks (`ตอบอีเมลทุน`); only the card goes.
  Treat as observation, not proved a bug.
