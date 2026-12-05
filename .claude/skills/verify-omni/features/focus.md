# Focus page

The page the app opens on (`โฟกัส`). It greets the owner, shows how much of today is done, the day as a plan in
parts of the day (เช้า, บ่าย, เย็น, ไม่ระบุเวลา) with calendar events between tasks, what is overdue, cards that nudge
(someone waiting, investing in the future, tasks due for review), tonight's sleep, and a countdown.

## Sub-features

- `focus-plan` today's tasks grouped by part of the day, with times and subtask counts.
- `focus-tick` ticking a task here writes it done in the note; a 🔁 task moves to its next date instead.
- `focus-calendar` `อนุญาต` asks Google for the calendar; events then sit in the plan and the counts change.
- `focus-stuck` `ติดอะไร: <task>` (only on tasks the app counts as stuck: late or open long) logs why a task is stuck as a dated `ค้าง` line under it.
- `focus-cards` suggestion and nudge cards (`ข้อเสนอ`, `คนรออยู่`, `ลงทุนอนาคต`, review round) with `ซ่อน`/`ตกลง`.
- `focus-sleep` `นอน 22:30` and `ตื่น 06:30 พรุ่งนี้` open a dialog that changes tonight only.
- `focus-menu` `เมนู` (⋮): โหลดใหม่, the `ด่วน = ...` rule, ตั้งค่า; and the countdown (`ตั้งนับถอยหลัง...`) and review round dialogs.

## How to get to it (user POV)

- Opening the app (it always starts here).
- Bottom bar `โฟกัส`.

## Driving it with control-omni

Preconditions:

- A fresh `launch` (seed `default`, clock 8 Oct 2026 09:20), `doctor` OK, calendar not yet allowed.

- **See the plan.** Run `control-omni snapshot --scope main --path focus/plan.aria.txt`. It has heading
  `สวัสดีตอนเช้า`, `img "เสร็จแล้ว 0 จาก 5"`, under `เช้า` the button `สไลด์ประชุม 10:00 , กำลังทำ, งานย่อย 1/2`,
  under `เย็น` `โทรหาแม่ 19:30`, and under `ค้างอยู่ 1` the task `ส่งรายงาน`.
- **Allow the calendar.** Tap the banner's `อนุญาต`. Run `control-omni click --role button --name อนุญาต --withinRole main`.
  The page goes to the stand-in Google sign-in and comes back; the banner is gone, the plan has
  `link "เวรเช้า OPD 08:00 ถึง 12:00, เหลือ 160 นาที"` and `link "ประชุมทีมยา 14:00 ถึง 15:00"`, and the summary reads
  `2 นัดวันนี้`.
- **Tick a repeating task.** Run `control-omni click --role checkbox --name "ติ๊กเสร็จ ซื้อนม"`. Then
  `control-omni note --path focus/after-tick.md`: the line is `- [ ] ซื้อนม 🔁 every day ➕ 2026-10-01 📅 2026-10-09`
  (moved to tomorrow, not ticked).
- **Log why a task is stuck.** Run `control-omni click --role button --name "ติดอะไร: ส่งรายงาน"`. A dialog
  `ส่งรายงาน` opens with `textbox "ตอนนี้ติดอะไร"` and reason buttons. Run
  `control-omni fill --role textbox --name "ตอนนี้ติดอะไร" --value "รอข้อมูลจากหัวหน้า"` and
  `control-omni click --role button --name บันทึก --within ส่งรายงาน`. `control-omni note` shows, under the task line,
  `    - ค้าง 2026-10-08 รอข้อมูลจากหัวหน้า`.
- **Proof.** `control-omni screenshot --path focus/after.png`.

## Gotchas

- The calendar banner's `อนุญาต` leaves the page and comes back; wait for the events before the next step (`see --text "เวรเช้า OPD"`).
- A reason button (`รอคนอื่น`) fills the textbox with its own words; fill the textbox after it, not before.
- A ticked plain task disappears from the plan at once; the note is written a moment later, so read `note` after, and
  compare the whole line, not only the box.
- The cards depend on the clock and the seed's dates (`มีคนรอมา 12 วันแล้ว`); a different `--now` changes them.
