# Reminders

Tasks with `#remind-at-due ⏰ HH:mm` or `#remind-at-scheduled 🎯 HH:mm` ring while the page is open: a banner
`เตือน <งาน>` appears over every page with the time, the title and the buttons `เสร็จ`, `อีก 1 ชั่วโมง`, `พรุ่งนี้` and
`ปิด`. The `การแจ้งเตือน` card in settings has the on/off switch and `ทดสอบ`. A closed page rings nothing; Android's
alarms, the watch and the lock screen are not here.

## Sub-features

- `rem-banner` a banner per reminder that rang, kept through a reload until the owner acts on it.
- `rem-done` `เสร็จ` ticks the task in `Omni note.md` (a repeating task moves to its next date).
- `rem-snooze` `อีก 1 ชั่วโมง`, `พรุ่งนี้` put off that one reminder only; the task line keeps its time.
- `rem-dismiss` `ปิด` closes the banner without touching the task.
- `rem-switch` `เตือนตามเวลาในงาน` (on by default) is shared with Android as `notify.task`.
- `rem-test` `ทดสอบ` shows a sample banner `ทดสอบการแจ้งเตือน` (no task, so only `ปิด`).
- `rem-permission` `การแจ้งเตือนของเครื่อง` `อนุญาต`: the system's own notification.

## How to get to it (user POV)

- The banner appears by itself at the reminder's time on any page.
- `ตั้งค่า` > `การแจ้งเตือน` for the switch, the permission and `ทดสอบ`.

## Driving it with control-omni

Preconditions:

- The page's clock starts at `--now` and runs on. A reminder rings at the first look when the launch time is within one
  minute after it (a reminder that comes due while the page is open was not driven). Default seed: `control-omni launch --id X --now 2026-10-08T10:00:30+07:00` rings
  `สไลด์ประชุม` (⏰ 10:00); `--now 2026-10-08T19:30:30+07:00` rings `โทรหาแม่` (⏰ 19:30; not driven). The default clock
  09:20 rings nothing.
- For several banners at once use the seed `G-reminders` (default plus four tasks at 10:00:
  `เตือนเลื่อนหนึ่งชั่วโมง`, `เตือนเลื่อนพรุ่งนี้`, `เตือนปิดทิ้ง` as ⏰ and `เตือนตามวันเริ่ม` as 🎯 with ⏳):
  `control-omni launch --id X --now 2026-10-08T10:00:30+07:00 --seed G-reminders`.
- Order on one `G-reminders` launch: banner, `อีก 1 ชั่วโมง`, `พรุ่งนี้`, `ปิด`, Log, Survives reload, then both `เสร็จ` steps
  (a `เสร็จ` writes the note, so run it after the steps that expect `(no writes)`). Test banner and Switch can follow.
- Buttons live inside a `group "เตือน <งาน>"`: scope with `--withinRole group --within "เตือน <งาน>"`.
  (Plain `--within` looks for a dialog and times out.)

- **Banner shows.** On the `G-reminders` launch, `control-omni snapshot | grep 'group "เตือน'` lists five groups:
  `สไลด์ประชุม`, the three ⏰ ones and `เตือนตามวันเริ่ม` (🎯). Each has `10:00`, `เสร็จ`, `อีก 1 ชั่วโมง`, `พรุ่งนี้`,
  `ปิดการเตือน <งาน>`. `control-omni screenshot --path reminders/five.png`.
- **เสร็จ (⏰).** Run `control-omni click --role button --name เสร็จ --exact --withinRole group --within "เตือน สไลด์ประชุม"`
  The banner goes; `control-omni note` has
  `- [x] สไลด์ประชุม #remind-at-due ⏰ 10:00 ➕ 2026-10-01 📅 2026-10-08 ✅ 2026-10-08`, and `control-omni writes` shows one
  PATCH. The subtask `ซ้อม` stays `[ ]` (the parent was ticked with an open subtask).
- **เสร็จ (🎯).** Same on `เตือนตามวันเริ่ม`: the note line becomes
  `- [x] เตือนตามวันเริ่ม #remind-at-scheduled 🎯 10:00 ➕ 2026-10-01 ⏳ 2026-10-08 ✅ 2026-10-08`.
- **อีก 1 ชั่วโมง.** Run `control-omni click --role button --name "อีก 1 ชั่วโมง" --exact --withinRole group --within "เตือน เตือนเลื่อนหนึ่งชั่วโมง"`.
  The banner goes, the note line is unchanged (`⏰ 10:00` stays), and `control-omni writes` is still `(no writes)`.
- **พรุ่งนี้.** Same with `--name "พรุ่งนี้"` on `เตือน เตือนเลื่อนพรุ่งนี้`: banner goes, note unchanged.
- **ปิด.** Run `control-omni click --role button --name "ปิดการเตือน เตือนปิดทิ้ง"`: banner goes, note unchanged.
- **Log.** A few seconds later `control-omni notes` lists a new `omni-behavior.json`; `control-omni note omni-behavior.json`
  has one JSON line per action: `"ev":"snooze"` with `"min":60`, `"ev":"snooze"` with `"min":1440`, `"ev":"dismiss"`, and later
  `"ev":"done"`. This is the only Drive write that snooze and dismiss make.
- **Survives reload.** `control-omni reload` after the three actions: only `สไลด์ประชุม` and `เตือนตามวันเริ่ม` banners
  remain (the acted ones do not come back).
- **Test banner.** Open `ตั้งค่า`, run `control-omni click --role button --name ทดสอบ --exact`. A group
  `เตือน ทดสอบการแจ้งเตือน` shows the page time and `ทดสอบการแจ้งเตือน` (`09:20` on a default launch, `10:01` on the 10:00:30 one) with only `ปิดการเตือน ทดสอบการแจ้งเตือน`; the button turns to
  `ส่งแล้ว`. No Drive write. It survives `control-omni reload` until `ปิด`.
- **Switch.** Run `control-omni click --role switch --name "เตือนตามเวลาในงาน"`: after about 3 seconds
  `omni-settings.json` has `"notify.task": { "bool": false }`; clicking again gives `true`. With the switch off a banner
  already showing stays (driven with `สไลด์ประชุม`).

## Gotchas

- The clock runs at normal speed from `--now`, so a reminder in the future (10:00 from the 09:20 default) would take 40
  real minutes; launch just after its time instead. A snoozed reminder ringing again (`อีก 1 ชั่วโมง`, `พรุ่งนี้`) is not driven.
- Reminders only fire for a task not already done and not in a blocked chain; the first look is one minute back only, so a
  `--now` more than a minute after the reminder shows nothing.
- `อนุญาต` for the device's notification and the app badge need a real browser; not driven.
- `เสร็จ` on a task in progress ticks it even with an open subtask (see the line above); not judged a bug here.
- `omni-behavior.json` does not exist until the first reminder action; do not expect it in `notes` at launch.
