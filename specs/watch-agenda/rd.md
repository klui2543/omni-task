# งานและนัดบนนาฬิกา (วิดเจ็ต รายการ รายละเอียด มุมสัปดาห์)

แบบงาน: สร้างใหม่ ระดับเสี่ยง: กลาง (ทางเขียนโน้ตใช้ของเดิมใน `WatchTodo.hear` ไม่เพิ่มทางเขียนใหม่)
ภาพจำลองที่ Klui เลือก (26 ธ.ค. 2569, กด "2 แถวใหญ่"): https://claude.ai/artifact/1bnRreEjVNodP4CNtXawKS

## คำของ Klui
- "Goal is to make me know everything to get all thing done from the watch"
- "task is hard to touch and I want to see all task In list not even today too"
- "Then do it to be in widget for me, and include the task on calendar in the list too, plus please sync details that note on the event and task 1:1 to be able to view details on the watch, mock"
- "Holding for prevent accidentally touch, more questions, mock first"
- "Can more? If over 7 days switch to weekly to select the date we want to see like Samsung calendar on Galaxy watch"

## ขอบเขต
- วิดเจ็ต (Tile) หัว "ต่อไป" 2 แถวใหญ่ และปุ่ม "ทั้งหมด N": สลับของวันนี้ตามเวลากับงานเลยกำหนด แตะเพื่อเปิดเท่านั้น ไม่มีทางติ๊ก
- รายการ "งานและนัด N": เลยกำหนด วันนี้ พรุ่งนี้ ถัดไป ไม่มีวันที่ งานที่เปิดอยู่ทั้งหมด และนัด 7 วันข้างหน้า นัดที่จบแล้วหายเอง
- กดค้าง 1 วินาทีติ๊ก กดค้าง 1 วินาทีเอาคืน แตะเปิดรายละเอียด เลื่อนหรือขยับแล้วไม่นับ นัดติ๊กไม่ได้
- รายละเอียดเท่ากับบนมือถือ รูปแนบบอกแค่จำนวน ดูอย่างเดียว
- มุมสัปดาห์เริ่มวันอาทิตย์ ย้อน 7 วัน ไปข้างหน้า 91 วัน แตะวัน ปัดแถบเปลี่ยนสัปดาห์ หมุนขอบทีละวัน
- ป้าย "งาน N" บนขอบหน้าปัดนับเหมือนเดิม แต่เปิดรายการใหม่

## ไม่ทำ
- แก้งานหรือนัดจากนาฬิกา รูปบนนาฬิกา ติ๊กจากวิดเจ็ต
