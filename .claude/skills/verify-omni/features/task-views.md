# Task views

The tabs at the top of the `งาน` page show the same tasks other ways: `Kanban` (columns by status, a › button moves a
card on), `Matrix` (urgent and important quadrants), `Timeline` (projects as rows over 7 days, with wait lines), and
`ปฏิทิน` (month, 7, 3 and 1 day calendars that also show Google Calendar events once allowed).

## Sub-features

- `views-kanban` columns ยังไม่เริ่ม, กำลังทำ, ... ; `ย้ายไป กำลังทำ` writes the status to the note.
- `views-matrix` four quadrants (ด่วนและสำคัญ ...); arrows move a task between important and not by changing its
  priority only; a move across the urgent line is refused with a notice (urgency comes from the date).
- `views-timeline` rows per project, zoom (`ย่อ ดูภาพกว้าง`, `ขยาย ดูรายวัน`), `วันนี้`, `ย้อน 7 วัน`, `ถัดไป 7 วัน`, who's tasks (ทั้งหมด, ฉัน, Claude, ค้างนาน).
- `views-calendar` month grid with day buttons (`พฤหัสบดี 8 ตุลาคม`), and 7 วัน, 3 วัน, วัน tabs.

## How to get to it (user POV)

- Bottom bar `งาน`, then the tab in `tablist "มุมมอง"`.
- A project page has the same tabs in `tablist "มุมมองของโปรเจกต์"` (named `ชนิดมุมมอง` once a view is open), limited to
  that project.
- Kanban's per-column `เพิ่มงานใน <status>` opens quick add for that status.

## Driving it with control-omni

Preconditions:

- A fresh `launch`, `doctor` OK, on the `งาน` page (`control-omni goto '#/tasks'`).

- **Kanban move.** Run `control-omni click --role tab --name Kanban`. `region "ยังไม่เริ่ม"` starts with the card
  `ส่งรายงาน`. Run `control-omni click --role button --name "ย้ายไป กำลังทำ" --nth 0`. The note line becomes
  `- [/] ส่งรายงาน #งาน ⏫ ➕ 2026-10-01 📅 2026-10-07` (`control-omni note --path views/kanban.md`).
- **Matrix.** Run `control-omni click --role tab --name Matrix`. `region "ด่วนและสำคัญ"` lists `ส่งรายงาน 7 ต.ค.` and
  `ทบทวนเคส วันนี้`; `region "ไม่ด่วนแต่สำคัญ"` is empty.
- **Timeline.** Run `control-omni click --role tab --name Timeline`. Text `7 ถึง 13 ต.ค. เห็น 7 วัน`, a row for
  `peddose` with `ส่งรายงานความก้าวหน้า 9 ต.ค.` and `เตรียมสไลด์ประชุมทีม รอ: ส่งรายงานความก้าวหน้า`. Run
  `control-omni click --role button --name "ถัดไป 7 วัน"`; the range text moves on 7 days.
- **Calendar.** Run `control-omni click --role tab --name ปฏิทิน`. `region "ปฏิทินเดือน"` reads `ตุลาคม 2026` with
  day buttons. With the calendar allowed (`launch --calendar`, or `อนุญาต` on this page) the 8th shows `เวรเช้า OPD`.
- **Proof.** `control-omni snapshot --scope main --path views/<tab>.aria.txt` and `screenshot --path views/<tab>.png`
  per tab.

## Gotchas

- The `ปฏิทิน` tab has its own inner tabs (`เดือน`, `7 วัน`, `3 วัน`, `วัน`) with the same role; name them exactly.
- The chosen view is kept on the device; the next visit to `งาน` opens on it. Click `รายการ` to go back.
- Entry points not driven here: the same tabs on a project page, and Kanban's `เพิ่มงานใน <status>`.
- Inside a view the search box is `ค้นหาชื่องานในมุมมอง`, not `ค้นหาชื่องาน`.
- `ย้ายไป กำลังทำ` repeats on every card; use `--nth` and check which card moved in the note, not on screen.
