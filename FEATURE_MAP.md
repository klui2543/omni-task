# FEATURE_MAP.md: แผนที่หน้าจอของ Omni (ให้ AI รู้ว่าฟีเจอร์อยู่ตรงไหน เปิดอย่างไร อยู่ไฟล์ไหน)

กติกา: ทุกครั้งที่เพิ่มหรือแก้หน้าจอ ต้องอัปเดตไฟล์นี้ (แกนกลางหัวข้อ 8) แอป Android ไม่มี selector แบบเว็บ ให้ระบุด้วยข้อความบนปุ่มที่ผู้ใช้เห็น (ภาษาไทยตามโหมดใหม่) ข้อที่ยังไม่ได้เปิดของจริงดูติด [ยังไม่ยืนยัน]
ฉบับแรก 2026-11-02 เขียนจากการอ่านโค้ด ยังไม่ได้ลองบนมือถือ

แผนที่คู่กัน (มุมผู้ใช้ ขับได้จริง): `.claude/skills/verify-omni/features/` บอกว่าแต่ละฟีเจอร์ทำอะไร ผู้ใช้กดไปถึงอย่างไร และสั่ง `control-omni` ตรวจกับแอปเว็บอย่างไร ไฟล์นี้ยังเป็นแผนที่หน้าจอไปหาไฟล์โค้ด แก้หน้าจอเมื่อไร ให้แก้ทั้งสองที่ (2026-12-05)

## โครง 3 ส่วน
| ส่วน | อยู่ที่ | สร้างและเทส |
|---|---|---|
| แอป Android (Kotlin, Compose) | `app/src/main/java/app/omnitask/` (`ui/` หน้าจอ, `widget/` วิดเจ็ตและการ์ดหน้าล็อก, `notify/` เตือน, `data/` อ่านเขียน vault) | GitHub Actions `Build APK` เท่านั้น ไม่มี SDK ในเครื่อง |
| ตรรกะ vault ร่วม (KMP) | `shared/src/commonMain/kotlin/app/omnitask/` (`data/` บรรทัดงาน, `model/` แผนวัน โฟกัส เลขา โปรเจกต์, `drive/` Google Drive) | `gradle :shared:allTests` (JVM และ JS, 77 ไฟล์เทส) |
| เว็บและปลั๊กอิน Obsidian | `web/src/pages/` (Focus, Tasks, Projects, Assistant, Settings, Views) และ `obsidian/` | `npm run preview` ใน `obsidian/` |

## แถบล่างของแอป (โหมดใหม่, `ui/OmniTaskApp.kt` enum `Screen` และฟังก์ชัน `DockItem`)
| ปุ่ม | หน้าจอ | ไฟล์หลัก | ตรรกะใน shared |
|---|---|---|---|
| วันนี้ (ชื่อ โฟกัส เมื่อปิดโหมดใหม่) | แผนวันแบบไทม์ไลน์ ช่วงนอน เหตุการณ์ปฏิทิน สัปดาห์หน้า และสำรับการ์ด (ทำต่อไป ค้าง เลขาให้ตัดสิน) | `ui/FocusScreen.kt`, `ui/DayFillUi.kt`, `ui/CalendarTimeline.kt`, `ui/CardDeck.kt`, `ui/LookAheadUi.kt`, `ui/SleepUi.kt` | `model/DayPlan.kt`, `DayFill.kt`, `Planner.kt`, `NextUp.kt`, `Focus.kt`, `LookAhead.kt` |
| งาน | รายการงานทั้งหมด ค้นหา กรอง (รวมกรองตามโฟลเดอร์) แก้ไข จำมุมมองและตัวกรองล่าสุดไว้ในเครื่อง มุมมอง Timeline แสดงแผนของโปรเจกต์ที่กรอง (แถบสีม่วง จากบรรทัดช่วงแผนในไมล์สโตน) โหมดง่าย (NewLook.on): มุมมองเป็นหน้าเลื่อนข้าง ปฏิทิน (เปิดมาหน้านี้ทุกครั้งที่เข้าแท็บงาน) รายการ Kanban Matrix Timeline มีแถบชื่อหน้าแตะข้ามได้ ปฏิทินวัน/สัปดาห์และ Timeline ใช้การลากข้างของตัวเอง ให้ใช้แถบชื่อข้ามหน้า | `ui/TasksScreen.kt`, `ui/EditSheet.kt`, `ui/FilterBody.kt`, `ui/SearchResults.kt`, `ui/GanttView.kt` | `data/TaskLine.kt` (รูปแบบโทเค็นของบรรทัดงาน), `model/PlanSpans.kt` |
| + (กลาง) | เพิ่มงานเร็ว ชิปโฟลเดอร์ วันที่ กดค้าง = จดด้วยเสียง | `ui/QuickAddSheet.kt`, `ui/AddDetailPage.kt`, `ui/VoiceUi.kt` | `model/QuickAdd.kt` |
| กรอบและ Emoji (หน้าเดือน) | เลือกวัน ใส่กรอบ ใส่ Emoji วันเดียว เลือกหลายวัน: ช่อง "Emoji ของทั้ง N วัน" แตะใส่ทุกวัน (ข้ามวันที่ครบ MAX_STICKERS แล้วบอก) ตัวที่ทุกวันมีแสดงกรอบ แตะเอาออกจากทุกวัน | `ui/MonthScreen.kt` | `model/MonthMarks.kt` (`withStickerOnDays`, `withoutStickerOnDays`, `stickersOnAll`) |
| โปรเจกต์ | โฟลเดอร์และลิสต์ (ลิสต์เป็นโฟลเดอร์) ต้นไม้ Ygdrasil ย้ายงาน พับ ย้อน | `ui/ProjectsScreen.kt`, `ui/FolderUi.kt`, `ui/ListsUi.kt`, `ui/YgdrasilScreen.kt`, `ui/BranchTree.kt`, `ui/MindMap.kt` | `model/Projects.kt`, `Folders.kt`, `ListFolders.kt`, `ProjectNames.kt`, `GroupMove.kt` |
| เลขา | แชตเลขาตามคู่มือใน vault สำรับการ์ดตัดสิน โหมดทบทวน เลขาถาม ข้อเสนอโปรเจกต์ | `ui/SecretaryUi.kt`, `ui/DecisionDeck.kt`, `ui/ReviewUi.kt`, `ui/SecretaryAskUi.kt`, `ui/AssistantScreen.kt` | `model/AiAssist.kt`, `AssistantMl.kt`, `Insight.kt`, `Learned.kt` (คู่มือ: `เลขา คู่มือ.md`, `Claude log.md`, `เลขาถาม.md`) |
| เฟือง (บนหน้าวันนี้) | ตั้งค่า: บัญชี Drive ปฏิทิน การเตือน หน้าล็อก สุขภาพ หน้าการแจ้งเตือนมีรายการสิทธิ์ (แถว "แสดงเต็มจอ" ขึ้นเฉพาะตอนเปิดเตือนทาบบัตร) กล่องงาน สรุปงาน "เตือนทาบบัตรเต็มจอ" (สวิตช์ ปิดไว้ก่อน, ชิป "เตือนเข้าก่อนเวลาเข้า" 30 นาที ถึง 2 ชม., ช่อง "หรือพิมพ์เอง ... นาที" เก็บเมื่อออกจากช่อง รับ 1 ถึง 600, บรรทัดส้มเมื่ออ่านปฏิทินไม่ได้หรือไม่มีปฏิทินวันหยุด ค่าของกล่องนี้เก็บในเครื่องเท่านั้น ไม่ลง omni-settings.json) และปฏิทิน | `ui/SettingsScreen.kt`, `ui/NotifySettingsScreen.kt`, `ui/CalendarConnect.kt`, `ui/AiSettings.kt`, `HealthRationaleActivity.kt` | `model/Profile.kt` |

## นอกแอป
| ฟีเจอร์ | ไฟล์ | ผู้ใช้เห็นที่ไหน |
|---|---|---|
| วิดเจ็ตวันนี้และสัปดาห์ (แบบปฏิทิน Google) ปุ่ม ‹ › อยู่มุมขวาล่าง กล่องแตะ 48dp ปุ่ม + อยู่หัว ไม่มีปุ่มไมค์ | `widget/Widgets.kt`, `TodayWeek.kt`, `WidgetData.kt` | หน้าโฮม OPPO |
| วิดเจ็ตเลยกำหนด (รายการงานเลยกำหนด เก่าสุดก่อน เลย N วัน / เมื่อวาน วงกลมติ๊กเสร็จ แถวสูง 40dp บนพื้นยกสูง แถบซ้ายสีเดียวกับตัวเลข แถวไม่เกิน 8 อีก N งาน ไม่มีงานขึ้นข้อความว่าง) ใช้นิยามเดียวกับ `DayPlan.lateCount` ผ่าน `DayPlan.lateTasks` | `widget/OverdueWidget.kt`, `Widgets.kt` (`TickAction`, `OmniWidgets.refresh`), `model/DayPlan.kt`, `res/xml/widget_overdue.xml` | หน้าโฮม (รายการวิดเจ็ตชื่อ เลยกำหนด) |
| วิดเจ็ตเดือน แตะวัน แตะชื่อเดือนเปิดปฏิทินหลักของแอปที่เดือนนั้น ปุ่ม ‹ › มุมขวาล่าง กล่องแตะ 48dp (ถ้าตารางไม่เหลือที่ข้างล่าง ย้ายไปแถวหัว) หัวมี โหลดใหม่ ดินสอ + ไม่มีปุ่มไมค์ | `widget/MonthWidget.kt`, `MonthTapActivity.kt`, `MonthTapService.kt` | หน้าโฮม |
| การ์ดหน้าล็อก (แผนวันนี้ 4 แถว ขยายเป็นรายการวัน ไม่มีปุ่มไมค์) | `widget/LockCard.kt`, `LockCardNotifier.kt`, layout `lock_card*` | หน้าล็อก (สวิตช์ `LockCardSetting` อยู่ในแผ่นตั้งค่าแผนวันของหน้าวันนี้) |
| เตือนตามเวลา ⏰ 🎯 และนาฬิกาข้อมือ | `notify/Scheduler.kt`, `AlarmReceiver.kt`, `WatchAlarm.kt`, `WatchListener.kt` | การแจ้งเตือน |
| จอเตือนทาบบัตร (เต็มจอบนหน้าล็อก สั่นจนแตะ "ลงเวลาแล้ว" หรือ "เลื่อน N นาที" สั่นแบบนาฬิกาปลุกด้วยทั้งตอนจอเต็มและตอนเด้งเป็นแถบบนจอ จึงสั่นแม้โหมดเงียบ และสั่นใหม่เมื่อเปิดจอกลับมา, ปุ่มย้อนกลับไม่ปิดจอเตือน (ปิดได้แค่แผ่นเลื่อน), เด้งซ้ำเป็นแจ้งเตือนใหม่ จอเต็มจึงขึ้นอีกทุกครั้ง, 2 เตือนดังพร้อมกัน แตะปุ่มของอันหนึ่งแล้วจอสลับไปอีกอัน, ไม่สั่นเมื่อแจ้งเตือนขึ้นไม่ได้หรือหายไปแล้ว, ปุ่ม "เปลี่ยน" เปิดแผ่น "เลื่อนครั้งละกี่นาที", เวรทั้งวันถาม "วันนี้เลิกกี่โมง" และปุ่ม "ลงเวลาแล้ว" บนแจ้งเตือนของรอบนี้เปิดจอเต็มแทน) เตือนที่ขึ้นแล้วแต่ยังไม่แตะ ดังซ้ำทุกช่วงเลื่อน รอบงานจากงานประจำ จ. ถึง ศ. และเวร ชิ้นที่ต่อกันนับรอบเดียว | `PunchActivity.kt`, `notify/PunchAlarm.kt`, `notify/PunchStore.kt`, `notify/Scheduler.kt` (`punchAlarms`), ตรรกะ `shared/.../model/PunchClock.kt` | แจ้งเตือนช่อง "ทาบบัตร" และจอเต็ม [ยังไม่ยืนยันบนมือถือ] |

## วิธีตรวจรับที่ Klui ทำได้
- ติดตั้ง APK จากห้องแชต เปิดหน้าที่แก้ ทำตามรายการทดสอบที่ส่งคู่กันในแชต (ไฟล์ apk/test-list-<รุ่น>.md ในโฟลเดอร์โปรเจกต์ ไม่ได้อยู่ใน repo)
- ของจริงในโน้ต: เปิด `Omni note.md` ใน Obsidian ดูว่าบรรทัดงานยังอยู่ครบและรูปแบบโทเค็นไม่เพี้ยน [ยังไม่ยืนยัน ว่าทุกฟีเจอร์มีรายการนี้]
