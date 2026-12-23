# เวลาว่าง: วิดเจ็ตหน้าโฮมและแผงบนสุดของหน้าเลขา

## คำของ Klui (22 ธ.ค. 2569)
- "I want a widget to tell me that how much free time I have and when based on all you know about me"
- "1 but if that should we have a panel in the app? Might be at secretary page? On the top? And I can see daily view day by day and can see in tomorrow later and more with details which I might have more that free time than one to use it wisely, weekly view to see which day of the week is free and how long to consider which day I can deep work,and monthly to plan my day to rest"
- "Interesting, but I don't know which color is what, and day no need ใส่งาน กันไว้พัก"
- "I like the oldest one most" และเลือก "กลับไปสีอันแรก"

## ทำ
- วิดเจ็ตแบบ 1 "ตอนนี้ว่างไหม": ว่างถึงกี่โมง เหลือเท่าไร แถบเวลา ถ้าไม่ว่างบอกว่าว่างอีกทีเมื่อไร
- แผงในหน้าเลขา: แถบย่อบนสุด แตะแล้วกาง มี วัน สัปดาห์ เดือน ตามภาพจำลอง https://claude.ai/artifact/MaUkkS2vuCCow87Hqc2ppy สีเดิม ทุกสีมีชื่อกำกับ
- ตัวเลขของวิดเจ็ตกับแผงมาจากตัวคำนวณตัวเดียวใน `shared/` และตัวอ่านปฏิทินตัวเดียว

## ไม่ทำ
- ไม่มีปุ่ม ใส่งาน และ กันไว้พัก
- ไม่เขียนอะไรลงปฏิทินหรือ vault
- ไม่นับปฏิทินที่ติดป้ายว่าเป็นของคนอื่น
- ไม่หักเวลาเดินทาง กินข้าว
- ไม่รวมเข้าตัวหลักจนกว่า Klui สั่ง

## สมมติฐานที่บอก Klui แล้ว
- ไม่เดาเวลานอน (Klui 23 ธ.ค. เคาะ "ใช้ข้อมูลนอนจริงจากนาฬิกา" แทนของเดิมที่เดานอนชดเชย 4 ชม.) หลังเวรดึกแสดงช่วงนอนเฉพาะที่นาฬิกาบันทึกแล้ว ไม่มีข้อมูลก็ไม่หักเวลา ข้อมูลมาจากการอ่านของ บันทึกการวิ่งจากนาฬิกา (ต้องเปิดสวิตช์)
- วันทำงาน เวลาก่อนเข้างานไม่นับว่าว่าง
- ช่วงว่างสั้นกว่า 1 ชม. ไม่นับ
