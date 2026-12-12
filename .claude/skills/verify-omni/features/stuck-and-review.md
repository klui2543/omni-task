# Stuck log and review round

Two ways the owner says why work is not moving, both written as dated `ค้าง` lines under the task in `Omni note.md`.
On the Focus page a late or long-open task has a line `ติดอะไร: <task>` and a small bar chart `ความเป็นไปของ <task>`
that open a sheet with the task's path (what happened, day by day) and a box for today's reason. The card
`⟳ N งานไม่มีเดดไลน์ถึงรอบทบทวน` walks through tasks with no deadline one at a time: do it this Saturday, invest in the
future, park it, keep it or drop it. The sheet `บันทึกงานค้าง` shows every task that has notes.

## Sub-features

- `stuck-row` a late or open-long task on Focus shows `ติดอะไร: <task>` (`เลย 1 วัน, ยังไม่ได้จด`) and the bars button.
- `stuck-sheet` the sheet titled with the task: its path, `textbox "ตอนนี้ติดอะไร"`, reason chips, `ยกเลิก` and `บันทึก`.
- `stuck-chips` `รอคนอื่น`, `ไม่รู้จะเริ่มยังไง`, `งานใหญ่เกิน`, `ไม่มีเวลา`, `ไม่มีแรง`, `เป็นงานยาวอยู่แล้ว` start the reason.
- `stuck-write` `บันทึก` adds `    - ค้าง <date> <reason>` under the task line; the row then says `ขยับล่าสุดวันนี้`.
- `review-card` the `⟳` card on Focus counts the tasks due for review and opens the round.
- `review-why` in the round, an optional `ตอนนี้ติดอะไร` box and chips, written first with whichever choice comes next.
- `review-this-week` `ทำเสาร์นี้` sets the task's start date (⏳) to the coming Saturday.
- `review-future` `ลงทุนอนาคต` tags the task `#อนาคต` (not offered for a task already in it).
- `review-park` `พักไว้ก่อน` tags the task `#สักวัน` (not offered for a task already parked).
- `review-keep` `เก็บไว้แบบเดิม` writes nothing to the note; the task leaves the queue until its next review.
- `review-drop` `ทิ้ง` marks the task cancelled `[-]`; the line stays in the file.
- `review-done` `ทบทวนครบแล้ว` with how many were handled; `พอก่อน` stops early.
- `stuck-log` `บันทึกงานค้าง` lists every task with notes, newest explained first; tapping one opens its edit sheet.

## How to get to it (user POV)

- Focus page: `ติดอะไร: <task>` or `ความเป็นไปของ <task>` on a task under `ค้างอยู่`.
- Focus page: the `⟳ N งานไม่มีเดดไลน์ถึงรอบทบทวน` card, then `บันทึกงานค้าง` inside the round (at any task and at the end).
- A task's edit sheet has a `ความเป็นไป` block (with `+ จด` and `ทุกงาน`); see tasks.md for that sheet.

## Driving it with control-omni

Preconditions:

- A fresh `launch` (seed `default`, clock 8 Oct 2026 09:20), `doctor` OK, `control-omni snapshot --scope main` on Focus.
  The steps run in this order. Dialogs: `control-omni snapshot --scope '[role=dialog]'`.

- **Open the stuck sheet from the bars.** Run `control-omni click --role button --name "ความเป็นไปของ ส่งรายงาน"`.
  Dialog `ส่งรายงาน` has the list `ความเป็นไปของงาน` with `1 ต.ค. เริ่มงาน`, then `วันนี้` with
  `textbox "ตอนนี้ติดอะไร"`, the group `เหตุผลที่ใช้บ่อย`, and `บันทึก` disabled until something is typed.
- **Chip, then your own words.** Run `control-omni click --role button --name "รอคนอื่น" --exact --within ส่งรายงาน`: the
  box reads `รอคนอื่น` and the chip is `[pressed]`. Run
  `control-omni fill --role textbox --name "ตอนนี้ติดอะไร" --value "รอข้อมูลจากหัวหน้า"` (this replaces the box) and
  `control-omni click --role button --name บันทึก --within ส่งรายงาน`. After a second `control-omni note` has, under the
  task, `    - ค้าง 2026-10-08 รอข้อมูลจากหัวหน้า`.
- **A second note, words first then chip.** Run `control-omni click --role button --name "ติดอะไร: ส่งรายงาน"`: the path
  now has `วันนี้ รอข้อมูลจากหัวหน้า` above the box. Run
  `control-omni fill --role textbox --name "ตอนนี้ติดอะไร" --value "ขอเลื่อนส่ง"`, then
  `control-omni click --role button --name "ไม่มีเวลา" --exact --within ส่งรายงาน`: the box reads
  `ไม่มีเวลา: ขอเลื่อนส่ง`. Run `control-omni click --role button --name บันทึก --within ส่งรายงาน`. The note now has
  both lines under `ส่งรายงาน`, the second as `    - ค้าง 2026-10-08 ไม่มีเวลา: ขอเลื่อนส่ง`, and the Focus row
  reads `เลย 1 วัน, ขยับล่าสุดวันนี้, งาน`.
- **Open the round.** Run `control-omni click --role button --name "งานไม่มีเดดไลน์ถึงรอบทบทวน"`. Dialog
  `ทบทวนงาน (เหลือ 4)` shows the first task as button `ทำหน้าเว็บ`, `ติดอะไรอยู่ (ไม่ใส่ก็ได้)`, the box and chips, then
  `ยังอยากทำไหม` with `ทำเสาร์นี้`, `ลงทุนอนาคต`, `พักไว้ก่อน`, `เก็บไว้แบบเดิม`, `ทิ้ง`, the line
  `ทิ้ง = ทำเครื่องหมายยกเลิก [-] บรรทัดยังอยู่ในไฟล์`, `บันทึกงานค้าง` and `พอก่อน`.
- **Do it this Saturday, with a reason.** Run `control-omni fill --role textbox --name "ตอนนี้ติดอะไร" --value "รอแบบจากพี่เอ"`
  and `control-omni click --role button --name ทำเสาร์นี้ --within ทบทวนงาน`. The title becomes `ทบทวนงาน (เหลือ 3)` with
  `ทำหน้าคำนวณ` next, the box empty. `control-omni note` has `- [ ] ทำหน้าเว็บ #peddose/แอป/เว็บ ⏳ 2026-10-10` with
  `    - ค้าง 2026-10-08 รอแบบจากพี่เอ` under it.
- **Invest in the future.** Run `control-omni click --role button --name ลงทุนอนาคต --within ทบทวนงาน`. `เหลือ 2`, next
  `จองตั๋วไปเชียงใหม่`; the note has `- [ ] ทำหน้าคำนวณ #peddose/แอป/มือถือ #อนาคต`.
- **Park it.** Run `control-omni click --role button --name พักไว้ก่อน --within ทบทวนงาน`. `เหลือ 1`, next `อ่าน Deep Work`;
  the note has `- [ ] จองตั๋วไปเชียงใหม่ #bucketlist #เที่ยว #สักวัน`.
- **Keep as it is.** The last task, `อ่าน Deep Work`, is already `ลงทุนอนาคต` (the caption reads `ลงทุนอนาคต, สร้างมา 21 วัน`)
  so that choice is not offered. Run `control-omni click --role button --name เก็บไว้แบบเดิม --within ทบทวนงาน`. The dialog
  becomes `ทบทวนครบแล้ว`: `จัดการไป 4 งาน งานที่เหลือจะกลับมาเมื่อถึงรอบ`. The note line stays
  `- [ ] อ่าน Deep Work #อนาคต ➕ 2026-09-17`.
- **The stuck log.** Run `control-omni click --role button --name บันทึกงานค้าง --within "ทบทวนครบแล้ว"`. Sheet
  `บันทึกงานค้าง` has `ส่งรายงาน เปิดมา 7 วัน` with both notes and `ทำหน้าเว็บ` with `รอแบบจากพี่เอ`. Run
  `control-omni click --role button --name "ทำหน้าเว็บ ความเป็นไปของงาน"`: the edit sheet `แก้ไขงาน` opens on
  `ทำหน้าเว็บ` with `region "ความเป็นไป"` showing the same note.
- **Drop (a different launch).** From a fresh `launch`, run `control-omni click --role button --name "งานไม่มีเดดไลน์ถึงรอบทบทวน"`
  and `control-omni click --role button --name ทิ้ง --exact --within ทบทวนงาน`. `control-omni note` has
  `- [-] ทำหน้าเว็บ #peddose/แอป/เว็บ`; the title is `ทบทวนงาน (เหลือ 3)`. `control-omni click --role button --name พอก่อน --within ทบทวนงาน`
  closes the round and the card now says `3 งานไม่มีเดดไลน์ถึงรอบทบทวน`.
- **Proof.** `control-omni screenshot --path stuck-and-review/after.png`. Evidence from the driving run is in
  `/tmp/verify-omni/evidence/b-3/focus/` (phone).

## Gotchas

- `ติดอะไร: ...` and the bars button exist only for a task the app counts as late or open long; `ทบทวนเคส`,
  due today, has neither. Both open the same sheet.
- A chip pressed after words keeps the words (`ไม่มีเวลา: ขอเลื่อนส่ง`); `fill` after a chip replaces the whole box.
- `ทำเสาร์นี้` writes the coming Saturday's date as the ⏳ start date, not a 📅 deadline. With the clock on Thu 8 Oct it is 2026-10-10.
- `เก็บไว้แบบเดิม` and a `ทิ้ง`'s review mark are kept in the browser; only the line change (and a typed reason) reaches the note.
- The tasks in the round come in the seed's order; changing the seed or the clock changes them and the counts.
- Not driven: `พอก่อน` midway on the first launch (driven on the drop launch), the `StuckDeck` weekly line (`จดครบแล้ว`,
  `ข้าม`) because no Focus entry point showed it in the default seed, the edit sheet's `+ จด` and `ทุกงาน` (tasks.md), and the
  bars' colours (`aria-hidden`, not readable by name; `screenshot` shows them).
