# Projects and lists

The `โปรเจกต์` page (`โปรเจกต์/ลิสต์`): every project (a tag such as `#peddose`) as a card with its progress ring, next
task and what is late or waiting, stars and order, the tags that are not projects yet (`แท็กอื่น`), one project's own
page, and the entrances to the other two pieces of this page: Project Ygdrasil (see [ygdrasil.md](./ygdrasil.md)) and
the list notes such as Bucket list (see [lists.md](./lists.md)).

## Sub-features

- `proj-cards` each project card: `เสร็จ N%` ring, `เสร็จ x จาก y งาน`, `ถัดไป:`, `เลยกำหนด N`, `ติดรองานอื่น N`.
- `proj-star` `ติดดาว` / `เอาดาวออก` puts a project on top; kept in `omni-settings.json`.
- `proj-arrange` `จัดลำดับ` shows handles `ลากเพื่อย้าย <project>`; dragging one reorders; `เสร็จ` leaves the mode.
- `proj-others` the `แท็กอื่น` chips: `ทำ #tag เป็นโปรเจกต์` turns a plain tag into a project card.
- `proj-quit` `เลิกเป็นโปรเจกต์` on a project's page turns it back into a plain tag (task lines unchanged).
- `proj-page` one project's page: header, tabs `ภาพรวม`, `Kanban`, `Matrix`, `Timeline`, `ปฏิทิน`, the stat line, the ordered task list and `เสร็จแล้ว`.
- `proj-tick` ticking a task on the page writes `[x] ... ✅ <today>` to the note, and unlocks what waited for it.
- `proj-strict` the `ต้องทำตามลำดับ` switch: each task waits for the one above (`รองาน<ข้อ N> ก่อน`, `ล็อก`).
- `proj-reorder` drag a task handle (`ลากเพื่อเรียง <task>`) to set the owner's own order; with the switch on it rewrites the chain.
- `proj-rename` `เปลี่ยนชื่อโปรเจกต์` rewrites the tag on every line of the notes (and every branch under it).
- `proj-map` `Mind map ของโปรเจกต์`: the project's branches and tasks as a drawing, zoom, tick, untick, branch states, `+ กิ่ง`, `+ งาน`, `เปลี่ยนชื่อ`, `ลบกิ่ง`.

## How to get to it (user POV)

- Bottom bar `โปรเจกต์` (sidebar `โปรเจกต์/ลิสต์` on wide screens).
- A project card opens that project's page; `‹ กลับ` returns to the cards. A project tag on a task opens nothing.
- A project's page opens its mind map with the `Mind map ของโปรเจกต์` row; a project opened from Project Ygdrasil goes
  straight to the mind map and `‹ กลับ` returns to the tree.

## Driving it with control-omni

Preconditions:

- A fresh `launch`, `doctor` OK, `export VERIFY_OMNI_RUN=<id>`. Run every block from one fresh launch, in order (a block uses what the one before left).
- The seed has three projects (`peddose`, `งาน`, `อนาคต`), no plain tag in `แท็กอื่น`, and one list, `Bucket list`.
- Settings the page keeps (stars, order, task order, switch, branch states, project tags) land in `omni-settings.json` a
  moment after the touch: wait 3 s, then `control-omni note omni-settings.json`.

- **Open.** Run `control-omni click --role button --name โปรเจกต์ --exact`. Heading `โปรเจกต์/ลิสต์`; the card
  `เสร็จ 20% peddose เสร็จ 1 จาก 5 งาน ถัดไป: ส่งรายงานความก้าวหน้า ติดรองานอื่น 1`, then `งาน` (`เลยกำหนด 1`) and `อนาคต`; under
  `รายการ` the button `🏔️ Bucket list ทำแล้ว 0 จาก 3 ›`. `control-omni writes` prints `(no writes)`.
- **Star.** Run `control-omni click --role button --name "ติดดาว อนาคต"`. The card moves to the top and the button is
  now `เอาดาวออก อนาคต` (pressed). After 3 s `control-omni note omni-settings.json` has `"starredProjects"` with `อนาคต`
  and `"projectTags"` with `peddose`, `งาน`, `อนาคต`.
- **Arrange.** Run `control-omni click --role button --name "จัดลำดับ" --exact`. The button becomes `เสร็จ` (pressed),
  cards are disabled and each has `ลากเพื่อย้าย <name>`. Run
  `control-omni drag --role button --name "ลากเพื่อย้าย งาน" --to-role button --to-name "ลากเพื่อย้าย peddose"`
  (prints `dragged`), then `control-omni click --role button --name "เสร็จ" --exact`. The cards read `อนาคต`, `งาน`,
  `peddose`; after 3 s `omni-settings.json` has `"projectOrder": {"string": "อนาคต\nงาน\npeddose"}`. `Omni note.md` is untouched.
- **A project's page.** Run `control-omni click --role button --name "peddose เสร็จ"`. Heading `peddose`; tabs
  `ภาพรวม` (selected), `Kanban`, `Matrix`, `Timeline`, `ปฏิทิน`; buttons `เปลี่ยนชื่อโปรเจกต์` and `เลิกเป็นโปรเจกต์`; text
  `20% เสร็จแล้ว 0 เลยกำหนด 1 ติดรองานอื่น`; `ลำดับงาน 4` with `ส่งรายงานความก้าวหน้า ทำถัดไป, 9 ต.ค.`,
  `เตรียมสไลด์ประชุมทีม รอ ส่งรายงานความก้าวหน้า` with `ล็อก`, `ทำหน้าเว็บ`, `ทำหน้าคำนวณ`; `เสร็จแล้ว 1` holds `สรุป requirement`.
- **The project's own views.** Run `control-omni click --role tab --name Kanban --exact`: the tabs become `ชนิดมุมมอง`,
  the page shows `ยังไม่เริ่ม 4` with only peddose tasks and `กรอง 1`. Repeat with `Matrix` (`ด่วนและสำคัญ` holds
  `ส่งรายงานความก้าวหน้า 9 ต.ค.`), `Timeline`, `ปฏิทิน`. Then `control-omni click --role tab --name ภาพรวม --exact` returns to the overview.
  (The views themselves are described in [task-views.md](./task-views.md).)
- **Ordered, with locks.** Run `control-omni click --role switch --name "ต้องทำตามลำดับ"`; wait 3 s. The switch is
  `[checked]`; rows 2 to 4 read `รองานข้อ 1 ก่อน`, `รองานข้อ 2 ก่อน`, `รองานข้อ 3 ก่อน`, each with `ล็อก`. The note
  (`control-omni note | grep peddose`) now chains the tasks, e.g.
  `- [ ] ทำหน้าเว็บ #peddose/แอป/เว็บ 🆔 o92143 ⛔ bb`; the ids are random, check the shape: `🆔` on every task and `⛔ <id of the one above>` on all but the first.
- **Reorder by drag.** With the switch on, run
  `control-omni drag --role button --name "ลากเพื่อเรียง ทำหน้าคำนวณ" --to-role button --to-name "ลากเพื่อเรียง ทำหน้าเว็บ"`.
  The order is now `ส่งรายงานความก้าวหน้า`, `เตรียมสไลด์ประชุมทีม`, `ทำหน้าคำนวณ`, `ทำหน้าเว็บ`; after 3 s the note's
  `⛔` chain follows it (`ทำหน้าเว็บ ... ⛔ <id of ทำหน้าคำนวณ>`), and `omni-settings.json` has `"projectTaskOrder"` with
  `peddose\tส่งรายงานความก้าวหน้า...ทำหน้าเว็บ` and `"strictProjects"` with `peddose`.
- **Switch off.** Run the switch click again; wait 3 s. The text is `ปิดอยู่: ลำดับเป็นแค่คำแนะนำ ทำข้ามได้`; the `⛔` tokens on
  the three lines are gone, the `🆔` tokens stay.
- **Mind map, zoom.** Run `control-omni click --role button --name "Mind map ของโปรเจกต์"`. Heading `#peddose`; nodes
  `research 1/1`, `แอป 0/2`, `มือถือ 0/1`, `เว็บ 0/1`, root `#peddose 1/5`, tasks each with a `ติ๊กเสร็จ` ring. Take
  `control-omni screenshot --path projects/map0.png`, click `ซูมเข้า` twice (`control-omni click --role button --name ซูมเข้า`),
  screenshot `projects/map1.png` (bigger nodes, tree cut off at the right edge), click `พอดีจอ`, screenshot `projects/map2.png` (whole tree back in view). The three files differ.
- **Mind map, tick and untick.** Run `control-omni click --role checkbox --name "ติ๊กเสร็จ ทำหน้าเว็บ"`; the ring
  becomes `ยกเลิกการติ๊ก ทำหน้าเว็บ` (checked), `เว็บ 1/1`, root `#peddose 2/5`, and the note line ends `✅ 2026-10-08`. Then
  `control-omni click --role checkbox --name "ยกเลิกการติ๊ก ทำหน้าเว็บ"`: back to `ติ๊กเสร็จ`, the `✅` is gone from the note.
- **Mind map, branch state and rename.** Run `control-omni click --role button --name "แอป" --exact` (region
  `กิ่งที่เลือก` shows `กำลังทำ`, `กำลังลอง`, `เลือกแล้ว`, `พับเก็บ`, `+ กิ่ง`, `+ งาน`, `เปลี่ยนชื่อ`), then `พับเก็บ`; after 3 s
  `omni-settings.json` has `"branchStates"` with `peddose\tแอป\tPARKED`. Run
  `control-omni click --role button --name "เปลี่ยนชื่อ" --exact`, `control-omni fill --label "พิมพ์ชื่อ" --value "ซอฟต์แวร์"`,
  `control-omni click --role button --name ตกลง --exact`. The lines of both tasks now read `#peddose/ซอฟต์แวร์/เว็บ` and
  `#peddose/ซอฟต์แวร์/มือถือ`, and the parked state moved to `peddose\tซอฟต์แวร์\tPARKED`.
- **Rename the project.** Run `control-omni click --role button --name "‹ กลับ"` (to the page), then
  `control-omni click --role button --name "เปลี่ยนชื่อโปรเจกต์"`. Dialog `เปลี่ยนชื่อโปรเจกต์` with textbox `ชื่อใหม่` and a
  preview `#peddose → #peddose #peddose/… → #peddose/… แก้ 5 บรรทัดงานใน 1 ไฟล์ รวมทุก branch ลำดับงาน ดาว และสถานะ branch ย้ายตามไปด้วย`
  (`เปลี่ยนชื่อ` disabled until the name differs). Run `control-omni fill --label "ชื่อใหม่" --value "pedrx"` and
  `control-omni click --role button --name "เปลี่ยนชื่อ" --exact --within "เปลี่ยนชื่อโปรเจกต์"`. The page shows
  `เปลี่ยนชื่อเป็น #pedrx แล้ว (5 บรรทัด)` and heading `pedrx`; `control-omni note | grep pedrx` lists the 5 lines
  (`#pedrx`, `#pedrx/ซอฟต์แวร์/เว็บ`, `#pedrx/research` ...), none with `#peddose`; after 3 s `omni-settings.json` has `pedrx` in
  `projectOrder`, `projectTags`, `projectTaskOrder` and `branchStates`. `Bucket list.md` is not touched.
- **Stop being a project.** Run `control-omni click --role button --name "‹ กลับ"`, `control-omni click --role button --name "อนาคต เสร็จ"`,
  `control-omni click --role button --name "เลิกเป็นโปรเจกต์"`. The page returns to the cards with `#อนาคต เป็นแท็กธรรมดาแล้ว`;
  there is no `อนาคต` card, and `แท็กอื่น` shows `ทำ #อนาคต เป็นโปรเจกต์` (`#อนาคต 1`). `Omni note.md` still has
  `- [ ] อ่าน Deep Work #อนาคต ...`; `omni-settings.json` `projectTags` no longer has `อนาคต`.
- **Make a tag a project.** Run `control-omni click --role button --name "ทำ #อนาคต เป็นโปรเจกต์"`. The card `อนาคต` is back
  (and still starred, first); `แท็กอื่น` is gone; `projectTags` has `อนาคต` again; the note line is unchanged.
- **Proof.** `snapshot --scope main --path projects/<step>.aria.txt` after each step; `note omni-settings.json --path projects/settings.json` at the end.

## Gotchas

- The task line tokens are rewritten in TaskForge order on every write: after the switch the `🆔` of a task moves after its
  `📅`; that is the app normalizing the line, not a loss.
- A project's card count and the ring come from tasks tagged with the project or any branch under it; a done task counts in `เสร็จ x จาก y`.
- `แท็กอื่น` appears only when some tag is not a project; list tags and the list's categories never show there.
- `ตั้งค่า` on this page only opens the Settings page (narrow screens); it is not a project setting.
- The web app never writes `ชื่อโปรเจกต์.md` (the Claude-side names note): `control-omni note ชื่อโปรเจกต์.md` fails with
  `no note`. A rename changes tags in the notes and the settings file only.
- `Omni note.md` edits (tick, rename, chain) are written at once; settings changes take a moment, so read the settings note after a short wait.
- The harness `drag` moves the pointer without holding, which is enough for the handles here (`ลากเพื่อย้าย`, `ลากเพื่อเรียง`).
- The tab views of a project are the same pages as the task views with the project filter set; only their entry is driven here.
- Not driven: keyboard reordering with the arrow keys on a handle; `+ กิ่ง`, `+ งาน` and `ลบกิ่ง` in the mind map (see the covering spec in `web/tests/projects.spec.ts`); pinch zoom and Ctrl + wheel zoom (only the buttons are driven).
