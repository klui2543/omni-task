# Project Ygdrasil

`Project Ygdrasil` is every project drawn as one tree: the trunk `Ygdrasil`, a branch per project (`#peddose`), branches under
it (`แอป`, `เว็บ`), and each task as a ring with its title at the end. The owner filters it, zooms it, ticks tasks from
it, sees which task waits for which, and gives tasks with no project a home from the tray `ยังไม่มีบ้าน`. It is the web
twin of the drawing in Obsidian; the Obsidian drawing page itself is not reachable here (see the index).

## Sub-features

- `yg-tree` trunk, projects, branches and tasks; header `N โปรเจกต์, M งาน, งานที่รอกัน K เส้น`; `เปิด <task>` opens the edit pane.
- `yg-links` `ซ่อนเส้นงานที่รอกัน` / `แสดงเส้นงานที่รอกัน` toggles the lines for tasks that wait on another.
- `yg-zoom` `ซูมเข้า`, `ซูมออก`, `พอดีจอ` (and pinch or Ctrl + wheel, not driven).
- `yg-filter` `ตัวกรอง` panel: quick filters, more filters, switches only the tree has; the count `ตัวกรอง (N)`; `ล้างทั้งหมด`; kept for the next visit.
- `yg-tick` the ring on a task ticks it from the tree.
- `yg-select` tapping a project or branch shows its region `กิ่งที่เลือก` (`+ กิ่ง`, `+ งาน`, `เปิด Mind map`, fold buttons).
- `yg-tray` the tray `ยังไม่มีบ้าน N` (`งานที่ยังไม่มีบ้าน`): tasks with no project, grouped by their first tag, sorted, `ดูอีก N งาน`, `ตั้งเป็นโปรเจกต์` for a tag group.
- `yg-home` the picker `ย้ายไปไว้ที่` for one tray task: `มีอยู่แล้ว`, `สร้างโปรเจกต์หลัก`, `สร้างกิ่งย่อย`, with a before and after line.
- `yg-drag` hold and drag a task, a branch or a whole project onto another to move its tag (not reliably drivable, see Gotchas).

## How to get to it (user POV)

- `โปรเจกต์` page, the row `Project Ygdrasil ทุกโปรเจกต์ในต้นไม้เดียว ...` (hidden while `จัดลำดับ` is on).
- A project's mind map opened from the tree (`เปิด Mind map`) returns to the tree with `‹ กลับ`.
- `‹ กลับ` in the tree returns to the `โปรเจกต์` cards.

## Driving it with control-omni

Preconditions:

- A fresh `launch`, `doctor` OK, `export VERIFY_OMNI_RUN=<id>`. Run the blocks in order from one fresh launch.
- Start on the cards: `control-omni click --role button --name โปรเจกต์ --exact`.

- **Open.** Run `control-omni click --role button --name "Project Ygdrasil"`. Heading `Project Ygdrasil`; text
  `3 โปรเจกต์, 6 งาน, งานที่รอกัน 1 เส้น`; buttons `ยังไม่มีบ้าน 7`, `ตัวกรอง`; nodes `#peddose 1/5`, `แอป 0/2`, `เว็บ 0/1`,
  `มือถือ 0/1`, `research 1/1`, `#งาน 0/1`, `#อนาคต 0/1`, trunk `Ygdrasil 6`; region `กิ่งที่เลือก` with `กางทั้งหมด`,
  `พับทุกโปรเจกต์`, `ซ่อนเส้นงานที่รอกัน` (pressed).
- **Zoom.** `control-omni screenshot --path ygdrasil/z0.png`, then `control-omni click --role button --name ซูมเข้า` twice,
  `screenshot z1.png` (bigger, part off screen), `control-omni click --role button --name ซูมออก`, `screenshot z2.png`,
  `control-omni click --role button --name พอดีจอ`, `screenshot z3.png`. The four files differ; z3 shows the whole tree.
- **Wait lines.** Run `control-omni click --role button --name "ซ่อนเส้นงานที่รอกัน"`: the header drops
  `งานที่รอกัน 1 เส้น` and the button reads `แสดงเส้นงานที่รอกัน`; click it again to bring the line back.
- **Filter.** Run `control-omni click --role button --name ตัวกรอง --exact`: region `ตัวกรอง` with `ฉัน`, `Claude`,
  `วันนี้`, `เลยกำหนด`, and `ตัวกรองเพิ่มเติม`. Run `control-omni click --role button --name เลยกำหนด --exact`: header
  `1 โปรเจกต์, 1 งาน`, button `ตัวกรอง (1)`. Run `control-omni click --role button --name "ล้างทั้งหมด"`, then
  `control-omni click --role button --name "ตัวกรองเพิ่มเติม"` (groups `ประเภทงาน`, `วันที่`, `ความสำคัญ`, `สถานะ`, `Tag`,
  and `เฉพาะ Ygdrasil` with switches `ติดรองานอื่น`, `แสดงงานที่พักไว้`, `รวมกิ่งที่พับเก็บ`, `เฉพาะโปรเจกต์ติดดาว`), and
  `control-omni click --role switch --name "ติดรองานอื่น"`: header `1 โปรเจกต์, 1 งาน, งานที่รอกัน 1 เส้น`, only
  `เตรียมสไลด์ประชุมทีม` is left.
- **Filter is kept.** Run `control-omni click --role button --name "‹ กลับ"` and `control-omni click --role button --name "Project Ygdrasil"`:
  the header is still `1 โปรเจกต์, 1 งาน, งานที่รอกัน 1 เส้น` with `ตัวกรอง (1)`. Run
  `control-omni click --role button --name "ตัวกรอง (1)"` and `control-omni click --role button --name "ล้างทั้งหมด"`: `3 โปรเจกต์, 6 งาน, งานที่รอกัน 1 เส้น`.
- **Tick from the tree.** Run `control-omni click --role checkbox --name "ติ๊กเสร็จ ส่งรายงานความก้าวหน้า"`. After 3 s
  `control-omni note` has `- [x] ส่งรายงานความก้าวหน้า #peddose 🆔 aa ⏫ ➕ 2026-10-01 📅 2026-10-09 ✅ 2026-10-08`; the tree reads
  `3 โปรเจกต์, 5 งาน` and `#peddose 2/5`.
- **Open the tray.** Run `control-omni click --role button --name "ยังไม่มีบ้าน"`. Region `งานที่ยังไม่มีบ้าน`: `ยังไม่มีบ้าน 7`,
  sort buttons `ใกล้กำหนด` (pressed), `เก่าสุด`, `ก ถึง ฮ`, group `▾ ไม่มี tag 7`, rows `ย้าย ทบทวนเคส`, `ย้าย สไลด์ประชุม`,
  `ย้าย โทรหาแม่`, `ย้าย ซื้อนม`, `ย้าย เขียน paper` and `ดูอีก 2 งาน`; `ปิดถาด` closes it.
- **Give a task a home (existing).** Run `control-omni click --role button --name "ย้าย ซื้อนม"`: dialog `ย้ายไปไว้ที่`
  with tabs `มีอยู่แล้ว`, `สร้างโปรเจกต์หลัก`, `สร้างกิ่งย่อย`, tag chips, and before and after lines (`หลัง` reads
  `เลือกที่ไปก่อน`). Run `control-omni click --role button --name "#peddose/แอป/เว็บ" --exact --within "ย้ายไปไว้ที่"`: `หลัง`
  reads `- [ ] ซื้อนม #peddose/แอป/เว็บ 🔁 every day ➕ 2026-10-01 📅 2026-10-08`. Run
  `control-omni click --role button --name "ย้าย" --exact --within "ย้ายไปไว้ที่"`. The page says `ย้าย "ซื้อนม" ไป #peddose/แอป/เว็บ แล้ว`, the tray
  count is `6`, and the note line is exactly the `หลัง` line.
- **Give a task a home (new project).** Run `control-omni click --role button --name "ย้าย เขียน paper"`,
  `control-omni click --role tab --name "สร้างโปรเจกต์หลัก"`, `control-omni fill --label "ชื่อโปรเจกต์ใหม่" --value "งานวิจัย"`. `หลัง` reads
  `- [ ] เขียน paper #งานวิจัย 📅 2026-10-14` with `โปรเจกต์ใหม่ในต้นไม้`. Run `control-omni click --role button --name "สร้างแล้วย้าย"`:
  `ย้าย "เขียน paper" ไป #งานวิจัย แล้ว`, header `4 โปรเจกต์, 7 งาน`, node `#งานวิจัย 0/1`, the note has the new tag, and after 3 s
  `omni-settings.json` `projectTags` has `งานวิจัย`.
- **Give a task a home (new branch).** Run `control-omni click --role button --name "ย้าย โทรหาแม่"`,
  `control-omni click --role tab --name "สร้างกิ่งย่อย"`, `control-omni click --role button --name "#งานวิจัย" --exact --within "ย้ายไปไว้ที่"`,
  `control-omni fill --label "ชื่อกิ่งใหม่" --value "ร่าง"`. `หลัง` reads
  `- [ ] โทรหาแม่ #งานวิจัย/ร่าง #remind-at-due ⏰ 19:30 ➕ 2026-10-01 📅 2026-10-08`. Run `control-omni click --role button --name "สร้างแล้วย้าย"`:
  `ย้าย "โทรหาแม่" ไป #งานวิจัย/ร่าง แล้ว`, a node `ร่าง 0/1`, header `4 โปรเจกต์, 8 งาน`, the note line as shown.
- **Select a project, open its mind map.** Run `control-omni click --role button --name "#peddose" --exact`: region
  `กิ่งที่เลือก` gains `เปิด Mind map`. Run `control-omni click --role button --name "เปิด Mind map"`: heading `#peddose`
  (the mind map, see [projects.md](./projects.md)); `control-omni click --role button --name "‹ กลับ"` returns to the tree.
- **A tag group becomes a project.** Run `control-omni click --role button --name "‹ กลับ"`,
  `control-omni click --role button --name "งาน เสร็จ"`, `control-omni click --role button --name "เลิกเป็นโปรเจกต์"` (so `#งาน` is a plain tag),
  `control-omni click --role button --name "Project Ygdrasil"`, `control-omni click --role button --name "ยังไม่มีบ้าน"`. The tray now has a group
  `▾ #งาน 1` with `ตั้งเป็นโปรเจกต์` and the row `ย้าย ส่งรายงาน`. Run `control-omni click --role button --name "ตั้งเป็นโปรเจกต์"`:
  `#งาน เป็นโปรเจกต์แล้ว` and the node `#งาน 0/1` is back on the tree. No task line changes.
- **Proof.** `snapshot --scope main --path ygdrasil/<step>.aria.txt` after each step.

## Gotchas

- A ticked task leaves the tree at once (the done task is no longer a tree task; `#peddose 2/5` still counts it); un-ticking is done from the project's mind map or page, not here.
- The tray hides under the tree: close it (`ปิดถาด`) before touching nodes it covers.
- The filter panel is closed on return but its choices stay: `ตัวกรอง (N)` shows how many are on, and `ล้างทั้งหมด` exists only while the panel is open.
- The filter state is kept on the device; nothing is written to the vault for it (`control-omni writes` shows only the notes' own writes).
- Not driven, `yg-drag`: `control-omni drag --role button --name "เปิด เขียน paper" --to-role button --to-name "#อนาคต"` prints
  `dragged` but the tree does not take a mouse drag reliably (one try in three moved the task; after the harness's drag
  was changed to a held press on 2026-12-06, three tries moved nothing) [cause not found]; do not use it as proof.
  Dragging a whole project onto another did not move anything (`#งานวิจัย` onto `#อนาคต`).
- Not driven: pinch or Ctrl + wheel zoom, `+ กิ่ง` and `+ งาน` from the tree, `กางทั้งหมด` and `พับทุกโปรเจกต์`, the `เรียง` sort buttons and `ดูอีก N งาน`, a task held in the tray and dragged to a node.
