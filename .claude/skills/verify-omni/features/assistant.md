# Assistant

`ผู้ช่วย`: the owner asks in plain Thai when to do something; the assistant asks how long it takes, then offers three
time slots with reasons (from the profile's wake, sleep, exercise and brain-time, the tasks, and the calendar when
allowed), and writes the chosen one as a task. Shortcuts give a morning summary, today's order, every task ranked, what
is on next week or next month, a plan that puts undated tasks into free gaps, a weekly review, and a hand-off to
Claude. With no profile note the first visit is a four-question interview, and a profile not reviewed for 30 days is
offered a re-review. The plan and the chosen time can also go on Google Calendar. No AI service is called; it is rule
based.

## Sub-features

- `ast-ask` a typed question or one of the three sample question buttons starts a conversation.
- `ast-duration` duration buttons (15 นาที ... 3 ชั่วโมง, ไม่รู้).
- `ast-slots` `radiogroup "ช่วงเวลาที่แนะนำ"` with 3 slots, `ดูช่วงอื่น`, `ลงทั้งวัน`, `ตั้งเวลาเอง`.
- `ast-create` `สร้างงานในโน้ต` writes the task with a scheduled date and a `🎯` reminder.
- `ast-calendar` `ลง Google Calendar ด้วย` also adds an event (asks Google for write permission first).
- `ast-tiles` the shortcut tiles on the empty page: สรุปเช้านี้, สัปดาห์หน้ามีอะไร, วางแผนสัปดาห์หน้า, จัดลำดับวันนี้,
  ทบทวนสัปดาห์ (and ถาม Claude, not followed).
- `ast-chips` toolbar `ทางลัด` (shown once the chat has an item or the box is focused): the five above plus
  จัดลำดับทั้งหมด, เดือนหน้ามีอะไร, วางแผนเดือนนี้, เลือกช่วงเอง.
- `ast-range` `เลือกช่วงเอง` dialog `เลือกช่วงวัน` with `ตั้งแต่วันที่` and `ถึงวันที่`: `ดูว่ามีอะไร` or `วางแผนให้`.
- `ast-plan` a plan card: one row per task, `ลงแผน <task>` per row, `ลงแผนทั้งหมด N งาน`.
- `ast-review` the weekly review card and its `ค้างนาน` line that opens the stuck sheet `ติดอะไรอยู่`.
- `ast-interview` with no profile note, the first visit is an interview saved to `โปรไฟล์.md`.
- `ast-rereview` a profile older than 30 days gets the card `ชีวิตช่วงนี้ยังเหมือนเดิมไหม?`.
- `ast-restart` `เริ่มใหม่` clears the chat; the page's own `ตั้งค่า` button goes to settings.
- `ast-entry` the `ถามผู้ช่วย` line under other pages (with its preset questions) and quick add's
  `ถามผู้ช่วยว่าควรทำตอนไหน`.

## How to get to it (user POV)

- Bottom bar `ตั้งค่า`, then `ผู้ช่วย` at the top of the page (desktop width: the sidebar's `ผู้ช่วย`).
- The `ถามผู้ช่วย` line under every page except the assistant: typing a question and pressing Enter (or `→`), or
  one of the preset questions that appear while the line is focused.
- `ถามผู้ช่วยว่าควรทำตอนไหน` (the sparkle button) in the quick add sheet.
- On the assistant page itself: the sample question buttons, the tiles, the toolbar `ทางลัด`.

## Driving it with control-omni

Preconditions: `export PATH=/home/user/omni-task/.claude/skills/verify-omni:$PATH`. Three launches are used, each
fresh and with `doctor` OK; `export VERIFY_OMNI_RUN=<id>` after each. The numbers below are for the seed clock, Thu 8
Oct 2026 09:20, unless a launch says otherwise.

### A. First visit, no profile note (launch A)

Preconditions: `control-omni launch --id A --seed F-noprofile` (a copy of `seed/default` without `โปรไฟล์.md`).

- **Interview appears.** Run `control-omni goto '#/assistant'` and `control-omni snapshot --scope main`. Text
  `อ่านจาก งาน 14 รายการ` (no `โปรไฟล์.md` yet), card `ขอรู้จักกันก่อน` badge `4 ข้อ`, four radio groups
  (`ปกติตื่นกี่โมง` 06:30 checked, `เข้านอนกี่โมง` 22:30, `ช่วงไหนสมองดีที่สุด` `08:00 ถึง 11:00`,
  `ชอบออกกำลังกายตอนไหน` 17:30) and `button "บันทึกลงโปรไฟล์"`. The tiles are still listed under the card (asking works before the interview is saved).
- **Answer.** Run `control-omni click --role radio --name 07:00 --exact --nth 0`,
  `control-omni click --role radio --name "19:00 ถึง 22:00" --exact`,
  `control-omni click --role radio --name อื่นๆ --nth 1` and
  `control-omni fill --label "เข้านอนกี่โมง (อื่นๆ)" --value "ตี 1 แล้วแต่เวร"`. The `อื่นๆ` chip is checked and a
  textbox appears.
- **Save.** Run `control-omni click --role button --name "บันทึกลงโปรไฟล์" --exact`. The interview card is gone, the
  header changes from `อ่านจาก งาน 14 รายการ` to `อ่านจาก โปรไฟล์.md และ งาน 14 รายการ`.
- **Proof in the note.** `control-omni notes` now lists `📁 Folder/หลังบ้าน/Omni/โปรไฟล์.md`; `control-omni note
  'โปรไฟล์.md' --path assistant/profile-new.md` holds `- อัปเดต: 2026-10-08`, `- ตื่น: 07:00`, `- นอน: 22:30`,
  `- ช่วงสมองดี: 19:00-22:00`, `- ออกกำลังกาย: 17:30`, the two `คำที่หมายถึงเวร...` lines, and under `## จำไว้` the line
  `- นอน: ตี 1 แล้วแต่เวร` (a free answer that is not a time is kept word for word and the chip value stays 22:30).
- **Proof in writes.** `control-omni writes` shows one `POST .../upload/drive/v3/files?uploadType=multipart` (the new
  note).

### B. Re-review card (launch B)

Preconditions: `control-omni launch --id B --now 2026-11-05T09:20:00+07:00` (the seed profile says `อัปเดต:
2026-10-01`, 35 days earlier).

- **Card.** Run `control-omni goto '#/assistant'` and `control-omni snapshot --scope main`. Card `ชีวิตช่วงนี้ยังเหมือนเดิมไหม?`
  badge `ไม่ได้ทบทวนมา 30 วัน`, the line `ตื่น 06:30 นอน 22:30 สมองดี 08:00 ถึง 11:00 ออกกำลังกาย 17:30`, buttons `ปรับ` and
  `ยังเหมือนเดิม`. (At the default clock, 8 Oct, the card does not appear: 7 days.)
- **ปรับ then cancel.** Run `control-omni click --role button --name ปรับ --exact`: the card becomes `ปรับโปรไฟล์` (same
  four questions) with `ยกเลิก`. Run `control-omni click --role button --name ยกเลิก --exact`: the re-review card is
  back. `control-omni writes` is the same before and after (at this later clock the launch itself already shows a `POST` and a
  `PATCH` of another note, the app's own load-time write, so compare counts, not emptiness).
- **ยังเหมือนเดิม.** Run `control-omni click --role button --name ยังเหมือนเดิม --exact`. The card is gone and
  `control-omni note 'โปรไฟล์.md'` now starts `- อัปเดต: 2026-11-05` with the other answers unchanged (`ตื่น: 06:30`,
  `นอน: 22:30`, ...). `control-omni writes` gains one `PATCH` of the profile note.

### C. Shortcuts, plans and the calendar (launch C)

Preconditions: `control-omni launch --id C --calendar` (calendar read allowed; the seed events are 3 on 8 and 13 Oct),
then `control-omni goto '#/assistant'`. Header `อ่านจาก โปรไฟล์.md, งาน 14 รายการ และ Google Calendar`. Tiles show only
while the chat is empty; after any result the same shortcuts are in `toolbar "ทางลัด"`, which also shows while
`ข้อความถึงผู้ช่วย` is focused, so after `เริ่มใหม่` run `control-omni click --label "ข้อความถึงผู้ช่วย"` before using a chip.
Check `control-omni writes` is `(no writes)` after every read-only shortcut below.

- **สรุปเช้านี้ (tile).** Run `control-omni click --role button --name "สรุปเช้านี้" --withinRole main`. A bubble
  `สรุปเช้านี้` and the card `เลยกำหนด 1, วันนี้ 4, คนรอ 1` listing `เลยกำหนด: ส่งรายงาน`, `วันนี้: ทบทวนเคส`, `วันนี้:
  สไลด์ประชุม`, `วันนี้: โทรหาแม่`, `วันนี้: ซื้อนม`, `รอ พี่เอ 12 วัน: ตอบอีเมลทุน`, `ลงทุนอนาคต: อ่าน Deep Work`.
  Writes: none. Then `control-omni click --role button --name "เริ่มใหม่" --exact` (the tiles come back).
- **จัดลำดับวันนี้ (tile).** `control-omni click --role button --name "จัดลำดับวันนี้" --withinRole main`: a numbered
  list, `1 ส่งรายงาน เลยกำหนดแล้ว`, `2 ทบทวนเคส ครบวันนี้` ... `6 ตอบอีเมลทุน พี่เอ รอ 12 วัน`, `7 อ่าน Deep Work ลงทุนอนาคต
  ไม่มีเดดไลน์แต่สำคัญ`. Writes: none. `เริ่มใหม่`.
- **ทบทวนสัปดาห์ (tile).** `control-omni click --role button --name "ทบทวนสัปดาห์" --withinRole main`: `สัปดาห์นี้เสร็จ 3
  งาน`, `งานที่มีคนรอ: เสร็จ 0 ค้าง 1`, `ลงทุนอนาคต เสร็จ 0 เลยกำหนดค้างอยู่ 1` and a button `ค้างนาน 1 งาน แตะเพื่อจดว่าติดอะไร ›`.
  Run `control-omni click --role button --name "ค้างนาน 1 งาน แตะเพื่อจดว่าติดอะไร ›" --exact`: dialog `ติดอะไรอยู่ (เหลือ 1)`
  for `อ่าน Deep Work` (`เปิดมา 21 วัน`). Run `control-omni click --role button --name ข้าม --exact --within "ติดอะไรอยู่ (เหลือ 1)"`:
  the dialog becomes `จดครบแล้ว` (`ไม่มีงานค้างนานที่ยังไม่ได้จด`); run `control-omni click --role button --name ปิด --exact --within จดครบแล้ว`
  to close it. No write. (Saving a reason is the stuck sheet's own recipe, not driven here.) `เริ่มใหม่`.
- **สัปดาห์หน้ามีอะไร (tile).** `control-omni click --role button --name "สัปดาห์หน้ามีอะไร" --withinRole main`:
  `สัปดาห์หน้ามีอะไรบ้าง 12 ต.ค. ถึง 18 ต.ค. นัด 1 รายการ งานครบกำหนด 1 งาน`, under `อังคาร 13 ต.ค.` the link `ทั้งวัน วันหยุดชดเชย`
  and under `พุธ 14 ต.ค.` the button `ครบ: เขียน paper`. Writes: none. `เริ่มใหม่`.
- **จัดลำดับทั้งหมด (toolbar chip).** `control-omni click --label "ข้อความถึงผู้ช่วย"`, then
  `control-omni click --role button --name "จัดลำดับทั้งหมด" --exact --within ทางลัด --withinRole toolbar`: bubble
  `จัดลำดับงานทั้งหมดให้หน่อย`, then 12 buttons from `1 ส่งรายงาน เลยกำหนดมา 1 วัน` to `12 ทำหน้าเว็บ ไม่มีเดดไลน์`. Writes: none.
- **เดือนหน้ามีอะไร (toolbar chip).** `เริ่มใหม่`, focus the box again, then the same click with `--name "เดือนหน้ามีอะไร"`:
  `เดือนหน้ามีอะไรบ้าง 1 พ.ย. ถึง 30 พ.ย. นัด 0 รายการ งานครบกำหนด 0 งาน ว่างทั้งช่วง ไม่มีงานหรือนัด`. Writes: none.
- **Plan next week (tile) and one row.** `เริ่มใหม่`, then `control-omni click --role button --name "วางแผนสัปดาห์หน้า"
  --withinRole main`. Card `แผน 12 ต.ค. ถึง 18 ต.ค.` with 7 rows (`จันทร์ 12 ต.ค. 07:00 ตอบอีเมลทุน 20 นาที`, `ซ้อม`,
  `เขียน paper`, `ทำหน้าคำนวณ`, `อ่าน Deep Work`, `ทำหน้าเว็บ`, `จองตั๋วไปเชียงใหม่`), each with `ลงแผน <task>`, the switch
  `ลง Google Calendar ด้วย` (off) and `ลงแผนทั้งหมด 7 งาน`. Run `control-omni click --role button --name "ลงแผน ตอบอีเมลทุน"
  --exact`: that row shows `img "ลงแผนแล้ว"`, the button reads `ลงแผนทั้งหมด 6 งาน`, one `PATCH` is sent, and `control-omni note`
  holds `- [ ] ตอบอีเมลทุน #รอ/พี่เอ #remind-at-scheduled 🎯 07:00 ➕ 2026-09-26 ⏳ 2026-10-12`. No calendar request.
- **Calendar switch, not now.** `control-omni click --role switch --name "ลง Google Calendar ด้วย"`: dialog `ให้ผู้ช่วยลงนัดใน
  Google Calendar` (`เพิ่มและแก้นัดใน Google Calendar`, buttons `ยกเลิก`, `ไปที่ Google เพื่ออนุญาต`). Run
  `control-omni click --role button --name ยกเลิก --exact --within "ให้ผู้ช่วยลงนัดใน Google Calendar"`: the dialog closes and
  the switch is off again (no `[checked]`).
- **Calendar switch, allow and come back.** Click the switch again, then `control-omni click --role button --name
  "ไปที่ Google เพื่ออนุญาต" --exact --within "ให้ผู้ช่วยลงนัดใน Google Calendar"`. The page returns to the same plan
  (`แผน 12 ต.ค. ถึง 18 ต.ค.` still there) and `switch "ลง Google Calendar ด้วย" [checked]`. Still no calendar request.
- **One row onto the calendar.** `control-omni click --role button --name "ลงแผน ซ้อม" --exact`: `control-omni writes` ends with
  a `PATCH` of the note then `POST /calendar/v3/calendars/primary/events`, and the note holds
  `- [ ] ซ้อม #remind-at-scheduled 🎯 08:00 ⏳ 2026-10-12`.
- **All the rest.** `control-omni click --role button --name "ลงแผนทั้งหมด"`: the button becomes `ลงแผนครบแล้ว` (disabled),
  every row has `ลงแผนแล้ว`, five more `POST .../events` appear and the note has the `⏳` dates 13 to 16 Oct for the other tasks.
- **Event appears.** Run `control-omni click --role button --name งาน --exact --within เมนูหลัก --withinRole navigation`,
  `control-omni click --role tab --name ปฏิทิน --exact`, `control-omni click --role tab --name "7 วัน" --exact`, then
  `control-omni click --role button --name "สัปดาห์ถัดไป" --exact`. `control-omni snapshot --scope main` reads `12 ถึง 18 ต.ค.`
  and holds `link "ซ้อม"` (the Google event) beside `button "ซ้อม"` (the task).
- **เลือกช่วงเอง.** Back on `#/assistant`, `control-omni click --label "ข้อความถึงผู้ช่วย"`, then click `เลือกช่วงเอง` in the
  toolbar: dialog `เลือกช่วงวัน`, both dates `2026-10-08`. Run `control-omni fill --label "ตั้งแต่วันที่" --value 2026-10-12`,
  `control-omni fill --label "ถึงวันที่" --value 2026-10-14` and `control-omni click --role button --name "ดูว่ามีอะไร"
  --exact --within "เลือกช่วงวัน"`: `ช่วงนี้มีอะไรบ้าง 12 ต.ค. ถึง 14 ต.ค. นัด 5 รายการ ...` (the seed's event plus the ones just
  added). Open it again, set 2026-10-20 to 2026-10-22 and press `วางแผนให้`: `วางแผนช่วงนี้ให้หน่อย แผน 20 ต.ค. ถึง 22 ต.ค.
  ไม่มีงานที่ยังไม่มีวัน หรือช่วงนี้ไม่มีเวลาว่างพอ`. Writes: no new line from either.
- **วางแผนเดือนนี้ (toolbar chip).** Same click with `--name "วางแผนเดือนนี้" --exact`: a plan card with `ลงแผนทั้งหมด 4 งาน`
  (the tasks the week plan did not place). Not written until `ลงแผน` is pressed.
- **Sample question to slots.** `เริ่มใหม่`, then `control-omni click --role button --name '"อยากเขียน proposal 2 ชม. ควรทำตอนไหน"'
  --exact`. The question is a bubble, the duration is read from it (`ใช้เวลาราว 2 ชั่วโมง`), `textbox "ชื่องาน"` holds
  `เขียน proposal 2 ชม.`, and `radiogroup "ช่วงเวลาที่แนะนำ"` has three radios, the first `ศ 9 08:00 ช่วงเช้า ไม่มีเวร แนะนำ
  อยู่ในช่วงสมองดีของคุณ 08:00 ถึง 11:00 ...` checked. The switch `ลง Google Calendar ด้วย` is already `[checked]` (write
  allowed above). `control-omni screenshot --path assistant/slots.png`.
- **ดูช่วงอื่น.** `control-omni click --role button --name "ดูช่วงอื่น" --exact`: the radios become three different slots
  (`จ 12 09:15 ...`, `พ 14 13:30 ...`, `อ 13 09:45 ...`).
- **ตั้งเวลาเอง.** `control-omni click --role button --name "ตั้งเวลาเอง" --exact` (under `ไม่ใช่ช่วงไหนเลย`): dialog
  `ตั้งเวลาเอง` with `วัน` and `เวลา`. Run `control-omni fill --label "วัน" --exact --value 2026-10-20 --within ตั้งเวลาเอง`,
  `control-omni fill --label "เวลา" --exact --value 14:00 --within ตั้งเวลาเอง` and
  `control-omni click --role button --name "สร้างงาน" --exact --within ตั้งเวลาเอง`. The card button reads `เพิ่มงาน + ลงปฏิทินแล้ว`;
  `control-omni note` ends `- [ ] เขียน proposal 2 ชม. #remind-at-scheduled 🎯 14:00 ➕ 2026-10-08 ⏳ 2026-10-20` and
  `control-omni writes` ends with the `PATCH` then `POST .../events`. In the Tasks calendar (7 วัน), `control-omni click --role button --name "วันนี้" --exact --withinRole main`
  then `สัปดาห์ถัดไป` twice: `19 ถึง 25 ต.ค.` has `link "เขียน proposal 2 ชม."` (and its task button).
- **Duration then ลงทั้งวัน.** `เริ่มใหม่`, click `'"ต้องไปธนาคาร พรุ่งนี้ตอนไหนดี"'`: the question
  `งานนี้น่าจะใช้เวลาประมาณเท่าไร` with the eight duration buttons. Run `control-omni click --role button --name "30 นาที" --exact`:
  the duration buttons turn disabled, `ชื่องาน` holds `ไปธนาคาร` and three slots on `ศ 9` (10:00, 13:30, 16:00) appear (no
  `ดูช่วงอื่น`: only three). Run `control-omni click --role button --name "ลงทั้งวัน" --exact --withinRole main`, then in the
  dialog `ลงทั้งวัน` press `control-omni click --role button --name "ลงทั้งวัน" --exact --within ลงทั้งวัน`. The note has
  `- [ ] ไปธนาคาร ➕ 2026-10-08 ⏳ 2026-10-09` (no reminder time) and an all-day event is added: in the Tasks calendar 7 วัน, `วันนี้` (`5 ถึง 11 ต.ค.`)
  shows `link "ไปธนาคาร"`. The calendar keeps its week while you move between pages, so press `วันนี้` first.
- **Entry from another page.** `control-omni goto '#/focus'`, `control-omni fill --role textbox --name "ถามผู้ช่วย" --value
  "ไปตัดผม สัปดาห์นี้ ควรไปตอนไหน"`, `control-omni press Enter`. The assistant opens with the question as a bubble and
  `งานนี้น่าจะใช้เวลาประมาณเท่าไร`. While the line is focused (`control-omni click --role textbox --name "ถามผู้ช่วย"`)
  `toolbar "คำถามสำเร็จรูป"` offers six presets (`วันนี้มีอะไรบ้าง` ... `เดือนหน้ามีอะไรบ้าง`); clicking
  `สัปดาห์หน้ามีอะไรบ้าง` sends it and shows the agenda card. The line is not on the assistant page itself.
- **Entry from quick add.** `เริ่มใหม่`, `control-omni goto '#/focus'`, click `เพิ่มงาน` in `เมนูหลัก`, run
  `control-omni fill --role textbox --name "งานใหม่" --value "ซื้อของขวัญ"` and
  `control-omni click --role button --name "ถามผู้ช่วยว่าควรทำตอนไหน" --exact`. The sheet closes, the assistant opens with
  the bubble `ซื้อของขวัญ` and the duration question. Nothing is added to the note.
- **เริ่มใหม่ and ตั้งค่า.** `control-omni click --role button --name "เริ่มใหม่" --exact` empties the chat and the button
  disappears. `control-omni click --role button --name ตั้งค่า --exact --withinRole main` (the page's own button, shown
  below 1000 px wide) opens the settings page.

## Gotchas

- The tiles exist only while the chat is empty; `เริ่มใหม่` brings them back. The toolbar `ทางลัด` exists only with a
  non-empty chat or a focused message box, so right after `เริ่มใหม่` it is gone until `ข้อความถึงผู้ช่วย` is clicked.
- Tile names include a sub line (`สรุปเช้านี้ เลยกำหนด 1, ...`); a substring `--name` with `--withinRole main` matches
  the tile and not the chip (the chip lives outside `main`).
- No shortcut or plan view writes anything; only `ลงแผน`, `ลงแผนทั้งหมด`, `สร้างงานในโน้ต`, `ลงทั้งวัน`, `สร้างงาน` (custom
  time), the interview save and `ยังเหมือนเดิม` do.
- The calendar switch starts on only when write permission is already given. The stand-in Google's permission page is
  instant: `ไปที่ Google เพื่ออนุญาต` leaves and returns in under two seconds with the chat kept.
- `ถาม Claude` (tile, chip and under the slots) opens claude.ai in a new tab; not driven here.
- The slots depend on the clock, the profile and the calendar; with `launch --calendar` the seed's events push slots.
- `ส่ง` is disabled until the box has text.
- Not driven: the `จำไว้ไหม?` insight card (needs a behavior log the seed does not have), the weekly review's reason
  saving in `ติดอะไรอยู่`, opening a task from a ranked row or agenda (the edit pane belongs to the task list recipe),
  `ปรับ` through to a saved change (only cancelled), `ถาม Claude`.
- Suspected product bug (driven): on `#/assistant` with an empty chat, `เพิ่มงาน` in `เมนูหลัก`, fill `งานใหม่` with
  `ซื้อตั๋วหนัง`, `ถามผู้ช่วยว่าควรทำตอนไหน`: the sheet closes but the page stays at the tiles with no question; after
  `goto '#/focus'` and back to `#/assistant` the bubble `ซื้อตั๋วหนัง` and the duration question appear. From another page
  it works at once (see the entry recipe).
