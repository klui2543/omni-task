# Focus page

The page the app opens on (`โฟกัส`). It greets the owner by the hour, shows how much of today is done, the day as a plan
in parts of the day (เช้า, บ่าย, เย็น, ไม่ระบุเวลา) with calendar events between tasks, what is overdue, cards that nudge
(a suggestion, someone waiting, investing in the future, a review round), tonight's sleep, and a countdown. Logging why a
task is stuck and the review round are in [stuck-and-review.md](./stuck-and-review.md); `โหลดใหม่` and the other
menu items that leave the page are in [sign-in-and-sync.md](./sign-in-and-sync.md).

## Sub-features

- `focus-plan` today's tasks grouped by part of the day, with times, `กำลังทำ` and subtask counts; overdue work in its own card.
- `focus-summary` the ring `เสร็จแล้ว N จาก M`, `ค้างอยู่`, `นัดวันนี้`, and `ว่างเหลือ` (daytime) or `ก่อนนอน` (evening).
- `focus-tick` ticking a task here writes it done in the note; a 🔁 task moves to its next date instead.
- `focus-calendar` `อนุญาต` asks Google for the calendar; events then sit in the plan and the counts change.
- `focus-suggest` the `ข้อเสนอ` card: `ตกลง` writes the change, `ไม่เอา` hides it on this device only.
- `focus-waiting` the `คนรออยู่` card (tasks tagged `#รอ/ชื่อ`) and its `ทั้งหมด` list.
- `focus-future` the `ลงทุนอนาคต` card: `ข้ามวันนี้`, `ลด` and `เพิ่ม` (how many a day), `+ เลือกงาน` to choose which tasks count.
- `focus-notices` the plain lines under the summary (`ยังไม่ได้แตะงานที่มีคนรอเลย`, `ยังไม่ได้ลงทุนกับงานเพื่ออนาคตเลย`) with `ซ่อน`.
- `focus-urgent` the menu's `ด่วน = ภายใน 2 วัน / ภายใน 3 วัน / ภายในสัปดาห์นี้` rule choice.
- `focus-countdown` `ตั้งนับถอยหลังถึงงานหรือนัดสำคัญ`: pick tasks and calendar events to count down to, in the summary card.
- `focus-sleep` `นอน 22:30` and `ตื่น 06:30 พรุ่งนี้` open a dialog that changes tonight only; `ใช้เวลาปกติ` puts the wake time back.
- `focus-stuck` `ติดอะไร: <task>` logs why a task is stuck (see stuck-and-review.md).
- `focus-review` the `⟳ N งานไม่มีเดดไลน์ถึงรอบทบทวน` card (see stuck-and-review.md).

## How to get to it (user POV)

- Opening the app (it always starts here).
- Bottom bar `โฟกัส`.
- The ⋮ `เมนู` at the top right of the page: `โหลดใหม่`, the three `ด่วน = ...` choices, `เปลี่ยน vault`, `ตั้งค่า`.

## Driving it with control-omni

Preconditions:

- A fresh `launch` (seed `default`, clock 8 Oct 2026 09:20, iPad size), `doctor` OK, calendar not yet allowed. The steps
  run in this order, each one starting from what the one before left. Dialogs are named by their title, so snapshot them
  with `control-omni snapshot --scope '[role=dialog]'`.

- **See the plan.** Run `control-omni snapshot --scope main --path focus/plan.aria.txt`. It has heading
  `สวัสดีตอนเช้า`, `img "เสร็จแล้ว 0 จาก 5"`, the banner `เชื่อมต่อ Google Calendar ...` with `อนุญาต`, the summary text
  `1 ค้างอยู่ 0 นัดวันนี้ 13 ชม. ว่างเหลือ`, under `เช้า` the button `สไลด์ประชุม 10:00 , กำลังทำ, งานย่อย 1/2`, under `เย็น`
  `โทรหาแม่ 19:30`, under `ไม่ระบุเวลา` `ทบทวนเคส` and `ซื้อนม`, and under `ค้างอยู่ 1` the task `ส่งรายงาน`.
- **Allow the calendar.** Run `control-omni click --role button --name อนุญาต --withinRole main`, then
  `control-omni see --text "เวรเช้า OPD"`. The page goes to the stand-in Google sign-in and comes back; the banner is
  gone, the plan has `link "เวรเช้า OPD 08:00 ถึง 12:00, เหลือ 160 นาที"` and `link "ประชุมทีมยา 14:00 ถึง 15:00"`, and the
  summary reads `2 นัดวันนี้` and `9 ชม. ว่างเหลือ`.
- **Tick a repeating task.** Run `control-omni click --role checkbox --name "ติ๊กเสร็จ ซื้อนม"`. Then
  `control-omni note --path focus/after-tick.md`: the line is `- [ ] ซื้อนม 🔁 every day ➕ 2026-10-01 📅 2026-10-09`
  (moved to tomorrow, not ticked).
- **Tick a plain task.** Run `control-omni click --role checkbox --name "ติ๊กเสร็จ ทบทวนเคส"`, wait a second, then
  `control-omni note`: `- [x] ทบทวนเคส 🔺 ➕ 2026-10-01 📅 2026-10-08 ✅ 2026-10-08`. On the page the row stays under
  `ไม่ระบุเวลา` as `checkbox "ยกเลิกการติ๊ก ทบทวนเคส" [checked]`, the ring reads `เสร็จแล้ว 1 จาก 4`, and the notice
  line now says `ทำงานไป 3 งาน`.
- **Urgent rule.** Run `control-omni click --role button --name เมนู --exact`; the menu lists `โหลดใหม่`,
  `ด่วน = ภายใน 2 วัน`, `ด่วน = ภายใน 3 วัน`, `ด่วน = ภายในสัปดาห์นี้` [checked], `เปลี่ยน vault`, `ตั้งค่า`. Run
  `control-omni click --role menuitemradio --name "ด่วน = ภายใน 2 วัน"` (the menu closes), reopen it with the same
  `เมนู` click and `ภายใน 2 วัน` is [checked]. Put it back with
  `control-omni click --role menuitemradio --name "ด่วน = ภายในสัปดาห์นี้"`. The note is not touched.
- **Hide a notice.** Run `control-omni click --role button --name ซ่อน --withinRole main --nth 0`. The first line
  (`ยังไม่ได้แตะงานที่มีคนรอเลย`) is gone; `7 วันแล้วยังไม่ได้ลงทุนกับงานเพื่ออนาคตเลย` and its `ซ่อน` remain.
- **Accept a suggestion.** The `✦ ข้อเสนอ` card shows `ตอบอีเมลทุน` and `มีคนรอมา 12 วันแล้ว ยกเป็นสำคัญ?`. Run
  `control-omni click --role button --name ตกลง --exact --withinRole main`, wait a second, then `control-omni note`: the
  line is `- [ ] ตอบอีเมลทุน #รอ/พี่เอ ⏫ ➕ 2026-09-26` (priority raised). The card is gone.
- **Waiting card.** `button "คนรออยู่ 1"` heads a card with `ตอบอีเมลทุน` and `พี่เอ รอ 12 วัน`. Run
  `control-omni click --role button --name "คนรออยู่ 1"`: dialog `คนรออยู่ ทั้งหมด` lists the same row. Close it with
  `control-omni click --role button --name ปิด --exact --within "คนรออยู่ ทั้งหมด"`.
- **Choose future tasks.** Run `control-omni click --role button --name "ลงทุนอนาคต 1"` (dialog `ลงทุนอนาคต ทั้งหมด`
  with `อ่าน Deep Work`, `ค้าง 21 วัน`, `ข้ามวันนี้`, `+ เลือกงาน`, `วันละ`, `ลด`, `เพิ่ม`), then
  `control-omni click --role button --name "+ เลือกงาน"`. Dialog `เลือกงานลงทุนอนาคต` says `เลือกไว้แล้ว 1 งาน` and lists
  the other tasks without a deadline. Run `control-omni click --role checkbox --name "จองตั๋วไปเชียงใหม่"`: it says
  `เลือกไว้แล้ว 2 งาน`, and `control-omni note` shows `- [ ] จองตั๋วไปเชียงใหม่ #bucketlist #เที่ยว #อนาคต`. Close with
  `control-omni click --role button --name เสร็จ --exact --within "เลือกงานลงทุนอนาคต"`. The card now shows `จองตั๋วไปเชียงใหม่`.
- **Skip for today.** Run `control-omni click --role button --name "ข้ามวันนี้"`. The card shows `อ่าน Deep Work`
  instead (the skipped one comes back tomorrow; the note is not changed).
- **How many a day.** Run `control-omni click --role button --name "ลงทุนอนาคต 1"` and
  `control-omni click --role button --name เพิ่ม --exact --within "ลงทุนอนาคต ทั้งหมด"`. The number between `ลด` and
  `เพิ่ม` reads `2` (range 1 to 5). Close with `control-omni click --role button --name ปิด --exact --within "ลงทุนอนาคต ทั้งหมด"`.
- **Pick countdowns.** Run `control-omni click --role button --name "ตั้งนับถอยหลังถึงงานหรือนัดสำคัญ"`. Dialog
  `นับถอยหลัง` has tabs `งาน` and `ปฏิทิน`, a search box and checkboxes such as
  `ส่งรายงาน ครบ พ. 7 ต.ค. เลยมา 1 วัน` and `ซื้อนม ครบ ศ. 9 ต.ค. พรุ่งนี้`. Run
  `control-omni click --role checkbox --name "ส่งรายงานความก้าวหน้า"`: the title becomes `นับถอยหลัง (เลือกแล้ว 1)` and
  the ticked task leads under `เลือกไว้`. Run `control-omni click --role tab --name ปฏิทิน`, then
  `control-omni click --role checkbox --name "ประชุมทีมยา"`, then
  `control-omni click --role button --name เสร็จ --exact --within "นับถอยหลัง"`. The summary card now has
  `นับถอยหลัง แก้ไข ›` with rows `ประชุมทีมยา อีก 4 ชม. 40 นาที` and `ส่งรายงานความก้าวหน้า พรุ่งนี้`. Nothing is
  written to the note (the choice stays on the device).
- **Clear the countdowns.** Run `control-omni click --role button --name "นับถอยหลัง แก้ไข"`, then
  `control-omni click --role button --name "ล้างทั้งหมด"`, then
  `control-omni click --role button --name เสร็จ --exact --within "นับถอยหลัง"`. The line `ตั้งนับถอยหลังถึงงานหรือนัดสำคัญ`
  is back.
- **Change tonight's wake time.** Run `control-omni click --role button --name "ตื่น 06:30"`. Dialog `คืนนี้` has
  `textbox "เวลาตื่น"` (06:30) and says `ใช้แค่คืนนี้ พรุ่งนี้กลับเป็นเวลาปกติ เวลาตื่นที่ตั้งเองจะไม่ขยับตามนัดตอนเช้า`.
  Run `control-omni fill --label เวลาตื่น --value 07:15` and `control-omni click --role button --name บันทึก --within คืนนี้`.
  The tile reads `ตื่น 07:15 พรุ่งนี้`, the line `ตั้งเองสำหรับคืนนี้` and `ใช้เวลาปกติ` appear, and `คืนนี้ ได้นอน`
  goes from `8:00 ชม.` to `8:45 ชม.`.
- **Change tonight's bed time.** Run `control-omni click --role button --name "นอน 22:30"`,
  `control-omni fill --label เวลานอน --value 23:30`, `control-omni click --role button --name บันทึก --within คืนนี้`.
  The tile reads `นอน 23:30` and `คืนนี้ ได้นอน` reads `7:45 ชม.`.
- **Back to the usual wake time.** Run `control-omni click --role button --name "ใช้เวลาปกติ"`. The tile reads
  `ตื่น 06:30 พรุ่งนี้` again, the `ตั้งเองสำหรับคืนนี้` line is gone, and `ได้นอน` reads `7:00 ชม.`. The bed tile stays
  `นอน 23:30` (it has no reset button here). Neither sleep dialog writes anything to Drive: `control-omni writes | wc -l`
  is the same before and after.
- **Log why a task is stuck.** Run `control-omni click --role button --name "ติดอะไร: ส่งรายงาน"`. A dialog
  `ส่งรายงาน` opens with `textbox "ตอนนี้ติดอะไร"` and reason buttons. Run
  `control-omni fill --role textbox --name "ตอนนี้ติดอะไร" --value "รอข้อมูลจากหัวหน้า"` and
  `control-omni click --role button --name บันทึก --within ส่งรายงาน`. `control-omni note` shows, under the task line,
  `    - ค้าง 2026-10-08 รอข้อมูลจากหัวหน้า`. More on the sheet in stuck-and-review.md.
- **Hide on a phone, evening.** (A different launch.) `control-omni launch --id x --viewport phone --now 2026-10-08T19:00:00+07:00 --calendar`:
  the heading is `สวัสดีตอนเย็น`, the summary reads `3:30 ชม. ก่อนนอน` where the morning had `ว่างเหลือ`, `เมื่อคืนได้นอน`
  is gone, the plan has a `19:00` now line above `โทรหาแม่ 19:30`, and the calendar events show without pressing `อนุญาต`.
- **Proof.** `control-omni screenshot --path focus/after.png`.

## Gotchas

- The calendar banner's `อนุญาต` leaves the page and comes back; wait for the events before the next step (`see --text "เวรเช้า OPD"`).
- A reason button (`รอคนอื่น`) fills the textbox with its own words; fill the textbox after it, not before.
- A ticked plain task stays in the plan, struck through and checked (`ยกเลิกการติ๊ก ...`); the note is written a moment
  later, so read `note` after, and compare the whole line, not only the box.
- `ไม่เอา` on a suggestion writes nothing and hides it on this device (still hidden after `reload`); the note keeps the line
  as it was. Drive it from a fresh launch, since `ตกลง` removes the only suggestion: `control-omni click --role button --name "ไม่เอา" --exact --withinRole main`.
- The countdown picks, `ข้ามวันนี้`, `ลด`/`เพิ่ม`, the sleep times and `ด่วน = ...` are kept in the browser and, a few seconds
  later, also written to `omni-settings.json` (for example `"sleep.tonight": "2026-10-08 23:00"`); `writes` keeps growing for a while,
  so wait about 15 seconds before counting writes. None of them touches a note.
  `ลงทุนอนาคต` and `ซ่อน` differ: choosing tasks in `+ เลือกงาน` writes a `#อนาคต` tag to the note.
- `ลงทุนอนาคต` with `เพิ่ม` at 2 shows only the chosen tasks not skipped today, so the card can still say `1`.
- The cards depend on the clock and the seed's dates (`มีคนรอมา 12 วันแล้ว`); a different `--now` changes them.
- Suspected product difference, not established: after `reload` a notice hidden with `ซ่อน` was still not shown in the phone evening run (only one notice line was checked, once). Check before relying on either.
- Not driven: the `ด่วน = ...` effect on other pages (look in the task list), `เปลี่ยน vault` and `ตั้งค่า` in the menu
  (leave the page), `โหลดใหม่` (belongs to the shell), swiping the paged cards, the `ปฏิทิน` tab search box.
