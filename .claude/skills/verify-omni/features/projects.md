# Projects and lists

The `โปรเจกต์` page (`โปรเจกต์/ลิสต์`): every project (a tag such as `#peddose`) with its progress, next task and what is
late or waiting, stars and order, a way into Project Ygdrasil (every project as one tree), and the list notes (Bucket
list and others) where each item is a task.

## Sub-features

- `proj-list` each project card: `เสร็จ N%`, `เสร็จ x จาก y งาน`, `ถัดไป:`, late and blocked counts; `ติดดาว`; `จัดลำดับ`.
- `proj-page` one project's page: tabs (ภาพรวม, Kanban, Matrix, Timeline, ปฏิทิน), rename, stop being a project, mind map, `ต้องทำตามลำดับ` switch, ordered tasks with locks for waits, done tasks.
- `proj-ygdrasil` `Project Ygdrasil`: the tree of projects, branches (`#peddose/แอป/เว็บ`) and tasks, filters, zoom, tick from the tree.
- `proj-stray` Ygdrasil's tray `งานที่ยังไม่มีบ้าน` for tasks with no project, with a `ย้ายไปไว้ที่` picker (no recipe yet).
- `proj-lists` a list note (`Bucket list`): category chips, `เพิ่มรายการ` writes to the list note, `ดึงงานที่มีอยู่แล้วเข้ามา`, change icon, delete list; `+ สร้างรายการใหม่`.

## How to get to it (user POV)

- Bottom bar `โปรเจกต์`.
- A project tag on a task opens nothing; projects are reached from this page only.

## Driving it with control-omni

Preconditions:

- A fresh `launch`, `doctor` OK.

- **Open.** Run `control-omni click --role button --name โปรเจกต์ --exact`. Heading `โปรเจกต์/ลิสต์`; the card
  `เสร็จ 20% peddose เสร็จ 1 จาก 5 งาน ถัดไป: ส่งรายงานความก้าวหน้า ติดรองานอื่น 1`; under `รายการ` the button
  `🏔️ Bucket list ทำแล้ว 0 จาก 3 ›`.
- **A project's page.** Run `control-omni click --role button --name "peddose เสร็จ"`. Heading `peddose`; ordered list
  item 2 is `เตรียมสไลด์ประชุมทีม รอ ส่งรายงานความก้าวหน้า` with `ล็อก`; `เสร็จแล้ว 1` holds `สรุป requirement`.
  Back with `control-omni click --role button --name "‹ กลับ"`.
- **Ygdrasil.** Run `control-omni click --role button --name "Project Ygdrasil"`. Text `3 โปรเจกต์, 6 งาน, งานที่รอกัน 1 เส้น`,
  branch buttons `แอป` (`แอป 0/2`), `เว็บ`, `มือถือ`, and `#peddose 1/5`.
- **Add to a list.** `control-omni goto '#/projects'`, then `control-omni click --role button --name "Bucket list"`,
  `control-omni fill --role textbox --name เพิ่มรายการ --value "ดำน้ำสิมิลัน"`, `control-omni press Enter`.
  `control-omni note "Bucket list.md" --path projects/bucket.md` ends with `- [ ] ดำน้ำสิมิลัน #bucketlist ➕ 2026-10-08`,
  and `Omni note.md` does not get it.
- **Proof.** `snapshot --scope main --path projects/<step>.aria.txt` after each step.

## Gotchas

- A list counts tasks tagged with its tag from any note too (`จองตั๋วไปเชียงใหม่` lives in `Omni note.md` but shows in
  Bucket list as `เที่ยว, Omni note`); count 3 is 2 from the list note plus 1 tagged.
- Stars and order are kept on the device and copied into `omni-settings.json` in the vault a moment later; after
  starring, read that note too (`control-omni note omni-settings.json`).
- `ตั้งค่า` on this page only opens the Settings page (narrow screens); it is not a project setting.
