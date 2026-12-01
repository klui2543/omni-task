# FEATURE_MAP.md: แผนที่หน้าจอของ Omni (ให้ AI รู้ว่าฟีเจอร์อยู่ตรงไหน เปิดอย่างไร อยู่ไฟล์ไหน)

กติกา: ทุกครั้งที่เพิ่มหรือแก้หน้าจอ ต้องอัปเดตไฟล์นี้ (แกนกลางหัวข้อ 8) แอป Android ไม่มี selector แบบเว็บ ให้ระบุด้วยข้อความบนปุ่มที่ผู้ใช้เห็น (ภาษาไทยตามโหมดใหม่) ข้อที่ยังไม่ได้เปิดของจริงดูติด [ยังไม่ยืนยัน]
ฉบับแรก 2026-11-02 เขียนจากการอ่านโค้ด ยังไม่ได้ลองบนมือถือ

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
| งาน | รายการงานทั้งหมด ค้นหา กรอง (รวมกรองตามโฟลเดอร์) แก้ไข จำมุมมองและตัวกรองล่าสุดไว้ในเครื่อง มุมมอง Timeline แสดงแผนของโปรเจกต์ที่กรอง (แถบสีม่วง จากบรรทัดช่วงแผนในไมล์สโตน) | `ui/TasksScreen.kt`, `ui/EditSheet.kt`, `ui/FilterBody.kt`, `ui/SearchResults.kt`, `ui/GanttView.kt` | `data/TaskLine.kt` (รูปแบบโทเค็นของบรรทัดงาน), `model/PlanSpans.kt` |
| + (กลาง) | เพิ่มงานเร็ว ชิปโฟลเดอร์ วันที่ กดค้าง = จดด้วยเสียง | `ui/QuickAddSheet.kt`, `ui/AddDetailPage.kt`, `ui/VoiceUi.kt` | `model/QuickAdd.kt` |
| โปรเจกต์ | โฟลเดอร์และลิสต์ (ลิสต์เป็นโฟลเดอร์) ต้นไม้ Ygdrasil ย้ายงาน พับ ย้อน | `ui/ProjectsScreen.kt`, `ui/FolderUi.kt`, `ui/ListsUi.kt`, `ui/YgdrasilScreen.kt`, `ui/BranchTree.kt`, `ui/MindMap.kt` | `model/Projects.kt`, `Folders.kt`, `ListFolders.kt`, `ProjectNames.kt`, `GroupMove.kt` |
| เลขา | แชตเลขาตามคู่มือใน vault สำรับการ์ดตัดสิน โหมดทบทวน เลขาถาม ข้อเสนอโปรเจกต์ | `ui/SecretaryUi.kt`, `ui/DecisionDeck.kt`, `ui/ReviewUi.kt`, `ui/SecretaryAskUi.kt`, `ui/AssistantScreen.kt` | `model/AiAssist.kt`, `AssistantMl.kt`, `Insight.kt`, `Learned.kt` (คู่มือ: `เลขา คู่มือ.md`, `Claude log.md`, `เลขาถาม.md`) |
| เฟือง (บนหน้าวันนี้ และบนหน้างานเมื่อเปิดโหมดเรียบ) | ตั้งค่า: บัญชี Drive ปฏิทิน (รวมปฏิทินที่เครื่องไม่แสดง อ่านจาก Google ตรง หัวกลุ่ม Google ป้ายใต้ชื่อว่า อ่านจาก Google ตรง ดูได้อย่างเดียว) การเตือน หน้าล็อก สุขภาพ แถว "อัปเดตจาก Obsidian" (เปิด Obsidian ให้ซิงก์ เมื่อกดเท่านั้น แอปไม่เปิดเองอีกแล้ว ทดสอบด้วย `ObsidianPopupGuardTest.kt`) | `ui/SettingsScreen.kt`, `ui/NotifySettingsScreen.kt`, `ui/CalendarConnect.kt`, `ui/AiSettings.kt`, `HealthRationaleActivity.kt`, `data/GoogleOnlyCalendars.kt` | `model/Profile.kt`, `model/GoogleOnly.kt` |
| โหมดเรียบ (สวิตช์ "โหมดเรียบ" ในตั้งค่า ค่าตั้งต้นปิด) | เปิดแล้ว: เปิดแอปมาเจอหน้างาน ไม่มีแถบล่าง (บนมือถือ) มีปุ่มกลม ⋯ มุมขวาล่างลอยอยู่ แตะแล้วกางแถวปุ่มไปทางซ้าย ค้นหา, ดินสอใส่กรอบและ Emoji (เฉพาะมุมมองปฏิทิน), เพิ่มงาน (แตะ เพิ่ม, กดค้าง พูด) ปุ่มค้นหากับดินสอไม่อยู่บนหัวหน้าอีก (จอกางแถบซ้ายยังอยู่ที่เดิม) ไม่มีแถบถามผู้ช่วย แถบซ้ายเหลือ + กับ งาน เฟืองบนหน้างานเข้าตั้งค่า (จอกางแถบซ้าย: เมนูแอปอยู่บนหน้างานด้วย) ย้อนกลับไปหน้างาน ปุ่มผู้ช่วยบนวิดเจ็ต แถวผู้ช่วยในตั้งค่า และถามผู้ช่วยจากเพิ่มงานเร็ว ยังเปิดหน้าผู้ช่วย แผนวันยังทำงานเบื้องหลังให้การ์ดหน้าล็อก (`DayPlanKeeper`) ปิดแล้วเหมือนเดิมทุกจุด [ยังไม่ยืนยันบนเครื่อง] | `ui/SlimMode.kt` (`SlimMode` ตัวอ่านกลาง, `Places` ตัดสินว่าแสดงหน้าไหนและปุ่มใดในถาด), `ui/SlimTray.kt` (ปุ่มลอย ⋯ และถาด), `ui/OmniTaskApp.kt`, `ui/TasksScreen.kt`, `ui/DayFillUi.kt` (`rememberDayPlan`, `DayPlanUpkeep`, `DayPlanKeeper`) | ไม่มี (เทส `app/src/test/.../ui/SlimModeTest.kt`, `SlimTrayTest.kt`) |

## นอกแอป
| ฟีเจอร์ | ไฟล์ | ผู้ใช้เห็นที่ไหน |
|---|---|---|
| วิดเจ็ตวันนี้และสัปดาห์ (แบบปฏิทิน Google) | `widget/Widgets.kt`, `TodayWeek.kt`, `WidgetData.kt` | หน้าโฮม OPPO |
| วิดเจ็ตเดือน แตะวัน | `widget/MonthWidget.kt`, `MonthTapActivity.kt`, `MonthTapService.kt` | หน้าโฮม |
| การ์ดหน้าล็อก (แผนวันนี้ 4 แถว ขยายเป็นรายการวัน) | `widget/LockCard.kt`, `LockCardNotifier.kt`, layout `lock_card*` | หน้าล็อก (สวิตช์ `LockCardSetting` อยู่ในแผ่นตั้งค่าแผนวันของหน้าวันนี้) |
| เตือนตามเวลา ⏰ 🎯 และนาฬิกาข้อมือ | `notify/Scheduler.kt`, `AlarmReceiver.kt`, `WatchAlarm.kt`, `WatchListener.kt` | การแจ้งเตือน (ไม่เตือนนัดของปฏิทินที่อ่านจาก Google ตรง เพราะแอป Google Calendar เตือนอยู่แล้ว) |
| นัดจากปฏิทินที่ Google แสดงแต่เครื่องไม่แสดง (ไม่มีในเครื่อง หรือมีแต่ซ่อน อ่านจาก Google ตรง ปฏิทินที่เครื่องแสดงอยู่แม้ปิดซิงก์ใช้ของเครื่องตามเดิมตามกติกาเดียวกับเว็บ ตอนเปิดแอปและดึงลงโหลดใหม่ เก็บสำเนาในเครื่อง ปฏิทินวันหยุดยังเป็นสีแดง) | `data/GoogleOnlyCalendars.kt`, `data/GoogleCalendarCheck.kt`, `data/CalendarReader.kt`, `shared/.../model/GoogleOnly.kt` | หน้างาน (ปฏิทิน) วิดเจ็ตวันนี้และสัปดาห์ วิดเจ็ตเดือน การ์ดหน้าล็อก [ยังไม่ยืนยันบนเครื่อง] |

## วิธีตรวจรับที่ Klui ทำได้
- ติดตั้ง APK จากห้องแชต เปิดหน้าที่แก้ ทำตามรายการทดสอบที่ส่งคู่กันในแชต (ไฟล์ apk/test-list-<รุ่น>.md ในโฟลเดอร์โปรเจกต์ ไม่ได้อยู่ใน repo)
- ของจริงในโน้ต: เปิด `Omni note.md` ใน Obsidian ดูว่าบรรทัดงานยังอยู่ครบและรูปแบบโทเค็นไม่เพี้ยน [ยังไม่ยืนยัน ว่าทุกฟีเจอร์มีรายการนี้]
