# Quick add

The `+` in the middle of the bottom bar opens `เพิ่มงาน`: one line where the owner types a task in plain Thai (`พรุ่งนี้`,
`วันจันทร์`, `25/10`, `9:00`, `!`/`!!`/`!!!` for priority, `#tag`), with chips for the tags in use. The sheet shows
how it understood the line, then `เพิ่ม` writes it to `Omni note.md` in TaskForge token order. A `#` in the line offers
lists and tags; picking a list turns the sheet into `เพิ่มลงลิสต์` for that list note.

## Sub-features

- `add-parse` dates, times, priority and tags are read from the typed words and shown under the box.
- `add-chips` a tag chip (`#งาน`, `#peddose/แอป/เว็บ` ...) appends the tag.
- `add-write` `เพิ่ม` appends the line to `Omni note.md` with `➕ <today>`; a time becomes a `#remind-at-due ⏰` reminder.
- `add-hints` `เคยใส่กับงานแบบนี้` chips (`+ #บ้าน`, `+ เตือน 18:00`) offer what tasks like this one usually had.
- `add-when` `ถามผู้ช่วยว่าควรทำตอนไหน` hands the line to the assistant.
- `add-list` a list chip under `เลือกลิสต์หรือ Tag` turns `เพิ่ม` into `เพิ่มลงลิสต์`, shows `หมวด` chips, and writes to
  that list note instead; `ไม่ใส่ลงลิสต์` backs out.
- `add-cancel` `ยกเลิก` closes the sheet without writing.
- `add-status` opened from a Kanban column strip, the sheet says `เริ่มที่สถานะ <status>` and writes that status.
- `add-sidebar` at desktop width the same sheet opens from the sidebar `+ เพิ่มงาน`.
- `add-voice` `พูด` (and a long press on + in Android) records speech.

## How to get to it (user POV)

- Bottom bar `เพิ่มงาน` (+), from any page (phone and iPad width).
- Sidebar `+ เพิ่มงาน` at desktop width (1000 px or wider).
- Kanban column `เพิ่มงานใน <status>` (only on a folded column strip, see task-views).
- `ถามผู้ช่วยว่าควรทำตอนไหน` leaves the sheet for the assistant page.

## Driving it with control-omni

Preconditions:

- `control-omni launch --seed D-views` (iPad width, clock Thu 8 Oct 2026 09:20), `doctor` OK. The seed `D-views` is the
  default vault plus two extra tasks at the end of `Omni note.md` and a behavior log (`omni-behavior.json`) that makes
  `ซื้อของเข้าบ้าน` a task the owner usually gave `#บ้าน` and a reminder at 18:00.
- Run the steps in order; the desktop step needs its own launch.

- **Open.** Run `control-omni click --role button --name เพิ่มงาน --exact`. Dialog `เพิ่มงาน` with
  `textbox "งานใหม่"`; `เพิ่ม` is disabled (`control-omni snapshot --scope '[role=dialog]'` lists it).
- **Parse forms.** For each line run `control-omni fill --role textbox --name "งานใหม่" --value "<line>"` then
  `control-omni snapshot --scope '[role=dialog]' | grep "text:" | tail -1` (a line starting `ซื้อของ` also shows the hint chips of
  `add-hints`, so take the last `text:` line). The first words of that line are what was read:
  `ซื้อของ วันนี้` reads `วันนี้`; `ซื้อของ พรุ่งนี้` reads `พรุ่งนี้`; `ซื้อของ วันจันทร์` reads `12 ต.ค.` (the next Monday);
  `ซื้อของ 25/10` reads `25 ต.ค.`; `ซื้อของ 9:00` reads `วันนี้ เตือน 09:00`; `ซื้อของ !` reads `กลาง`;
  `ซื้อของ !!!` reads `สูงสุด`; `ซื้อของ #งาน` reads `#งาน`. The rest of that line is the fixed hint
  `วันนี้ พรุ่งนี้ วันจันทร์ 25/10 เวลา 9:00 #tag ! !! !!! ...`.
- **Type and tag.** Run `control-omni fill --role textbox --name "งานใหม่" --value "นัดหมอฟัน พรุ่งนี้ 9:00 !!"` and
  `control-omni click --role button --name "#งาน" --exact --within เพิ่มงาน`. The box reads
  `นัดหมอฟัน พรุ่งนี้ 9:00 !! #งาน`; the sheet shows `พรุ่งนี้ เตือน 09:00 #งาน สูง`. A second click on the same chip
  changes nothing.
- **Add.** Run `control-omni click --role button --name เพิ่ม --exact --within เพิ่มงาน`. The sheet closes and a notice
  `เพิ่มงานแล้ว: นัดหมอฟัน` shows (`control-omni see --text "เพิ่มงานแล้ว"`).
- **Proof in the note.** `control-omni note --path quick-add/note.md` ends with
  `- [ ] นัดหมอฟัน #งาน #remind-at-due ⏰ 09:00 ⏫ ➕ 2026-10-08 📅 2026-10-09`.
- **Priority and dates written.** Repeat open, fill, `เพิ่ม` for `ส่งเอกสาร 25/10 !`, `จองห้อง พรุ่งนี้ !!` and
  `ซื้อกาแฟ วันจันทร์ 9:00 !!! #งาน`. `control-omni note` then ends with
  `- [ ] ส่งเอกสาร 🔼 ➕ 2026-10-08 📅 2026-10-25`, `- [ ] จองห้อง ⏫ ➕ 2026-10-08 📅 2026-10-09` and
  `- [ ] ซื้อกาแฟ #งาน #remind-at-due ⏰ 09:00 🔺 ➕ 2026-10-08 📅 2026-10-12`. So `!` is 🔼, `!!` is ⏫, `!!!` is 🔺.
- **Hint chips.** Open the sheet and fill `ซื้อของเข้าบ้าน`. `group "เคยใส่กับงานแบบนี้"` shows `+ #บ้าน` and
  `+ เตือน 18:00`. Run `control-omni click --role button --name "+ #บ้าน"` and
  `control-omni click --role button --name "+ เตือน 18:00"`; the box reads `ซื้อของเข้าบ้าน #บ้าน 18:00` and the group
  is gone. `เพิ่ม` writes `- [ ] ซื้อของเข้าบ้าน #บ้าน #remind-at-due ⏰ 18:00 ➕ 2026-10-08 📅 2026-10-08` (a time with
  no day means today).
- **Cancel.** Open the sheet, fill `ร่างทิ้ง`, run `control-omni click --role button --name ยกเลิก --within เพิ่มงาน`.
  `control-omni count --role dialog` is `0` and `control-omni note` has no `ร่างทิ้ง`.
- **List mode.** Open the sheet (the draft `ร่างทิ้ง` is still in the box), fill `ถ่ายรูปเทือกเขา #`. `group "เลือกลิสต์หรือ Tag"`
  lists `🏔️ Bucket list` first, then the tags. Run `control-omni click --role button --name "Bucket list" --within เพิ่มงาน`.
  The box keeps `ถ่ายรูปเทือกเขา`, the sheet says `เพิ่มลงใน 🏔️ Bucket list`, `ไม่ใส่ลงลิสต์` and
  `group "หมวด"` (`เที่ยว`, `ประสบการณ์`) appear, the primary button reads `เพิ่มลงลิสต์`. Run
  `control-omni click --role button --name "ไม่ใส่ลงลิสต์"` to back out (the tag chips return, the button reads `เพิ่ม`), then
  fill `ถ่ายรูปเทือกเขา #` again, pick the list again, run `control-omni click --role button --name เที่ยว --exact`
  (the line becomes `เพิ่มลงใน 🏔️ Bucket list / เที่ยว`) and `control-omni click --role button --name เพิ่มลงลิสต์`.
  `control-omni note "📁 Folder/หลังบ้าน/Omni/Bucket list.md"` ends with
  `- [ ] ถ่ายรูปเทือกเขา #bucketlist #เที่ยว ➕ 2026-10-08`, and `Omni note.md` gets no new line.
- **Ask the assistant.** Open the sheet, fill `อยากไปวิ่ง ควรไปตอนไหนดี`, run
  `control-omni click --role button --name "ถามผู้ช่วยว่าควรทำตอนไหน"`. The sheet closes, the page is `ผู้ช่วย` and shows
  the line with `งานนี้น่าจะใช้เวลาประมาณเท่าไร` and duration buttons (`15 นาที` ... `ไม่รู้`). The note has no new line.
- **Desktop sidebar** (own launch: `control-omni launch --seed D-views --viewport desktop`). The navigation is a sidebar;
  run `control-omni click --role button --name "+ เพิ่มงาน"`. The same dialog `เพิ่มงาน` opens; fill, add and note proof as
  above.
- **From a Kanban column.** See `task-views.md`, step `Kanban column add`.

## Gotchas

- `เพิ่ม` exists elsewhere (settings, lists); always scope it `--within เพิ่มงาน`.
- The `text:` hint line under the box always starts with what was read, then the fixed hint; `เตือน 09:00` is a reminder time.
- A time alone (`9:00`) means today; a time with `พรุ่งนี้` is tomorrow at that time.
- The sentence is kept as a draft: after `ยกเลิก` the next open still shows it (`ร่างทิ้ง`). Clear it with `fill --value ""`
  before the next recipe. Adding or handing to the assistant clears it.
- The tag chips disappear while a list is picked and return after `ไม่ใส่ลงลิสต์`; a list item has no date or priority chips.
- List items get the list's tag and the chosen category as tags (`#bucketlist #เที่ยว`) and `➕`, never `📅`.
- `พูด` needs a microphone; not driven: this harness cannot prove voice (see the index). The long press on + is Android only.
- Hint chips need the behavior log; with the plain `default` seed there are none.
