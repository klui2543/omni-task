# Settings

`ตั้งค่า`: language, the usual sleep and wake times (kept in the profile note the assistant and Focus page read), when
done tasks move to the archive and whether to ask on ticking, theme and colour set, text size, font, task kinds (hide
the built-in ones, add your own), and the account, calendar and data section. It also leads to the assistant.

## Sub-features

- `set-sleep` `เวลานอนประจำ`, `เวลาตื่นประจำ` write `- นอน:` and `- ตื่น:` in `โปรไฟล์.md`.
- `set-archive` `ย้ายเข้าคลังอัตโนมัติหลัง` (ไม่ย้าย ... 30 วัน) and the switch `ถามเมื่อติ๊กเสร็จ ...`.
- `set-look` theme (ตามระบบ, สว่าง, มืด), colour set (`สงบ (Graphite)`, `สีเดิม (มืดเท่านั้น)`, which disables สว่าง), text size (90% to 130%), font.
- `set-kinds` `region "ประเภทงาน"`: hide `มีคนรอ`, `ลงทุนอนาคต`, `พักไว้ก่อน`; add a kind with emoji and name.
- `set-account` `บัญชีและข้อมูล`: Google account, calendars shown, sync.

## How to get to it (user POV)

- Bottom bar `ตั้งค่า`.

## Driving it with control-omni

Preconditions:

- A fresh `launch`, `doctor` OK.

- **Open.** Run `control-omni click --role button --name ตั้งค่า --exact --within เมนูหลัก --withinRole navigation`.
  Heading `ตั้งค่า`; `textbox "เวลานอนประจำ"` reads `22:30`.
- **Change sleep time.** Run `control-omni fill --role textbox --name "เวลานอนประจำ" --value "23:00"` and
  `control-omni press Tab`. `control-omni note โปรไฟล์.md --path settings/profile.md` has `- นอน: 23:00`. The Focus
  page then shows `นอน 23:00`.
- **Theme.** Run `control-omni click --role radio --name มืด`. The radio is checked and
  `control-omni screenshot --path settings/dark.png` shows the dark theme.
- **Proof.** `snapshot --scope main --path settings/after.aria.txt`.

## Gotchas

- The time box saves on its change event, which `fill` fires; `press Tab` is harmless. A value not `HH:MM` is not saved.
- Changing the sleep time or theme writes no new note. Other pages write `omni-settings.json` (project order, stars,
  views) and `omni-behavior.json` in the Omni folder as the owner works; `control-omni notes` lists them.
- `เพิ่ม` here belongs to the kinds form; scope it `--within ประเภทงาน --withinRole region`.
