# Sign-in and sync

The owner opens Omni Task and is signed in to Google with the vault already chosen. When Google needs the owner again,
the app shows `Omni Task` with `เข้าสู่ระบบด้วย Google`, then `เลือก vault` (found automatically, or a folder browser).
Once inside, the page stays in step with the note in Drive: it reads again on `โหลดใหม่`, shows a note changed
elsewhere, refuses to tick a line that someone else changed, and offers `เลิกทำ` after a delete.

## Sub-features

- `sync-signin` signed-out page `Omni Task` with `เข้าสู่ระบบด้วย Google` and `เปลี่ยน Client ID` (the Client ID box `บันทึก`).
- `sync-signout` `ออกจากระบบ` in Settings returns to the sign-in page.
- `sync-expire` after 24 hours, or when the token runs out, the page asks again (`ครบ 24 ชั่วโมง...`, `หมดเวลาเข้าสู่ระบบ`).
- `sync-vault` `เลือก vault` lists the vaults found; `เปลี่ยน vault` reaches it from the Focus `⋮ เมนู` or Settings.
- `sync-browse` `เลือกโฟลเดอร์ vault เอง`: folder by folder from `My Drive`, `ใช้โฟลเดอร์ "<ชื่อ>" เป็น vault`, `กลับไปหน้าค้นหา`.
- `sync-reload` `⋮ เมนู` > `โหลดใหม่` (Focus), the `โหลดใหม่` pill in Settings, the `ซิงก์ล่าสุด HH:MM` button in the sidebar
  at desktop width, and the browser's own reload all read the note again.
- `sync-outside` a note edited elsewhere shows after a reload.
- `sync-stale` ticking a line changed elsewhere shows `บรรทัดนี้ถูกแก้จากที่อื่นไปแล้ว จึงโหลดใหม่ให้ ลองอีกครั้ง` and writes nothing.
- `sync-clash` banner `การแก้ที่ชนกัน` with `ทิ้ง` and `ใส่ท้ายโน้ต` for a line lost to a write in the same moment.
- `sync-undo` delete or archive shows a bar `ลบ "<งาน>" แล้ว` with `เลิกทำ` for six seconds.
- `sync-offline` `ออฟไลน์ รอส่ง N โน้ต` badge; edits wait and are sent when the network is back.

## How to get to it (user POV)

- Sign-in page: appears by itself when signed out; Settings > `บัญชี Google` > `ออกจากระบบ` brings it on purpose.
- Vault picker: Focus `⋮ เมนู` > `เปลี่ยน vault`; Settings > `เปลี่ยน vault` > `เลือกใหม่`; first sign-in with no vault chosen.
- Reload: Focus `⋮ เมนู` > `โหลดใหม่`; Settings `โหลดใหม่`; sidebar `ซิงก์ล่าสุด` button (desktop width only).
- Undo bar: tick a plain task done, `ลบ` or `เก็บเข้าคลัง` on the `เสร็จแล้ว:` bar.

## Driving it with control-omni

Preconditions:

- A fresh `launch` (default iPad size), `doctor` OK, `export VERIFY_OMNI_RUN=<id>`. Run in this order; each step builds on the one before.
  Prepare two edited copies of the note first: `control-omni note 'Omni note.md' --path sign-in-and-sync/orig.md`, then copy that
  file, rename `ทบทวนเคส` to `ทบทวนเคสแก้นอกแอป` and append `- [ ] งานจากข้างนอก ➕ 2026-10-08 📅 2026-10-08` (call it `/tmp/new.md`).

- **Outside edit, then reload.** Run `control-omni edit 'Omni note.md' --file /tmp/new.md` (prints `edited ... (version 2)`).
  The page does not change by itself. Run `control-omni click --role button --name เมนู --exact`, then
  `control-omni click --role menuitem --name โหลดใหม่ --exact` and `control-omni see --text "งานจากข้างนอก"`. Focus now lists
  `ทบทวนเคสแก้นอกแอป` and `งานจากข้างนอก`; `control-omni note 'Omni note.md'` has both lines.
- **Undo bar.** Run `control-omni click --role checkbox --name "ติ๊กเสร็จ งานจากข้างนอก" --exact`; a status bar
  `เสร็จแล้ว: งานจากข้างนอก` with `ไว้ก่อน`, `ลบ`, `เก็บเข้าคลัง` shows for 10 seconds (the bar sits outside `main`; do not
  use `--withinRole main`). Run `control-omni click --role button --name ลบ --exact`: the bar becomes `ลบ "งานจากข้างนอก" แล้ว`
  with `เลิกทำ`, and `control-omni note 'Omni note.md'` no longer has the line. Run `control-omni click --role button --name เลิกทำ --exact`:
  the line is back in the note (as the done line `- [x] งานจากข้างนอก ... ✅ 2026-10-08`).
- **Stale line.** Make a second copy of the note where `ทบทวนเคสแก้นอกแอป` is renamed `ทบทวนเคสฉบับสอง`, run `control-omni edit 'Omni note.md' --file <it>`,
  then without reloading run `control-omni click --role checkbox --name "ติ๊กเสร็จ ทบทวนเคสแก้นอกแอป" --exact`. An alert reads
  `บรรทัดนี้ถูกแก้จากที่อื่นไปแล้ว จึงโหลดใหม่ให้ ลองอีกครั้ง`, the page now lists `ทบทวนเคสฉบับสอง`, and the note still has it as `- [ ]`.
- **Vault picker.** Run `control-omni click --role button --name เมนู --exact` and `control-omni click --role menuitem --name "เปลี่ยน vault" --exact`.
  Page `เลือก vault`, text `พบไฟล์งานใน Drive แตะเพื่อเลือก`, one button `ObsidianVault ObsidianVault / 📁 Folder / หลังบ้าน / Omni`.
- **Folder browser.** Run `control-omni click --role button --name "เลือกโฟลเดอร์ vault เอง" --exact`: page `เลือกโฟลเดอร์ vault`,
  trail `My Drive` (disabled), list `📁 ObsidianVault`. `control-omni click --role button --name "📁 ObsidianVault" --exact` adds the
  trail entry `/ObsidianVault` and the button `ใช้โฟลเดอร์ "ObsidianVault" เป็น vault` and the child `📁 📁 Folder`. Click `My Drive` to go
  back up; `กลับไปหน้าค้นหา` returns to `เลือก vault`.
- **Choose it.** From the browser, open `📁 ObsidianVault` and run `control-omni click --role button --name 'ใช้โฟลเดอร์ "ObsidianVault" เป็น vault'`
  then `control-omni see --text "สวัสดี"`: Focus opens again with the same notes (`control-omni notes` unchanged).
- **Settings reload and sign out.** `control-omni goto '#/settings'`, `control-omni click --role button --name โหลดใหม่ --exact --withinRole main`
  (reads again), then `control-omni click --role button --name ออกจากระบบ --exact`. The page becomes `Omni Task` with
  `เข้าสู่ระบบด้วย Google` and `เปลี่ยน Client ID`.
- **Client ID page.** `control-omni click --role button --name "เปลี่ยน Client ID" --exact`: `Client ID` box and `บันทึก` disabled.
  `control-omni fill --label "Client ID" --value "abc.apps.googleusercontent.com"` enables it; `บันทึก` returns to the sign-in page.
- **Sign in again.** `control-omni click --role button --name "เข้าสู่ระบบด้วย Google" --exact`; the app comes back on the page the owner left
  (`ตั้งค่า`), vault already chosen: check with `control-omni snapshot | grep 'heading "ตั้งค่า"'`, since `see --text ตั้งค่า`
  first finds the hidden sidebar button.
- **Desktop reload and page reload.** From a fresh `launch --viewport desktop`: the sidebar has `button "โหลดใหม่"` reading `ซิงก์ล่าสุด` and the page time (`09:20` only within the first minute of a default launch).
  After `control-omni edit 'Omni note.md' --file <copy with one more task>`, `control-omni click --role button --name โหลดใหม่ --exact`
  shows the new task; after another edit, `control-omni reload` and `control-omni see --text <the task>` also shows it, still signed in.

## Gotchas

- The `เสร็จแล้ว:` bar disappears after 10 seconds and the undo bar after 6; commands run one at a time, so click soon after the
  tick. The bars are outside `main`.
- Ticking `ส่งรายงาน` (a task with `#งาน`) showed no `เสร็จแล้ว:` bar, while a plain task did: the bar is only for top-level tasks
  that do not belong to a project or list. Use a plain task.
- At iPad width the `ซิงก์ล่าสุด` button is not in the page (the sidebar is hidden); use `⋮ เมนู` or Settings. The folder-browser trail
  entries after the first read with a leading slash (`/ObsidianVault`).
- not driven: `sync-expire` (24 hours, token run out, `หมดเวลาเข้าสู่ระบบ`): the harness cannot move the page's clock a day ahead or edit its storage; covered by the web app's own browser tests.
- not driven: `sync-clash` banner `การแก้ที่ชนกัน` and `ทิ้ง`/`ใส่ท้ายโน้ต`: needs a write landing between Drive's version check and ours;
  the harness cannot time that (covered by the web app's own browser tests). The stale-line alert above is the closest path it can drive.
- not driven: `sync-offline` and `ออฟไลน์ รอส่ง N โน้ต`: no command to cut the stand-in Drive's network (covered by `sync.spec.ts`).
- not driven: sign-in errors (`เข้าสู่ระบบไม่สำเร็จ (...)`) and the quiet renewal: the stand-in Google always succeeds.
- Sign-out reloads the page and clears the note cache; the Client ID and vault choice are kept, so signing in lands on the app.
