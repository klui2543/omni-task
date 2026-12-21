# โจทย์: วิดเจ็ตเลยกำหนด, โหมดง่ายแบบเลื่อนข้าง, Emoji หลายวัน, ปุ่มบนวิดเจ็ต

ภาพจำลองที่ Klui เลือก: https://claude.ai/artifact/U2mHghf923kSVi7J8z7WGf (ฉบับ 2026-12-21)
ระดับเสี่ยง (review.md ข้อ 1): กลาง ไม่มีรูปแบบข้อมูลใหม่ใน vault ทุกการเขียนใช้ทางเดิม (ติ๊กงานจากวิดเจ็ต, บันทึก Emoji ของวัน)

## คำของ Klui (คำต่อคำ)
- "I should know overdue first, maybe creating widget new one? And I like simple mode on Omni now but I also want to separate all view to slide left being on right of calendar view which main view"
- "B2, But any better idea for A?" / "Or just new widget for overdue? Few mocks" / "W1"
- "The widget hard to touch next page, and no option to insert emoji in multiselect date"
- "emoji and frame you can look in features map, can add emoji when the date is solely selected, but when multiselect can not add it all once to the selected"
- "Mock C playable not understand, and D compare D1 vs move to right corner, and the calendar widget also have this problem hard to touch and and when touch not responsive, and when touch the month should open the month in app instead"
- "C1 D3 and remove mic button from the card and notifications from the lock screen"

## ขอบเขต
1. W1: วิดเจ็ตหน้าโฮมใหม่ "เลยกำหนด" สีเข้ากับวิดเจ็ตเดิม หัว "⚠ เลยกำหนด" กับจำนวน แถวงานเลยกำหนดเรียงเก่าสุดก่อน แต่ละแถวบอก "เลย N วัน" (เลย 1 วันเขียน "เมื่อวาน" สีเหลือง นานกว่าสีแดง) วงกลมหน้าแถวแตะติ๊กเสร็จ (ใช้ทางติ๊กเดิมของวิดเจ็ตวันนี้) แตะชื่องานเปิดในแอป แถวสูงอย่างน้อย 40dp ที่ไม่พอแสดงขึ้น "อีก N งาน แตะเพื่อเปิดในแอป" ไม่มีงานขึ้น "ไม่มีงานเลยกำหนด" นิยามเลยกำหนดใช้ของเดิม (DayPlan.lateCount ตัวเดียวกับวิดเจ็ตวันนี้) ห้ามสร้างสำเนาตรรกะ
2. B2: เฉพาะโหมดง่าย (NewLook.on) แท็บงาน เปิดมาที่ปฏิทิน มุมมองอื่นเป็นหน้าถัดไปทางขวา เลื่อนซ้ายไปหา มีแถบชื่อหน้าด้านบนแตะข้ามได้ ลำดับ: ปฏิทิน, รายการ, Kanban, Matrix, Timeline (รายการคงไว้ ไม่ตัด เพราะมีอยู่วันนี้ แกน 1.1) โหมดเดิมไม่เปลี่ยน
3. C1: หน้ากรอบและ Emoji (MonthScreen) เมื่อเลือกหลายวัน มีช่อง Emoji ใต้รายการวัน หัว "Emoji ของทั้ง N วัน" แตะ Emoji ใส่ทุกวันที่เลือก (วันที่มีแล้วไม่ซ้ำ วันที่ครบ MAX_STICKERS ข้ามแล้วบอก) Emoji ที่ทุกวันมีอยู่แสดงกรอบ แตะเพื่อเอาออกจากทุกวัน พิมพ์ Emoji อื่นได้เหมือนวันเดียว กรอบยังอยู่เหมือนเดิม
4. D3: ปุ่ม ‹ › บนวิดเจ็ตวันนี้และวิดเจ็ตเดือน ย้ายไปมุมขวาล่าง พื้นที่แตะ 48dp ปุ่ม + ยังอยู่หัววิดเจ็ต บนวิดเจ็ตเดือนที่ไม่มีรายการวัน ถ้าใต้ตารางไม่เหลือที่ ปุ่ม ‹ › ไปอยู่แถวหัวเป็นกล่อง 48dp (รอ Klui ดูด้วยตา)
5. แตะชื่อเดือนบนวิดเจ็ตเดือน เปิดมุมมองเดือนของปฏิทินในแอปที่เดือนนั้น (เดือนที่วิดเจ็ตแสดงอยู่ ถ้าเป็นเดือนนี้เลือกวันนี้ ไม่งั้นเลือกวันที่ 1) โดยไม่เลื่อนลงไปรายการวัน ตารางเดือนยังอยู่บนจอ การแตะช่องวันยังเปิดพร้อมรายการวันเหมือนเดิม
6. เอาปุ่มไมค์ออกจากวิดเจ็ตวันนี้ วิดเจ็ตเดือน และการ์ดหน้าล็อก (Klui พูดถึง "the card" กับหน้าล็อก; การ์ดหน้าล็อกยังอยู่) วิดเจ็ตเพิ่มงานด่วน (Quick add) คงปุ่มไมค์ไว้ ที่ว่างที่เว้นไว้ให้ไมค์ใช้วางปุ่ม ‹ › แทน

## ไม่ทำ
- ไม่แก้เรื่องวิดเจ็ตตอบสนองช้าหลังแตะ (ต้นเหตุยังไม่รู้ ต้องหาต้นตอแยก) งานนี้ทำแค่ปุ่มใหญ่ขึ้น
- ไม่เพิ่มปุ่ม "พรุ่งนี้" หรือ "เสร็จ" แบบ A5 ไม่ทำแถบแดงบนวิดเจ็ตเดิม ไม่แตะการ์ดหน้าล็อกนอกจากเอาไมค์ออก
- ไม่ลบฟีเจอร์บันทึกเสียงในแอป (เอาออกแค่ปุ่มบนวิดเจ็ตและการ์ดหน้าล็อก)
- ไม่เปิดงานขอรวม ไม่รวมเข้าตัวหลัก
