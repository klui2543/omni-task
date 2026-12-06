# Task views

The tabs at the top of the `งาน` page show the same tasks other ways: `Kanban` (columns by status, a › button moves a
card on, a card can be dragged), `Matrix` (urgent and important quadrants), `Timeline` (projects as rows over 5 to 21
days, with wait lines) and `ปฏิทิน` (month, 7, 3 and 1 day calendars that also show Google Calendar events once allowed).
A project page has the same tabs, limited to that project's tasks.

## Sub-features

- `views-kanban` columns ยังไม่เริ่ม, กำลังทำ, เสร็จ; `ย้ายไป กำลังทำ` (›) and `ย้ายไป ยังไม่เริ่ม` (‹) write the status to the note.
- `views-kanban-fold` `พับ <status>` folds a column to a strip (remembered on the device); the strip has `เพิ่มงานใน <status>`.
- `views-kanban-drag` dragging a card to another column changes its status (a finger needs a hold first).
- `views-matrix` four quadrants (ด่วนและสำคัญ ...); the arrows move a task between important and not by changing its
  priority only; a drag across the urgent line is refused with a notice (urgency comes from the date).
- `views-matrix-rule` the `ด่วน = ...` button opens a menu (ภายใน 2 วัน, ภายใน 3 วัน, ภายในสัปดาห์นี้) that decides what counts as urgent.
- `views-timeline` rows per project, a bar per task, a dashed bar with `รอ:` for a task waiting on another.
- `views-timeline-nav` zoom (`ย่อ ดูภาพกว้าง`, `ขยาย ดูรายวัน`), `วันนี้`, `ย้อน N วัน`, `ถัดไป N วัน`.
- `views-timeline-who` the `งานของใคร` chips: ทั้งหมด, ฉัน, Claude, ค้างนาน, นัดหมาย.
- `views-timeline-pick` a bar opens a panel `งานที่เลือก <title>` with its due day, who is waiting on it, and `เปิดงาน`.
- `views-calendar` month grid with day buttons (`พฤหัสบดี 8 ตุลาคม`) and `งานของวันที่เลือก` listing that day's tasks and events.
- `views-calendar-span` the inner tabs `เดือน`, `7 วัน`, `3 วัน`, `วัน` with previous, next and `วันนี้`.
- `views-calendar-events` Google Calendar events (links to the event) after `อนุญาต` or `launch --calendar`.
- `views-search` the box `ค้นหาชื่องานในมุมมอง` filters whatever the view shows.
- `views-project` the same tabs on a project page.

## How to get to it (user POV)

- Bottom bar `งาน`, then the tab in `tablist "มุมมอง"`.
- A project page (`โปรเจกต์`, then the project) has the same tabs in `tablist "มุมมองของโปรเจกต์"` (named
  `ชนิดมุมมอง` once a view is open; `ภาพรวม` goes back to the project overview), limited to that project.
- Kanban's per-column `เพิ่มงานใน <status>` (on a folded column) opens quick add for that status.
- `อนุญาต` (the Google Calendar banner on Timeline and ปฏิทิน) turns events on.

## Driving it with control-omni

Preconditions:

- `control-omni launch --seed D-views` (iPad width, clock Thu 8 Oct 2026 09:20), `doctor` OK, on the `งาน` page
  (`control-omni goto '#/tasks'`). `D-views` is the default vault plus two tasks at the end of `Omni note.md`
  (`ให้ Claude สรุปบทความ #claudedo 📅 2026-10-09`, `ส่งสรุปผลวันอาทิตย์ ⏫ 📅 2026-10-11`); the calendar is not allowed yet.
- Run the steps in order; later steps expect what earlier ones wrote.

- **Kanban move.** Run `control-omni click --role tab --name Kanban`. `region "ยังไม่เริ่ม"` starts with the card
  `ส่งรายงาน`. Run `control-omni click --role button --name "ย้ายไป กำลังทำ" --nth 0`. The note line becomes
  `- [/] ส่งรายงาน #งาน ⏫ ➕ 2026-10-01 📅 2026-10-07` (`control-omni note --path views/kanban.md`). Run
  `control-omni click --role button --name "ย้ายไป ยังไม่เริ่ม" --nth 0`; the line is `- [ ] ส่งรายงาน ...` again and
  `region "กำลังทำ"` holds only `สไลด์ประชุม`.
- **Kanban fold.** Run `control-omni click --role button --name "พับ กำลังทำ"`. `region "กำลังทำ"` is gone;
  `button "เพิ่มงานใน กำลังทำ"` and `button "กำลังทำ (พับอยู่ แตะเพื่อแสดง)"` appear.
- **Kanban column add.** Run `control-omni click --role button --name "เพิ่มงานใน กำลังทำ"`; `control-omni see --text "เริ่มที่สถานะ กำลังทำ"`
  passes. Run `control-omni fill --role textbox --name "งานใหม่" --value "ซื้อนมถั่ว พรุ่งนี้"` and
  `control-omni click --role button --name เพิ่ม --exact --within เพิ่มงาน`. The note ends with
  `- [/] ซื้อนมถั่ว ➕ 2026-10-08 📅 2026-10-09`. Run `control-omni click --role button --name "กำลังทำ (พับอยู่"`; the column
  is back with 2 cards, including `ซื้อนมถั่ว`.
- **Fold is remembered.** Run `control-omni click --role button --name "พับ ยังไม่เริ่ม"` then `control-omni reload`. The
  strip `ยังไม่เริ่ม (พับอยู่ แตะเพื่อแสดง)` is still there. Run
  `control-omni click --role button --name "ยังไม่เริ่ม (พับอยู่"` to open it. The finished column has no `เพิ่มงานใน`.
- **Kanban drag.** Run `control-omni drag --text "ทบทวนเคส" --to-role region --to-name "กำลังทำ"`. The note line is
  `- [/] ทบทวนเคส 🔺 ➕ 2026-10-01 📅 2026-10-08`. Then `control-omni reload`; `region "กำลังทำ"` lists the card.
  (Dragging by `--role article --name <title>` does not work: a card has no accessible name; use `--text`.)
- **Search in a view.** Run `control-omni fill --label "ค้นหาชื่องานในมุมมอง" --value "สไลด์"`. Only `เตรียมสไลด์ประชุมทีม`
  (ยังไม่เริ่ม) and `สไลด์ประชุม` (กำลังทำ) stay. `control-omni click --role button --name "ล้างคำค้น"` brings the rest back.
  The text stays when the tab changes, so clear it before the next step.
- **Matrix.** Run `control-omni click --role tab --name Matrix`. `region "ด่วนและสำคัญ"` lists `ส่งรายงาน 7 ต.ค.`,
  `ทบทวนเคส วันนี้`, `ส่งรายงานความก้าวหน้า 9 ต.ค.` and `ส่งสรุปผลวันอาทิตย์ 11 ต.ค.`; `region "ไม่ด่วนแต่สำคัญ"` is empty;
  the button reads `ด่วน = ภายในสัปดาห์นี้`.
- **Matrix rule menu.** Run `control-omni click --role button --name "ด่วน = ภายในสัปดาห์นี้"`; the menu has
  `menuitemradio` `ด่วน = ภายใน 2 วัน`, `... 3 วัน` and `... ภายในสัปดาห์นี้` (checked). Run
  `control-omni click --role menuitemradio --name "ภายใน 2 วัน"`. `ส่งสรุปผลวันอาทิตย์` moves to `region "ไม่ด่วนแต่สำคัญ"`
  (it is 3 days away) and the button reads `ด่วน = ภายใน 2 วัน`. The choice is kept on the device.
- **Matrix arrows.** Run `control-omni click --role button --name "ย้ายไป ไม่ด่วนไม่สำคัญ"`. The note line is
  `- [ ] ส่งสรุปผลวันอาทิตย์ 🔼 ➕ 2026-10-05 📅 2026-10-11` (priority only; the date is unchanged). Run
  `control-omni click --role button --name "ย้ายไป ไม่ด่วนแต่สำคัญ" --nth 0`; the line is back to `⏫`. Run
  `control-omni click --role button --name "ย้ายไป ด่วนแต่ไม่สำคัญ" --nth 1`; `ทบทวนเคส` becomes `🔼` (`🔺` before).
- **Matrix refused move.** Run `control-omni drag --text "ส่งรายงานความก้าวหน้า" --to-role region --to-name "ไม่ด่วนแต่สำคัญ"`.
  `control-omni see --text "ด่วน/ไม่ด่วนมาจากวันครบกำหนด"` passes (notice `ลากได้แค่ขึ้นลง (สำคัญ ↔ ไม่สำคัญ)` with `ซ่อน`) and
  the note line of `ส่งรายงานความก้าวหน้า` is unchanged. Then `control-omni reload` and
  `control-omni click --role tab --name Matrix` again.
- **Timeline.** Run `control-omni click --role tab --name Timeline`. Text `7 ถึง 13 ต.ค. เห็น 7 วัน` (read it with
  `control-omni snapshot --scope main | grep "เห็น"`; `see --text` needs a shorter piece such as `เห็น 7 วัน`), a row for
  `peddose` with `ส่งรายงานความก้าวหน้า 9 ต.ค.` and `เตรียมสไลด์ประชุมทีม รอ: ส่งรายงานความก้าวหน้า` (the dashed wait bar),
  and the Google Calendar banner with `อนุญาต`.
- **Timeline zoom and move.** `control-omni click --role button --name "ย่อ ดูภาพกว้าง"` reads `7 ถึง 16 ต.ค. เห็น 10 วัน`;
  `control-omni click --role button --name "ขยาย ดูรายวัน"` goes back to 7 วัน. `control-omni click --role button --name "ถัดไป 7 วัน"`
  reads `14 ถึง 20 ต.ค. เห็น 7 วัน`; `control-omni click --role button --name "วันนี้" --exact --withinRole main` returns to
  `7 ถึง 13 ต.ค.`. One more `ขยาย ดูรายวัน` gives `7 ถึง 11 ต.ค. เห็น 5 วัน` (buttons then read `ย้อน 5 วัน`, `ถัดไป 5 วัน`).
  Zoom steps seen: 5, 7, 10, 14 and 21 days.
- **Timeline who.** `control-omni click --role button --name "ค้างนาน"` leaves only `ส่งรายงาน เลย 1 วัน` (`ค้างนาน 1`);
  `control-omni click --role button --name "Claude"` leaves only `ให้ Claude สรุปบทความ 9 ต.ค.` under `claudedo`;
  `control-omni click --role button --name "ฉัน"` shows everything but Claude's. With none of its tasks showing, a chip leaves
  `ไม่มีงานค้างนาน` or `ยังไม่มีงานที่มีวันที่`. `control-omni click --role button --name "ทั้งหมด" --exact` clears it.
- **Allow the calendar.** `control-omni click --role button --name อนุญาต --exact`. The banner goes; a row `Google Calendar`
  shows `เวรเช้า OPD 08:00 ถึง 12:00` and `ประชุมทีมยา 14:00 ถึง 15:00`, and the chip `นัดหมาย` is pressed.
  `control-omni click --role button --name "นัดหมาย" --exact` hides the row (click again to show it).
- **Timeline select.** Run `control-omni click --role button --name "ส่งรายงานความก้าวหน้า 9 ต.ค."`. `region "งานที่เลือก ส่งรายงานความก้าวหน้า"`
  reads `9 ต.ค. งานที่รอข้อนี้: เตรียมสไลด์ประชุมทีม`. `control-omni click --role button --name "เตรียมสไลด์ประชุมทีม"` reads
  `10 ต.ค. รอ: ส่งรายงานความก้าวหน้า`. Run `control-omni click --role button --name "เปิดงาน"`: dialog `แก้ไขงาน` with
  `Omni note.md บรรทัด 10` (the panel follows the last bar selected, `เตรียมสไลด์ประชุมทีม`); close it with `control-omni click --role button --name "ปิด" --exact --within "แก้ไขงาน"`. Close the
  panel with `control-omni click --role button --name "ปิด" --exact --withinRole main`.
- **Calendar.** Run `control-omni click --role tab --name ปฏิทิน`. `region "ปฏิทินเดือน"` reads `ตุลาคม 2026` with day
  buttons; `region "งานของวันที่เลือก"` is headed `วันนี้, พฤหัสบดี 8 ตุลาคม` and lists the events as `link`
  (`เวรเช้า OPD 08:00 ถึง 12:00`, `ประชุมทีมยา 14:00 ถึง 15:00`) then the day's tasks with their tick boxes.
- **Select a day.** `control-omni click --role button --name "ศุกร์ 9 ตุลาคม"` heads the list `ศุกร์ 9 ตุลาคม` with
  `ส่งรายงานความก้าวหน้า`, `ให้ Claude สรุปบทความ` and `ซื้อนมถั่ว`. `control-omni click --role button --name "อังคาร 13 ตุลาคม"` lists
  the link `วันหยุดชดเชย ทั้งวัน`; `พฤหัสบดี 15 ตุลาคม` reads `ว่างทั้งวัน`.
- **Month navigation.** `control-omni click --role button --name "เดือนถัดไป"` reads `พฤศจิกายน 2026` (selected day
  `อาทิตย์ 1 พฤศจิกายน`); `control-omni click --role button --name "เดือนก่อน"` from October reads `กันยายน 2026`;
  `control-omni click --role button --name "วันนี้" --exact --withinRole main` returns to October and the 8th.
- **7, 3 and 1 day.** `control-omni click --role tab --name "7 วัน" --exact` reads `5 ถึง 11 ต.ค.` with `สัปดาห์ก่อน` and
  `สัปดาห์ถัดไป` (`12 ถึง 18 ต.ค.`), a strip of all-day items (with `แสดงทั้งหมด` / `ย่อ`) and an hour grid with the event
  links `เวรเช้า OPD`, `ประชุมทีมยา`. `control-omni click --role tab --name "3 วัน" --exact` reads `8 ถึง 10 ต.ค.` and
  `ถัดไป 3 วัน` gives `11 ถึง 13 ต.ค.`. `control-omni click --role tab --name "วัน" --exact` then shows one day (`อาทิตย์ 11 ต.ค.`,
  the day the 3 day view ended on); `วันถัดไป` gives `จันทร์ 12 ต.ค.`, `วันก่อน` twice `เสาร์ 10 ต.ค.`, `วันนี้` returns to
  `วันนี้, พฤหัสบดี 8 ต.ค.`.
- **Tapping an event.** `control-omni click --role link --name "ประชุมทีมยา"` (month list, 7 or 3 day grid) or
  `control-omni click --role button --name "เวรเช้า OPD"` (Timeline bar) answers `clicked` and leaves the page where it was; the
  event opens in a new browser tab, which this harness cannot show.
- **Project page tabs.** Run `control-omni goto '#/projects'` and
  `control-omni click --role button --name "peddose เสร็จ 1 จาก 5"`. `tablist "มุมมองของโปรเจกต์"` has `ภาพรวม` (selected), `Kanban`,
  `Matrix`, `Timeline`, `ปฏิทิน`. Run `control-omni click --role tab --name Kanban --withinRole main --exact`: the list is named
  `ชนิดมุมมอง`, `region "ยังไม่เริ่ม"` holds only peddose tasks (`ส่งรายงานความก้าวหน้า`, `เตรียมสไลด์ประชุมทีม`, `ทำหน้าคำนวณ`,
  `ทำหน้าเว็บ`) and the box `ค้นหาชื่องานในมุมมอง` is there. `control-omni click --role button --name "ย้ายไป กำลังทำ" --nth 0` writes
  `- [/] ส่งรายงานความก้าวหน้า #peddose 🆔 aa ⏫ ➕ 2026-10-01 📅 2026-10-09`. `Matrix`, `Timeline` (row `peddose`, no `ไม่มีโปรเจกต์`)
  and `ปฏิทิน` open the same way; `ภาพรวม` returns to the overview.
- **Proof.** `control-omni snapshot --scope main --path views/<tab>.aria.txt` and `screenshot --path views/<tab>.png`
  per tab; `control-omni note --path views/<step>.md` after each change.

## Gotchas

- The `ปฏิทิน` tab has its own inner tabs (`เดือน`, `7 วัน`, `3 วัน`, `วัน`) with the same role; name them `--exact`.
- The chosen view, the Kanban folds, the Matrix urgent rule and the Timeline zoom are kept on the device; the next visit
  to `งาน` opens on the same view. Click `รายการ` to go back to the list.
- The `+` to add a task in a column exists only on a folded strip, not on an open column; the finished column has none.
- Inside a view the search box is `ค้นหาชื่องานในมุมมอง`, not `ค้นหาชื่องาน`; it is shared by all views of the page.
- `ย้ายไป กำลังทำ` repeats on every card; use `--nth` and check which card moved in the note, not on screen.
- The reloads after a drag were needed while the harness froze the page's clock (the app ignores clicks until a moment
  after a drag, and a frozen clock never got there). The clock now runs, so clicks work right after a drag (checked
  2026-12-06: drag, then the `Matrix` tab opened); the reloads are harmless.
- Matrix arrows change the priority marker only: `↓` writes `🔼`, `↑` writes `⏫` whatever the task had (`🔺` becomes `🔼` or `⏫`).
- A task due 3 days ahead is urgent with `ภายในสัปดาห์นี้` but not with `ภายใน 2 วัน`; the date is never changed by Matrix.
- The Timeline range text is one text node, so `see --text` of the whole line fails; use a piece (`เห็น 7 วัน`) or `snapshot | grep`.
- Timeline wait lines (`รอ:` bars, dashed) are drawn only; the accessible names carry `รอ: <title>`.
- Not driven: dragging a card with a finger (hold then move; the harness has a mouse only), a Timeline bar for a Google
  Calendar event opening Google Calendar (new tab not observable), the Kanban `เรียงและจัดกลุ่ม` sheet and the `กรอง` sheet
  (another group's feature files), the 7 and 3 day views' hour-grid `เวลาตอนนี้` line.
- Not driven: the ‹ › marks on a Timeline row for a task that starts before or ends after the range shown.
