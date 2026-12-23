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

- ว่างตรงกันกับแฟน (Klui 23 ธ.ค. "Mock 4th all" และ "เส้นสีชมพู", ภาพ https://claude.ai/artifact/5WrhJpPSMSbABCQNmJt8Nm): วันและสัปดาห์มีเส้นชมพูใต้แถบ เดือนมีเส้นชมพูบนช่องวัน และบอกเป็นคำในกล่องเขียว นับเฉพาะนัดที่มีเวลาในปฏิทินที่เปิดสวิตช์ ปฏิทินของแฟน (Klui 23 ธ.ค. กด "เพิ่มสวิตช์ ปฏิทินของแฟน" และ "ในช่องแก้ของแต่ละปฏิทิน", ภาพ https://claude.ai/artifact/SbuA4QUfx4HNRHCUZUtoKm) ป้ายชื่อเป็นอะไรก็ได้ ป้ายเดิมที่มีคำว่า แฟน ก่อนมีสวิตช์ เปิดสวิตช์ให้เอง รายการทั้งวันบอกชื่อแต่ไม่หักเวลา

## ไม่ทำ
- ไม่เดาเวลางานของแฟนที่ไม่ได้ลงปฏิทิน และไม่เดาว่าปฏิทินไหนเป็นของแฟนถ้ามีหลายเล่มที่เป็นไปได้
- ไม่มีปุ่ม ใส่งาน และ กันไว้พัก
- ไม่เขียนอะไรลงปฏิทินหรือ vault
- ไม่นับปฏิทินที่ติดป้ายว่าเป็นของคนอื่น
- ไม่หักเวลาเดินทาง กินข้าว
- ไม่รวมเข้าตัวหลักจนกว่า Klui สั่ง

## สมมติฐานที่บอก Klui แล้ว
- ไม่เดาเวลานอน (Klui 23 ธ.ค. เคาะ "ใช้ข้อมูลนอนจริงจากนาฬิกา" แทนของเดิมที่เดานอนชดเชย 4 ชม.) หลังเวรดึกแสดงช่วงนอนเฉพาะที่นาฬิกาบันทึกแล้ว ไม่มีข้อมูลก็ไม่หักเวลา ข้อมูลมาจากการอ่านของ บันทึกการวิ่งจากนาฬิกา (ต้องเปิดสวิตช์)
- วันทำงาน เวลาก่อนเข้างานไม่นับว่าว่าง
- ช่วงว่างสั้นกว่า 1 ชม. ไม่นับ

## รายการทั้งวันของแฟน (Klui 23 ธ.ค.)
Klui: "Or let me tick yes or no if not sure, mock" แล้ว "1 and can possible in widget?" ภาพ https://claude.ai/artifact/U89jMQVRC3yHjBn1gjpDRW แบบ 1
- ชื่อบอกเอง: กลับบ้าน ทริป เที่ยว ลา นับไม่ว่างทั้งวัน เวรที่ไม่ใส่เวลานับ 08:30 ถึง 16:30 จ่าย ชำระ ตัดรอบ ไม่นับ
- นอกนั้นถาม บรรทัดเดียวในแผง กดแล้วตอบครบในที่เดียว ใช่คือไม่ว่างทั้งวันนั้น แก้คำตอบได้ จำตามชื่อ ชื่อเดิมไม่ถามซ้ำ
- ระหว่างยังไม่ตอบ วันนั้นไม่ขึ้นเส้นชมพู
