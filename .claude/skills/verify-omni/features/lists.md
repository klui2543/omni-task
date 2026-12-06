# Lists

Under `รายการ` on the `โปรเจกต์` page sit the owner's list notes (Bucket list, Watch list, anything made with
`+ สร้างรายการใหม่`): a note with an icon, optional category chips and a tag, where every item is a task. A list opens to
its items (open first), an add line, a way to pull existing tasks in, and a button to delete it. Items live in the list's
own note; tasks in other notes that carry the list's tag show in it too.

## Sub-features

- `list-card` each list card `<icon> <name> ทำแล้ว x จาก y ›` under `รายการ`.
- `list-create` `+ สร้างรายการใหม่`: name, icon, `หมวดย่อย` (comma separated), `สร้าง`; a name already in use says `มีรายการชื่อนี้แล้ว`.
- `list-chips` category chips `ทั้งหมด`, `เที่ยว`, ... filter the items and decide where a new item goes.
- `list-add` the `เพิ่มรายการ` line (Enter or `เพิ่ม`) writes `- [ ] <title> #<tag> [#<category>] ➕ <today>` to the list's note.
- `list-tick` the ring ticks or un-ticks an item (`ติ๊กเสร็จ` / `ยกเลิกการติ๊ก`).
- `list-icon` `เปลี่ยนไอคอน` opens `เลือกไอคอน` and rewrites the note's icon.
- `list-include` `ดึงงานที่มีอยู่แล้วเข้ามา`: pick tasks from other notes (and a category) and give them the list's tag.
- `list-delete` `ลบรายการ` with a confirmation `ลบ <name>?`.

## How to get to it (user POV)

- Bottom bar `โปรเจกต์`, then a list card under `รายการ`; `‹ กลับ` returns.
- `+ สร้างรายการใหม่` at the end of the lists, and the list chips in quick add (see [quick-add.md](./quick-add.md)) write to a list too.
- Tapping an item's name opens the edit pane for that task (the same sheet as everywhere).

## Driving it with control-omni

Preconditions:

- A fresh `launch`, `doctor` OK, `export VERIFY_OMNI_RUN=<id>`. Run the blocks in order from one fresh launch.
- The seed has `Bucket list` (tag `bucketlist`, categories `เที่ยว`, `ประสบการณ์`): two items in its note and
  `จองตั๋วไปเชียงใหม่` in `Omni note.md` carrying `#bucketlist #เที่ยว`.
- `control-omni note 'Bucket list.md'` prints the list's note; `control-omni note` prints `Omni note.md`.

- **Open a list.** Run `control-omni click --role button --name โปรเจกต์ --exact`, then
  `control-omni click --role button --name "Bucket list"`. Heading `Bucket list`; buttons `ลบรายการ`, `เปลี่ยนไอคอน` (`🏔️`),
  chips `ทั้งหมด` (pressed), `เที่ยว`, `ประสบการณ์`, textbox `เพิ่มรายการ`, `ดึงงานที่มีอยู่แล้วเข้ามา`; items
  `จองตั๋วไปเชียงใหม่ เที่ยว, Omni note`, `วิ่งฮาล์ฟมาราธอน ประสบการณ์`, `ไปดูแสงเหนือ เที่ยว`; footer
  `เก็บใน 📁 Folder/หลังบ้าน/Omni/Bucket list.md และงานที่ติด #bucketlist ...`.
- **Category chip.** Run `control-omni click --role button --name เที่ยว --exact`. Only the two `เที่ยว` items stay
  (`วิ่งฮาล์ฟมาราธอน` goes); the chip is pressed.
- **Add under a category.** With `เที่ยว` on, run `control-omni fill --role textbox --name เพิ่มรายการ --value "ดำน้ำสิมิลัน"` and
  `control-omni press Enter`. After 2 s `control-omni note 'Bucket list.md'` ends with `- [ ] ดำน้ำสิมิลัน #bucketlist #เที่ยว ➕ 2026-10-08`.
- **Add with the button.** Run `control-omni click --role button --name ทั้งหมด --exact`,
  `control-omni fill --role textbox --name เพิ่มรายการ --value "เรียนทำขนมปัง"`,
  `control-omni click --role button --name เพิ่ม --exact --withinRole main`. The note ends with
  `- [ ] เรียนทำขนมปัง #bucketlist ➕ 2026-10-08`. `Omni note.md` has neither (`control-omni note | grep -c ดำน้ำ` prints 0).
- **Tick and un-tick.** Run `control-omni click --role checkbox --name "ติ๊กเสร็จ ไปดูแสงเหนือ"`. The list's note line becomes
  `- [x] ไปดูแสงเหนือ #bucketlist #เที่ยว ✅ 2026-10-08` and the ring is `ยกเลิกการติ๊ก ไปดูแสงเหนือ` (checked); run that to undo, the
  line returns to `- [ ] ไปดูแสงเหนือ #bucketlist #เที่ยว`. Ticking `จองตั๋วไปเชียงใหม่` changes the line in `Omni note.md` (not the list's
  note): `- [x] จองตั๋วไปเชียงใหม่ #bucketlist #เที่ยว ✅ 2026-10-08`; `ยกเลิกการติ๊ก จองตั๋วไปเชียงใหม่` undoes it.
- **Change the icon.** Run `control-omni click --role button --name เปลี่ยนไอคอน`. Dialog `เลือกไอคอน` (groups `เที่ยว`, `ดู ฟัง อ่าน`, `ชีวิต`,
  `เรียนรู้และงาน`, and `emoji ของคุณเอง`). Run `control-omni click --role button --name "✈️" --within "เลือกไอคอน"`. The dialog closes,
  the button reads `✈️`, and the note's front matter has `icon: ✈️` (`control-omni note 'Bucket list.md' | head -4`).
- **Pull tasks in.** Run `control-omni click --role button --name "ดึงงานที่มีอยู่แล้วเข้ามา"`. Dialog `ดึงงานเข้า Bucket list`
  (`งานยังอยู่ที่เดิม แค่ติด #bucketlist เพิ่ม`), search box, chips `ไม่ใส่หมวด` (pressed), `เที่ยว`, `ประสบการณ์`, a checkbox per
  open task, and `เลือกงานที่จะเพิ่ม` (disabled). Run `control-omni click --role button --name "ประสบการณ์" --within "ดึงงานเข้า Bucket list"`,
  `control-omni click --role checkbox --name "เขียน paper" --within "ดึงงานเข้า Bucket list"`, then
  `control-omni click --role button --name "เพิ่ม 1 งาน" --within "ดึงงานเข้า Bucket list"`. The page says `เพิ่ม 1 งานเข้า Bucket list แล้ว`, the item
  `เขียน paper ประสบการณ์, Omni note` appears, and `control-omni note | grep paper` shows
  `- [ ] เขียน paper #bucketlist #ประสบการณ์ 📅 2026-10-14` (the task stays in `Omni note.md`, gains the two tags).
- **Create a list.** Run `control-omni click --role button --name "‹ กลับ"`, `control-omni click --role button --name "+ สร้างรายการใหม่"`.
  Dialog `สร้างรายการใหม่` with `ชื่อรายการ`, icon groups, `emoji ของคุณเอง`, `หมวดย่อย`, and `สร้าง` disabled until there is a name. Run
  `control-omni fill --label "ชื่อรายการ" --value "หนังสืออยากอ่าน"`, `control-omni click --role button --name "📚" --within "สร้างรายการใหม่"`,
  `control-omni fill --label "หมวดย่อย" --value "นิยาย, ธุรกิจ"`, `control-omni click --role button --name สร้าง --exact --within "สร้างรายการใหม่"`.
  After 3 s `control-omni notes` lists `หนังสืออยากอ่าน.md` and `control-omni note 'หนังสืออยากอ่าน.md'` is
  `---`, `omni-list: true`, `icon: 📚`, `categories: นิยาย, ธุรกิจ`, `tag: หนังสืออยากอ่าน`, `---`, `# หนังสืออยากอ่าน`. The card
  `📚 หนังสืออยากอ่าน ทำแล้ว 0 จาก 0 ›` is under `รายการ`.
- **Name already used.** Run `control-omni click --role button --name "+ สร้างรายการใหม่"`, fill `ชื่อรายการ` with `Bucket list`, click `สร้าง` as above.
  The page says `มีรายการชื่อนี้แล้ว` and no second note is made.
- **Add to the new list.** Run `control-omni click --role button --name "หนังสืออยากอ่าน ทำแล้ว"` (text `ยังว่างอยู่ เพิ่มสิ่งแรกได้เลย`),
  `control-omni click --role button --name นิยาย --exact`, `control-omni fill --role textbox --name เพิ่มรายการ --value "Dune"`, `control-omni press Enter`.
  The note ends `- [ ] Dune #หนังสืออยากอ่าน #นิยาย ➕ 2026-10-08`.
- **Delete, cancel first.** Run `control-omni click --role button --name "ลบรายการ"`. Alert dialog `ลบ หนังสืออยากอ่าน?`:
  `ลบไฟล์ หนังสืออยากอ่าน.md พร้อม 1 รายการในนั้น (ไปอยู่ในถังขยะของ Google Drive)`. Run `control-omni click --role button --name ยกเลิก --exact`;
  `control-omni notes` still lists the note.
- **Delete.** Run `control-omni click --role button --name "ลบรายการ"` then `control-omni click --role button --name ลบ --exact`.
  The page returns to the cards with `ลบ หนังสืออยากอ่าน แล้ว`, the card is gone, `control-omni notes` no longer lists the note, and
  `control-omni writes` ends with `PATCH /drive/v3/files/<id>?supportsAllDrives=true` (the trash call).
- **Delete a list that holds a pulled task.** Create the list again as above, open it, pull `อ่าน Deep Work` in with chip `ธุรกิจ`
  (the line in `Omni note.md` becomes `- [ ] อ่าน Deep Work #อนาคต #หนังสืออยากอ่าน #ธุรกิจ ➕ 2026-09-17`). `ลบรายการ` now also says
  `งานที่ดึงมาจากโน้ตอื่น 1 งานจะอยู่ที่เดิม แค่เอา #หนังสืออยากอ่าน ออก`. After `ลบ` the line is
  `- [ ] อ่าน Deep Work #อนาคต #ธุรกิจ ➕ 2026-09-17`.
- **Proof.** `snapshot --scope main --path lists/<step>.aria.txt` and `note 'Bucket list.md' --path lists/bucket.md` after each step.

## Gotchas

- The list card count mixes the list's note and tagged tasks from other notes: it was `ทำแล้ว 0 จาก 3` at the start (2 in the note plus 1 tagged).
- The delete dialog is an alert dialog: `--within` (which looks for a plain dialog) does not find it; click `ยกเลิก` and `ลบ` by name with `--exact`.
- Deleting a list removes only the list's own tag from pulled tasks; the category tag it was pulled under (`#ธุรกิจ`) stays and then appears as a plain tag, `ทำ #ธุรกิจ เป็นโปรเจกต์`, under `แท็กอื่น`.
- `เพิ่ม` here is the `+` button next to the line (accessible name `เพิ่ม`); scope it `--withinRole main`, since other sheets have a `เพิ่ม` too.
- Enter on the line adds the item; the line is empty and the button disabled until something is typed.
- The first time the lists are opened on a device with no list note in the vault, the app writes two starter lists; the seed has `Bucket list`, so this is not driven (not driven: needs a seed with no list note).
- Not driven: typing an own emoji in `emoji ของคุณเอง`, the search box inside `ดึงงานเข้า`, opening an item's edit pane from a list.
