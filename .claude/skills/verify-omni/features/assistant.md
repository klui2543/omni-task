# Assistant

`ผู้ช่วย`: the owner asks in plain Thai when to do something; the assistant asks how long it takes, then offers three
time slots with reasons (from the profile's wake, sleep, exercise and brain-time, the tasks, and the calendar when
allowed), and writes the chosen one as a task. Shortcuts give a morning summary, today's order, next week and month,
planning, a weekly review, and a hand-off to Claude. No AI service is called; it is rule based.

## Sub-features

- `ast-ask` a typed question or a sample question button starts a conversation.
- `ast-duration` duration buttons (15 นาที ... 3 ชั่วโมง, ไม่รู้).
- `ast-slots` `radiogroup "ช่วงเวลาที่แนะนำ"` with 3 slots, `ดูช่วงอื่น`, `ลงทั้งวัน`, `ตั้งเวลาเอง`.
- `ast-create` `สร้างงานในโน้ต` writes the task with a scheduled date and a `🎯` reminder.
- `ast-calendar` `ลง Google Calendar ด้วย` also adds an event (asks Google for write permission first).
- `ast-shortcuts` toolbar `ทางลัด`: สรุปเช้านี้, จัดลำดับวันนี้, สัปดาห์หน้ามีอะไร, วางแผนสัปดาห์หน้า, ทบทวนสัปดาห์, ถาม Claude ...
- `ast-interview` with no profile note, the first visit is an interview saved to `โปรไฟล์.md`.

## How to get to it (user POV)

- Bottom bar `ตั้งค่า`, then `ผู้ช่วย` at the top of the page.
- The `ถามผู้ช่วย` box under every page.
- `ถามผู้ช่วยว่าควรทำตอนไหน` in the quick add sheet.

## Driving it with control-omni

Preconditions:

- A fresh `launch` (the seed has `โปรไฟล์.md`, so the interview is skipped), `doctor` OK.

- **Open.** Run `control-omni click --role button --name ตั้งค่า --exact --within เมนูหลัก --withinRole navigation`, then
  `control-omni click --role button --name ผู้ช่วย --exact --withinRole main`. Heading `ผู้ช่วย`, text
  `อ่านจาก โปรไฟล์.md และ งาน 14 รายการ` (open tasks in the seed).
- **Ask.** Run `control-omni fill --label "ข้อความถึงผู้ช่วย" --value "อยากไปวิ่งสัปดาห์นี้ ควรไปตอนไหนดี"` and
  `control-omni click --role button --name ส่ง --exact`. It asks `งานนี้น่าจะใช้เวลาประมาณเท่าไร` with duration buttons.
- **Pick a duration.** Run `control-omni click --role button --name "1 ชั่วโมง" --exact`. `textbox "ชื่องาน"` holds
  `ไปวิ่ง`; the first radio is `ศ 9 17:30 ช่วงเย็น ไม่มีเวร แนะนำ ตรงกับเวลาออกกำลังกายที่คุณตั้งไว้ (17:30) ...` and checked.
- **Create the task.** Run `control-omni click --role button --name "สร้างงานในโน้ต"`. `control-omni note --path assistant/note.md`
  ends with `- [ ] ไปวิ่ง #remind-at-scheduled 🎯 17:30 ➕ 2026-10-08 ⏳ 2026-10-09`.
- **Proof.** `snapshot --scope main --path assistant/slots.aria.txt` before creating, `screenshot --path assistant/slots.png`.

## Gotchas

- Leave `ลง Google Calendar ด้วย` alone unless the calendar is the point: tapping it opens the dialog
  `ให้ผู้ช่วยลงนัดใน Google Calendar` and blocks every other button until `ยกเลิก` or `ไปที่ Google เพื่ออนุญาต`.
- The slots depend on the clock, the profile and the calendar; with `launch --calendar` the seed's events push slots.
- `ถาม Claude` opens a new browser tab to claude.ai; do not follow it in a verification run.
- `ส่ง` is disabled until the box has text.
- Entry points not driven here: the `ถามผู้ช่วย` line under other pages and `ถามผู้ช่วยว่าควรทำตอนไหน` in quick add.
