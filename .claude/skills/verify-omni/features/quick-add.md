# Quick add

The `+` in the middle of the bottom bar opens `เพิ่มงาน`: one line where the owner types a task in plain Thai (`พรุ่งนี้`,
`วันจันทร์`, `25/10`, `9:00`, `!`/`!!`/`!!!` for priority, `#tag`), with chips for the tags in use. The sheet shows
how it understood the line, then `เพิ่ม` writes it to `Omni note.md` in TaskForge token order.

## Sub-features

- `add-parse` dates, times, priority and tags are read from the typed words and shown under the box.
- `add-chips` a tag chip (`#งาน`, `#peddose/แอป/เว็บ` ...) appends the tag.
- `add-write` `เพิ่ม` appends the line to `Omni note.md` with `➕ <today>`; a time becomes a `#remind-at-due ⏰` reminder.
- `add-when` `ถามผู้ช่วยว่าควรทำตอนไหน` hands the line to the assistant.
- `add-list` a list chip under `เลือกลิสต์หรือ Tag` turns `เพิ่ม` into `เพิ่มลงลิสต์`, shows `หมวด` chips, and writes to
  that list note instead.
- `add-voice` `พูด` (and a long press on + in Android) records speech.

## How to get to it (user POV)

- Bottom bar `เพิ่มงาน` (+), from any page (sidebar `+ เพิ่มงาน` on wide screens).
- Kanban column `เพิ่มงานใน <status>`.

## Driving it with control-omni

Preconditions:

- A fresh `launch`, `doctor` OK.

- **Open.** Run `control-omni click --role button --name เพิ่มงาน --exact`. Dialog `เพิ่มงาน` with
  `textbox "งานใหม่"`; `เพิ่ม` is disabled.
- **Type and tag.** Run `control-omni fill --role textbox --name "งานใหม่" --value "นัดหมอฟัน พรุ่งนี้ 9:00 !!"` and
  `control-omni click --role button --name "#งาน" --exact`. The box reads `นัดหมอฟัน พรุ่งนี้ 9:00 !! #งาน`; the sheet
  shows `พรุ่งนี้ เตือน 09:00 #งาน สูง`.
- **Add.** Run `control-omni click --role button --name เพิ่ม --exact --within เพิ่มงาน`. The sheet closes.
- **Proof in the note.** `control-omni note --path quick-add/note.md` ends with
  `- [ ] นัดหมอฟัน #งาน #remind-at-due ⏰ 09:00 ⏫ ➕ 2026-10-08 📅 2026-10-09`.

## Gotchas

- `เพิ่ม` exists elsewhere (settings, lists); always scope it `--within เพิ่มงาน`.
- `!!` is high (⏫); one `!` and three `!!!` map to other levels; check the token, not the word under the box.
- Entry points not driven here: the sidebar `+ เพิ่มงาน` (desktop width) and Kanban's `เพิ่มงานใน <status>`.
- `พูด` needs a microphone; this harness cannot prove voice (see the index).
