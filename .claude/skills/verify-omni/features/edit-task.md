# Edit task sheet

Tapping a task anywhere (the list, the Focus page, a project page) opens `แก้ไขงาน`: the task's title with its tick, a
description, four statuses, seven field chips (`ครบกำหนด`, `นัดทำ`, `เตือน`, `วนซ้ำ`, `ความสำคัญ`, `ประเภท`, `Tag`),
subtasks, and four folds (`ทำไมยังค้าง`, `โน้ตที่เกี่ยวข้อง`, `รูปแนบ`, `รายละเอียดอื่น`). Each change is written to the
note at once, to that task's line only. The sheet is a pane beside the list on wide screens and a bottom sheet on narrow ones.

## Sub-features

- `edit-desc` `แตะเพื่อเขียนรายละเอียด` writes a plain `    - <text>` line under the task; `บันทึก` / `ยกเลิก`.
- `edit-status` the radios `ยังไม่เริ่ม`, `กำลังทำ`, `เสร็จ`, `ยกเลิก` write `[ ]`, `[/]`, `[x]`, `[-]`.
- `edit-due` `ครบกำหนด`: quick dates, a date box, `ไม่มี`; writes `📅`.
- `edit-sched` `นัดทำ`: same picker; writes `⏳`.
- `edit-remind` `เตือน`: `วันครบกำหนด` / `วันนัดทำ`, times `08:00 12:00 17:30 20:00`, `เลือกเวลาเตือน`, `ไม่เตือน`; writes `#remind-at-due ⏰ HH:mm` (or `#remind-at-scheduled 🎯`).
- `edit-repeat` `วนซ้ำ`: `ทุกวัน`, `ทุกวันทำงาน`, `ทุกสัปดาห์`, `ทุก 2 สัปดาห์`, `ทุกเดือน`, `ทุกปี`, `แบบอื่น` (a Tasks rule, `นับจากวันที่ทำเสร็จ`), `ไม่วนซ้ำ`; writes `🔁`.
- `edit-priority` `ความสำคัญ`: `สูงสุด สูง กลาง ปกติ ต่ำ ต่ำสุด`; writes `🔺 ⏫ 🔼 (none) 🔽 ⏬`.
- `edit-kind` `ประเภท`: `ปกติ`, `มีคนรอ` (asks who, writes `#รอ/<name>`), `ลงทุนอนาคต` (`#อนาคต`), `พักไว้ก่อน` (`#สักวัน`), the owner's own kinds, and `จัดการประเภท`.
- `edit-kind-manage` the `ประเภทงาน` dialog: add a kind (name plus emoji, gives `#<name>`), `ซ่อน`/`แสดง` a built-in one, `ลบ` an own one.
- `edit-tag` `Tag`: type a new tag or tap one already in the vault; `×` removes one.
- `edit-subtask` `เพิ่มงานย่อย` adds an indented `- [ ]` line (dates and `#tag` in the text are read); tick a subtask in the sheet.
- `edit-parent-tick` ticking a parent that has open subtasks asks `งานย่อยยังค้าง`.
- `edit-stuck` fold `ทำไมยังค้าง` > `+ จดว่าติดอะไร` writes `    - ค้าง <date> <reason>`.
- `edit-notes` fold `โน้ตที่เกี่ยวข้อง` > `+ ลิงก์โน้ต` searches the vault's notes and writes `    - [[<note>]]`; `×` unlinks.
- `edit-images` fold `รูปแนบ` > `แนบรูป` saves a WebP in `Attachments` and writes `    - ![[Omni-<time>.webp]]`; view and `ลบรูป`.
- `edit-more` fold `รายละเอียดอื่น`: `วันเริ่ม` (`🛫`), the created date, project and what the task waits on (read only).
- `edit-delete` `ลบงาน` asks `ลบงานนี้?` (names the number of subtasks that go too).
- `edit-archive-toast` ticking a top-level task outside a project, list or 🔁 shows `เสร็จแล้ว: <task>` with `ไว้ก่อน`, `ลบ`, `เก็บเข้าคลัง`; a done task's sheet also has `เก็บเข้าคลัง`.

## How to get to it (user POV)

- Tap a task title on the `งาน` page (any grouping, or under `เสร็จวันนี้`).
- Tap a task on the Focus page or inside a project page (same sheet).
- Tap a subtask or the `‹ <parent>` link inside the sheet to move to that task.
- The tick toast appears after ticking from any of these.

## Driving it with control-omni

Preconditions:

- A fresh `launch`, `doctor` OK, `control-omni goto '#/tasks'`. The sheet's accessible scope is
  `snapshot --scope '[aria-label="แก้ไขงาน"]'`; dialogs opened over it are `--scope '[aria-modal=true]'`.
  Below, `W` means `--within แก้ไขงาน`. Read the note after each step with `control-omni note` (task `เขียน paper`, line 16).
- Open the task: `control-omni click --role button --name "เขียน paper"`. The sheet shows `Omni note.md บรรทัด 16`.

- **Description.** `control-omni click --role button --name "แตะเพื่อเขียนรายละเอียด" $W`, then
  `control-omni fill --role textbox --name "รายละเอียด" --value "ร่างบทนำ" $W`, then
  `control-omni click --role button --name บันทึก --exact $W`. The note gets `    - ร่างบทนำ` under the task.
- **Status.** `control-omni click --role radio --name "กำลังทำ" $W`. Line starts `- [/] เขียน paper`.
- **Due.** `control-omni click --role button --name "ครบกำหนด" $W` opens a panel with `เลือกวันครบกำหนด` and `ไม่มี`; then
  `control-omni click --role button --name "พรุ่งนี้" --exact $W`. `📅 2026-10-14` becomes `📅 2026-10-09`.
- **Reminder.** `control-omni click --role button --name "เตือน" --exact $W`, then
  `control-omni click --role button --name "08:00" --exact $W`. Line gains `#remind-at-due ⏰ 08:00`.
- **Scheduled.** `control-omni click --role radio --name "วันนัดทำ" $W`, then
  `control-omni click --role button --name "นัดทำ" --exact $W` and `control-omni click --role button --name "วันนี้" --exact $W`.
  Line gains `⏳ 2026-10-08`; the reminder token stays `#remind-at-due`.
- **Repeat.** `control-omni click --role button --name "วนซ้ำ" --exact $W`, then `control-omni click --role button --name "ทุกสัปดาห์" --exact $W`:
  `🔁 every week`. Then `control-omni click --role button --name "แบบอื่น" $W`,
  `control-omni fill --label "กฎวนซ้ำ" --value "every 3 days"` (the panel reads `ทุก 3 วัน`) and
  `control-omni click --role button --name บันทึก --exact $W`: `🔁 every 3 days`.
- **Priority.** `control-omni click --role button --name "ความสำคัญ" --exact $W`, then
  `control-omni click --role button --name "สูง" --exact $W`. Line gains `⏫`.
- **Kind: waiting.** `control-omni click --role button --name "ประเภท" --exact $W`,
  `control-omni click --role button --name "มีคนรอ" $W`, `control-omni fill --label "ใครรองานนี้" --value "พี่บี"`,
  `control-omni click --role button --name "ตั้งเป็นมีคนรอ" $W`. Line gains `#รอ/พี่บี`.
- **Kind: built-in.** `control-omni click --role button --name "ลงทุนอนาคต" $W`: `#รอ/พี่บี` is replaced by `#อนาคต`.
- **Kind: your own.** `control-omni click --role button --name "จัดการประเภท" $W`,
  `control-omni fill --label "ชื่อประเภทใหม่" --value "อ่านเล่น"`, `control-omni fill --label "อีโมจิของประเภท" --value "📚"`,
  `control-omni click --role button --name "เพิ่ม" --exact --within "ประเภทงาน"` (the dialog lists `📚 อ่านเล่น #อ่านเล่น` and
  `จะติดแท็ก #อ่านเล่น` showed while typing), `control-omni click --role button --name "เสร็จ" --exact --within "ประเภทงาน"`,
  then `control-omni click --role button --name "📚 อ่านเล่น" $W`. Line shows `#อ่านเล่น` instead of `#อนาคต`.
- **Tag.** `control-omni click --role button --name "Tag" --exact $W`, `control-omni fill --label "Tag ใหม่" --value "งานวิจัย"`,
  `control-omni click --role button --name "เพิ่ม" --exact $W`: `#อ่านเล่น #งานวิจัย`. Tap a suggestion
  (`control-omni click --role button --name "#เที่ยว" --exact $W`) to add an existing tag; remove with
  `control-omni click --role button --name "เอา #งานวิจัย ออก" $W`.
- **Subtasks.** `control-omni fill --role textbox --name "เพิ่มงานย่อย" --value "ทบทวนวรรณกรรม พรุ่งนี้ #วิจัย" $W` then
  `control-omni press Enter`, and again with `เขียนสรุป`. Under the task: `    - [ ] ทบทวนวรรณกรรม #วิจัย ➕ 2026-10-08 📅 2026-10-09`
  and `    - [ ] เขียนสรุป ➕ 2026-10-08`. Tick one: `control-omni click --role checkbox --name "ติ๊กเสร็จ เขียนสรุป" $W` gives
  `    - [x] เขียนสรุป ➕ 2026-10-08 ✅ 2026-10-08`; the header reads `งานย่อย 1/2`.
- **Delete confirm (cancel).** `control-omni click --role button --name "ลบงาน" $W` shows alertdialog `ลบงานนี้?` with
  `ลบงานนี้ พร้อมงานย่อย 2 งาน?`. `control-omni click --role button --name "ยกเลิก" --withinRole alertdialog` closes it; the note is unchanged.
- **Why still open.** `control-omni click --role button --name "ทำไมยังค้าง" $W`, then
  `control-omni click --role button --name "จดว่าติดอะไร" $W` opens dialog `เขียน paper` with `ตอนนี้ติดอะไร`; chips such as `รอคนอื่น`
  fill the box. `control-omni fill --label "ตอนนี้ติดอะไร" --value "รอรูปจากพี่เอ"`, then
  `control-omni click --role button --name "บันทึก" --exact --within "เขียน paper"`. The note gets `    - ค้าง 2026-10-08 รอรูปจากพี่เอ`.
- **Related notes.** `control-omni click --role button --name "โน้ตที่เกี่ยวข้อง" $W`,
  `control-omni click --role button --name "ลิงก์โน้ต" $W` (group `เลือกโน้ต` lists `Bucket list`, `Omni note`, `โปรไฟล์`),
  `control-omni fill --label "ค้นหาโน้ต" --value "Bucket"`, `control-omni click --role button --name "Bucket list" $W`.
  The note gets `    - [[Bucket list]]` and the fold reads `1 โน้ต`. Unlink: `control-omni click --role button --name "เอาลิงก์ Bucket list ออก" $W`; the line goes.
- **Image.** `control-omni click --role button --name "รูปแนบ" $W`, then `control-omni upload --label "แนบรูป" --file /tmp/c-pic.png`
  (any small PNG). The picture is named from the page clock at upload, `Omni-YYYY-MM-DD-HHMMSS.webp` (for example
  `Omni-2026-10-08-092100.webp` a minute after a 09:20 launch), so read the name first: `control-omni notes | grep Attachments`
  lists `📁 Folder/หลังบ้าน/Attachments/Omni-...webp`, the note gets `    - ![[<that name>]]`, and the fold shows `ดูรูป <that name>`.
  Open it (`control-omni click --role button --name "ดูรูป" $W`): dialog `รูป <that name>` shows the image; delete with
  `control-omni click --role button --name "ลบรูป" --within "รูป <that name>"` then
  `control-omni click --role button --name "ลบ" --exact --within "รูป <that name>"`: the line goes and the file leaves `notes`.
- **More details.** `control-omni click --role button --name "รายละเอียดอื่น" $W`,
  `control-omni fill --label "วันเริ่ม" --value 2026-10-08`: line gains `🛫 2026-10-08`. The rows `วันที่สร้าง`, `โปรเจกต์`, `ต้องรอ` are read only.
- **Close.** `control-omni click --role button --name ปิด --within "แก้ไขงาน"`.
- **Parent tick with open subtasks.** Open `สไลด์ประชุม` (`control-omni click --role button --name "สไลด์ประชุม"`), then
  `control-omni click --role checkbox --name "ติ๊กเสร็จ สไลด์ประชุม" --within "แก้ไขงาน"`. Dialog `งานย่อยยังค้าง` ("งานย่อยของ "สไลด์ประชุม" ยังค้างอยู่").
  `control-omni click --role button --name "ยกเลิก" --within "งานย่อยยังค้าง"` leaves the note as it was. Repeat the tick and choose
  `control-omni click --role button --name "ติ๊กงานย่อยด้วย" --within "งานย่อยยังค้าง"`: parent and `ซ้อม` both get `✅ 2026-10-08`
  (`ติ๊กแค่งานนี้` ticks only the parent). A status toast follows (next steps).
- **Toast: ไว้ก่อน.** `control-omni click --role button --name "ไว้ก่อน"` closes it; the task stays in the note as `[x]`.
- **Toast: เก็บเข้าคลัง.** Close the sheet, `control-omni click --role checkbox --name "ติ๊กเสร็จ ทบทวนเคส"`; toast
  `เสร็จแล้ว: ทบทวนเคส ถ้าไม่เลือก จะย้ายเข้าคลังเองหลัง 7 วัน`. `control-omni click --role button --name "เก็บเข้าคลัง" --withinRole status`:
  toast `ย้าย "ทบทวนเคส" เข้าคลังแล้ว` with `เลิกทำ`. `control-omni note` no longer has it and
  `control-omni note "Omni note Archive.md"` has `## 2026-10` then `- [x] ทบทวนเคส 🔺 ➕ 2026-10-01 📅 2026-10-08 ✅ 2026-10-08`.
- **Toast: ลบ.** `control-omni click --role checkbox --name "ติ๊กเสร็จ โทรหาแม่"`, then
  `control-omni click --role button --name "ลบ" --exact --withinRole status`: toast `ลบ "โทรหาแม่" แล้ว`; the line is gone from the note.
- **Delete (confirm).** `control-omni click --role button --name "ทำหน้าเว็บ"`, `control-omni click --role button --name "ลบงาน" --within "แก้ไขงาน"`,
  `control-omni click --role button --name "ลบ" --exact --withinRole alertdialog`: toast `ลบ "ทำหน้าเว็บ" แล้ว`; the line is gone.
- **Archive from the sheet.** A task in a project shows no toast: `control-omni click --role checkbox --name "ติ๊กเสร็จ ส่งรายงาน" --exact`, expand
  `› เสร็จวันนี้` (`control-omni click --role button --name "› เสร็จวันนี้"`), open `ส่งรายงาน ครบ 7 ต.ค.` (`control-omni click --role button --name "ส่งรายงาน ครบ 7 ต.ค."`), then
  `control-omni click --role button --name "เก็บเข้าคลัง" --within "แก้ไขงาน"`: toast `ย้าย "ส่งรายงาน" เข้าคลังแล้ว`, and the line is at the end of `Omni note Archive.md`.

## Gotchas

- Once, after the parent-tick and `ไว้ก่อน` steps on the same launch, ticking `ทบทวนเคส` wrote `[x]` but showed no toast, so
  `เก็บเข้าคลัง` was not offered; it did not happen again on fresh launches. If the toast is missing, start a fresh launch.
- `--within "<name>"` only finds a role `dialog`. The delete confirm is an `alertdialog` and the tick toast is `status`, so use
  `--withinRole alertdialog` / `--withinRole status` (a `--within "ลบงานนี้?"` times out).
- `ปิด`, `ยกเลิก`, `ลบ`, `เพิ่ม`, `บันทึก` repeat across dialogs; scope each one.
- The description is written as a plain bullet (`    - text`), not a checkbox; the stuck note, link and image lines are plain bullets too.
- Ticking a 🔁 task (including `เขียน paper` after the repeat step) skips `งานย่อยยังค้าง`; use `สไลด์ประชุม` for that dialog.
- The `ประเภทงาน` choices (a kind you made) live on the device, not in the vault; the tag it writes is in the note.
- Image proof limit: `control-omni note` prints nothing for the .webp (the stand-in keeps bytes, not text), so the file is proved by its
  name `Omni-<time>.webp` in `notes`, the `![[...]]` line, and the image showing in the viewer, not by reading its bytes. A PNG 16x16 in,
  the app saves under the name above; whether the bytes are real WebP is not proved here; `control-omni note '<image name>'` prints the file's kind (`WebP`) and size.
  The `ขนาดรูป` choice (`ย่อ`/`เต็ม`) only appears for a picture over 2048 px or 1 MB: not driven.
- The sheet does not turn a tapped description into a note unless over 280 characters or 6 lines (`ย้ายไปโน้ตแยก`): not driven.
- `ลากเพื่อเรียง` (dragging subtasks to reorder) and `ต้องรอ` (⛔) rows: not driven here (see projects.md for the wait chain).
- The stuck-log dialog (`ดูทุกงาน`) and the review queue: not driven.
