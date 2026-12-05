# Task list

The `งาน` page: every open task in the vault, grouped by when it is due (เลยกำหนด, วันนี้, สัปดาห์นี้, สัปดาห์หน้า,
ไม่มีวันที่), with a search box, filters, sorting and grouping, and an edit sheet for any task.

## Sub-features

- `tasks-groups` groups by due date with counts; done tasks are hidden.
- `tasks-tick` the round checkbox ticks a task and writes `- [x] ... ✅ <today>` to its line only.
- `tasks-search` `ค้นหาชื่องาน` narrows the list as the owner types.
- `tasks-filter` `กรอง` sheet (`/` focuses search): quick filters (ฉัน, Claude, วันนี้, เลยกำหนด), more filters, saved filters; the button shows how many are on.
- `tasks-edit` tapping a task opens `แก้ไขงาน`: status, due, scheduled, reminder, repeat, priority, kind, tag, subtasks, stuck log, notes, images, delete.
- `tasks-sort` `เรียงและจัดกลุ่ม` changes order and grouping.

## How to get to it (user POV)

- Bottom bar `งาน`.
- A task button on the Focus page or a project page opens the same `แก้ไขงาน` sheet.

## Driving it with control-omni

Preconditions:

- A fresh `launch`, `doctor` OK.

- **Open the list.** Run `control-omni click --role button --name งาน --exact --within เมนูหลัก --withinRole navigation`.
  Heading `งาน`; `heading "› เลยกำหนด 1"` holds `ส่งรายงาน เลย 7 ต.ค. งาน`; `heading "› วันนี้ 4"`.
- **Search.** Run `control-omni fill --role textbox --name "ค้นหาชื่องาน" --value "รายงาน"`. Only `ส่งรายงาน` and
  `ส่งรายงานความก้าวหน้า` remain. Clear it with `--value ""`.
- **Filter.** Run `control-omni click --role button --name กรอง --exact`, then
  `control-omni click --role button --name เลยกำหนด --exact --within กรอง` and
  `control-omni click --role button --name แสดง --within กรอง`. `control-omni count --role checkbox --name "ติ๊กเสร็จ"`
  prints `1`; the button now reads `กรอง 1`. Undo: `control-omni click --role button --name "กรอง 1"`,
  `control-omni click --role button --name ล้างทั้งหมด`, `control-omni press Escape`.
- **Edit a task.** Run `control-omni click --role button --name "เขียน paper"`. Dialog `แก้ไขงาน` shows
  `Omni note.md บรรทัด 16`. Run `control-omni fill --role textbox --name "เพิ่มงานย่อย" --value "ร่างบทนำ"`,
  `control-omni press Enter`, `control-omni click --role radio --name "กำลังทำ"`,
  `control-omni click --role button --name ปิด --within "แก้ไขงาน"`.
- **Proof in the note.** `control-omni note --path tasks/after-edit.md` shows
  `- [/] เขียน paper 📅 2026-10-14` followed by `    - [ ] ร่างบทนำ ➕ 2026-10-08`; `control-omni writes` lists the
  writes to the note.
- **Tick.** Run `control-omni click --role checkbox --name "ติ๊กเสร็จ ส่งรายงาน"`. The task moves under
  `heading "› เสร็จวันนี้ 1"` and the note line becomes `- [x] ส่งรายงาน #งาน ⏫ ➕ 2026-10-01 📅 2026-10-07 ✅ 2026-10-08`.

## Gotchas

- `งาน` is also the name of a tag group and a project; scope the bar button with `--within เมนูหลัก --withinRole navigation`.
- Ticking a task that has open subtasks opens the dialog `งานย่อยยังค้าง` (`ติ๊กงานย่อยด้วย`, `ติ๊กแค่งานนี้`, `ยกเลิก`)
  instead of ticking; a 🔁 task skips it.
- With `ถามเมื่อติ๊กเสร็จ` on (the default), ticking a top-level task that is not in a project, a list or a 🔁 shows a
  `status` toast `เสร็จแล้ว: <task>` with `ไว้ก่อน`, `ลบ`, `เก็บเข้าคลัง` (driven 2026-12-05 on `ทบทวนเคส`:
  `เก็บเข้าคลัง` moves the line to `Omni note Archive.md`). `ส่งรายงาน` is in project `งาน`, so it shows no toast.
- Entry points not driven here: opening the edit sheet from the Focus page or a project page (same sheet).
- Search and filters are kept on the device between visits; clear them before another recipe counts tasks.
- The edit sheet writes as each field changes; `ปิด` only closes it.
