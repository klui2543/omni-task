# เกณฑ์ผ่านตก

1. `gradle :shared:allTests`: `BookmarksTest`, `AgendaGroupsTest`, `ObsidianSyncTest` (ลิงก์ที่ไม่มีวัน เลยวัน หรือดูแล้ววันอื่น ไม่ขึ้น, ลบเฉพาะบรรทัดนั้น, หน้าที่เปิดอยู่ไม่กลายเป็นลิงก์อื่น, ข้อความที่ส่งมีลิงก์เต็ม)
2. `TodayWeekTest`, `MonthWidgetTest`: ลิงก์ที่ตั้งวันต่อท้ายงานของวัน ส่วนวันอื่นเหมือนเดิม
3. `BookmarkPagesTest`: หน้าแก้มีชิปแบบงาน, เลือกทั้งหมดไม่เอาลิงก์ที่ดูแล้ว, ที่คัดลอกมี URL เต็มทุกลิงก์, แถบ Obsidian เปิดเมื่อแตะเท่านั้น
4. `ObsidianPopupGuardTest` ผ่านโดยไม่แก้เทส
5. Build APK บนกิ่งเขียว รวมเทสบนอีมูเลเตอร์ และ `bash ci/guard.sh` ผ่าน
6. Klui ลองบน OPPO: ลิงก์ในวิดเจ็ต, เวลาเปิด Obsidian ล่าสุดตรงไหม, ส่งให้ Claude และวางใน Gemini
