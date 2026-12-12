# Task list

The `งาน` page: every open task in the vault, grouped by when it is due (เลยกำหนด, วันนี้, สัปดาห์นี้, สัปดาห์หน้า,
ไม่มีวันที่), with a search box, filters, sorting and grouping, and an edit sheet for any task.

## Sub-features

- `tasks-groups` groups by due date with counts; done tasks are hidden.
- `tasks-tick` the round checkbox ticks a task and writes `- [x] ... ✅ <today>` to its line only.
- `tasks-search` `ค้นหาชื่องาน` narrows the list as the owner types.
- `tasks-filter` `กรอง` sheet (`/` focuses search): quick filters (ฉัน, Claude, วันนี้, เลยกำหนด), more filters, saved filters; the button shows how many are on.
- `tasks-edit` tapping a task opens `แก้ไขงาน` (every field is in [Edit task sheet](./edit-task.md)).
- `tasks-sort` `เรียงและจัดกลุ่ม`: `จัดกลุ่มตาม` (วันที่, โน้ต, ความสำคัญ, Tag, สถานะ, ไม่จัดกลุ่ม) and up to three sort levels.
- `tasks-more` `ตัวกรองเพิ่มเติม` under `กรอง`: ประเภทงาน, วันที่, ความสำคัญ, สถานะ, Tag, ลิสต์, and the `ซ่อนงานที่เสร็จและยกเลิก` switch.
- `tasks-saved` `บันทึกตัวกรองนี้` names the filter in use; `★ <name>` applies it, `×` deletes it.
- `tasks-chips` each active filter shows as a chip under the toolbar; `×` takes it off.
- `tasks-slash` `/` focuses `ค้นหาชื่องาน` when no sheet is open.

## How to get to it (user POV)

- Bottom bar `งาน`.
- A task button on the Focus page or a project page opens the same `แก้ไขงาน` sheet.
- `กรอง` and `เรียงและจัดกลุ่ม` buttons in the toolbar under the heading; `/` on the keyboard for search.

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
  `control-omni click --role button --name ปิด --within "แก้ไขงาน"`. Every other field is driven in [Edit task sheet](./edit-task.md).
- **Proof in the note.** `control-omni note --path tasks/after-edit.md` shows
  `- [/] เขียน paper 📅 2026-10-14` followed by `    - [ ] ร่างบทนำ ➕ 2026-10-08`; `control-omni writes` lists the
  writes to the note.
- **Tick.** Run `control-omni click --role checkbox --name "ติ๊กเสร็จ ส่งรายงาน"`. The task moves under
  `heading "› เสร็จวันนี้ 1"` and the note line becomes `- [x] ส่งรายงาน #งาน ⏫ ➕ 2026-10-01 📅 2026-10-07 ✅ 2026-10-08`.

- **Sort and group.** Run `control-omni click --role button --name "เรียงและจัดกลุ่ม"`. Dialog `จัดกลุ่มและเรียงลำดับ` has radios
  `วันที่ ✓`, `โน้ต`, `ความสำคัญ`, `Tag`, `สถานะ`, `ไม่จัดกลุ่ม`, then `เรียงตาม` with `↑ น้อยไปมาก` and the sort chips
  (`ครบกำหนด`, `วันนัดทำ`, `วันเริ่ม`, `ความสำคัญ`, `วันที่สร้าง`, `สถานะ`, `โปรเจกต์`, `โน้ต`, `ชื่องาน`) and `+ เรียงต่อด้วย`.
  `control-omni click --role radio --name "ความสำคัญ" --within จัดกลุ่มและเรียงลำดับ`, then
  `control-omni click --role button --name "เสร็จ" --exact --within จัดกลุ่มและเรียงลำดับ`. The page's headings become
  `› สูงสุด 1`, `› สูง 1`, `› ปกติ 10` (before it: `› เลยกำหนด 1`, `› วันนี้ 4`). The numbers assume the **Tick** step above ran
  (`ส่งรายงาน` ⏫ is then under done); on a fresh launch the second heading is `› สูง 2`.
- **More filters and saved filters.** Run `control-omni click --role button --name กรอง --exact`, then
  `control-omni click --role button --name "ตัวกรองเพิ่มเติม" --within กรอง` (shows the groups `ประเภทงาน`, `วันที่`, `ความสำคัญ`,
  `สถานะ`, `Tag`, `ลิสต์` and the switch). `control-omni click --role button --name "สูง" --exact --within กรอง` and
  `control-omni click --role button --name "#peddose" --exact --within กรอง`: the sheet button reads `แสดง 1 งาน` and the row
  `ตัวกรองเพิ่มเติม` reads `ใช้อยู่ 2 อย่าง`. `control-omni click --role button --name "บันทึกตัวกรองนี้" --within กรอง`,
  `control-omni fill --label "ชื่อตัวกรอง" --value "peddose สูง"`, `control-omni click --role button --name "บันทึก" --exact --within กรอง`.
  The `★` chip is not shown until the sheet is closed and reopened, and `control-omni press Escape` right after saving does not
  close it (seen twice; see Gotchas). Close it with `control-omni click --role button --name แสดง --within กรอง` [not yet replayed],
  reopen with `กรอง`: `ตัวกรองที่บันทึกไว้` shows `★ peddose สูง` and `ลบตัวกรอง peddose สูง`.
  `control-omni click --role button --name "ล้างทั้งหมด" --within กรอง` empties the filters (`แสดง 12 งาน` after the Tick step, 13 without it);
  `control-omni click --role button --name "★ peddose สูง" --within กรอง` applies it again (`แสดง 1 งาน`).
- **Filter chips.** After `control-omni click --role button --name แสดง --within กรอง` the toolbar reads `กรอง 2` and shows chips
  `สูง` and `#peddose`. `control-omni click --role button --name "เอา สูง ออก"` drops one (`กรอง 1`). A status filter shows as one
  chip listing the statuses: with `ตัวกรองเพิ่มเติม` open, `control-omni click --role button --name เสร็จ --exact --within กรอง`, then `แสดง`;
  the chip reads `เอา ยังไม่เริ่ม, กำลังทำ, เสร็จ ออก`.
- **Quick filter.** `control-omni click --role button --name กรอง --exact`, `control-omni click --role button --name "วันนี้" --exact --within กรอง`,
  `control-omni click --role button --name แสดง --within กรอง`: `control-omni count --role checkbox --name "ติ๊กเสร็จ"` prints `4`, chip `วันนี้`.
- **Hide done switch.** Open `ตัวกรองเพิ่มเติม` first (`control-omni click --role button --name "ตัวกรองเพิ่มเติม" --within กรอง`; the switch
  is not there while the group is folded), then `control-omni click --role switch --name "ซ่อนงานที่เสร็จและยกเลิก" --within กรอง` flips it (on by default).
  The list does not change; the subtitle says it applies to Kanban, Matrix, Timeline and the calendar (see task-views.md).
- **Slash.** With no sheet open, `control-omni press /` then `control-omni press x`: `textbox "ค้นหาชื่องาน"` reads `x`.

## Gotchas

- Steps on one launch change each other's counts: the **Tick** step moves `ส่งรายงาน` to done, so later counts are one less.
- Suspected product issue, not established: right after `บันทึกตัวกรองนี้` > `บันทึก`, Escape leaves the filter sheet open
  (`count --role dialog` stayed 1 after two presses) and the new `★` chip appears only after closing and reopening the sheet.
- `งาน` is also the name of a tag group and a project; scope the bar button with `--within เมนูหลัก --withinRole navigation`.
- Ticking a task that has open subtasks opens the dialog `งานย่อยยังค้าง` (`ติ๊กงานย่อยด้วย`, `ติ๊กแค่งานนี้`, `ยกเลิก`)
  instead of ticking; a 🔁 task skips it.
- With `ถามเมื่อติ๊กเสร็จ` on (the default), ticking a top-level task that is not in a project, a list or a 🔁 shows a
  `status` toast `เสร็จแล้ว: <task>` with `ไว้ก่อน`, `ลบ`, `เก็บเข้าคลัง` (driven 2026-12-05 on `ทบทวนเคส`:
  `เก็บเข้าคลัง` moves the line to `Omni note Archive.md`). `ส่งรายงาน` is in project `งาน`, so it shows no toast.
- Entry points not driven here: opening the edit sheet from the Focus page or a project page (same sheet).
- Search and filters are kept on the device between visits; clear them before another recipe counts tasks.
- The edit sheet writes as each field changes; `ปิด` only closes it.
- Saved filters, filters and sorts are kept on the device (not the vault). Suspected product bug (not fixed): right after
  `บันทึกตัวกรองนี้` the `★ <name>` chip does not appear in the same sheet; it shows only when the sheet is closed and reopened.
- `วันที่` chips in the more-filters group are `สัปดาห์นี้`, `สัปดาห์หน้า`, `อนาคต`, `ไม่มีวันที่` (`วันนี้` and `เลยกำหนด` are the quick chips).
  The `ฉัน` and `Claude` chips and the `ประเภทงาน`, `ลิสต์`, `โน้ต` groups are not driven (the seed has no `#kluido` or `#claudedo` tags).
