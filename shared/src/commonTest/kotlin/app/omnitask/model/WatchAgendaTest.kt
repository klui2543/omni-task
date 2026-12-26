package app.omnitask.model

import app.omnitask.data.VaultText
import app.omnitask.notify.CalendarEvent
import app.omnitask.time.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

class WatchAgendaTest {
    // A Saturday, as in the mock the owner picked.
    private val today = LocalDate(2026, 12, 26)
    private val day = today.toEpochDays()
    private fun millis(t: LocalDateTime) = (t.date.toEpochDays() * 1440L + t.hour * 60 + t.minute) * 60_000
    private fun at(ms: Long) = (ms / 60_000).let { WatchAgenda.Spot((it / 1440).toInt(), (it % 1440).toInt()) }
    private fun time(d: Int, h: Int, m: Int = 0) = LocalDate.fromEpochDays(day + d).atTime(h, m)

    private val note = """
        - [ ] ส่งใบเบิก 🔺 📅 2026-12-24
            - ใช้ใบเสร็จตัวจริง 2 ใบ
            - ส่งที่ห้องธุรการ
            - ก้าวถัดไป: ถ่ายสำเนา
            - ![[Omni-1.webp]]
        - [ ] ต่อประกันรถ ⏳ 2026-12-25
        - [ ] จองตั๋ว 📅 2026-12-26
            - [x] เช็กวันลา
            - [ ] ถามเพื่อน
        - [ ] โทรหาหมอ #remind-at-due ⏰ 13:00 📅 2026-12-26
        - [ ] ส่งบทความ 📅 2027-01-15
        - [ ] จัดตู้เอกสาร
        - [/] รอผลเลือด 📅 2026-12-20
        - [x] เสร็จนานแล้ว 📅 2026-12-20
    """.trimIndent()

    private val events = listOf(
        CalendarEvent(1, "ประชุม", time(0, 14), time(0, 15, 30)), CalendarEvent(2, "จบแล้ว", time(0, 8), time(0, 9)),
        CalendarEvent(3, "เที่ยว", time(-1, 0), time(3, 0), allDay = true), CalendarEvent(4, "หมอฟัน", time(1, 10), time(1, 11)),
        CalendarEvent(5, "เวรดึก", time(-1, 22), time(0, 12)), CalendarEvent(6, "ไกล", time(8, 9), time(8, 10)), CalendarEvent(6, "ไกล", time(30, 9), time(30, 10)),
    )

    private fun tasks(text: String = note) = VaultText.parseFile("n", "n.md", text)
    private fun agenda(text: String = note, written: List<WatchTodo.Written> = emptyList(), about: WatchAgenda.About = WatchAgenda.About()) =
        WatchAgenda.of(events, tasks(text), written, today, today.minusDays(7), today.plusDays(92), ::millis) { about }
    private fun view(a: WatchAgenda.Agenda = agenda(), ticks: List<WatchTodo.Tick> = emptyList(), now: LocalDateTime = time(0, 10)) = WatchAgenda.View(a, ticks, millis(now), ::at)

    @Test fun everyOpenTaskAndAWeekOfEventsByDay() {
        val v = view()
        assertEquals(
            listOf(
                WatchAgenda.Group.LATE to listOf("รอผลเลือด", "ส่งใบเบิก", "ต่อประกันรถ"),
                WatchAgenda.Group.TODAY to listOf("เที่ยว", "เวรดึก", "โทรหาหมอ", "ประชุม", "จองตั๋ว"),
                WatchAgenda.Group.TOMORROW to listOf("หมอฟัน"),
                WatchAgenda.Group.NEXT to listOf("ส่งบทความ"),
                WatchAgenda.Group.NONE to listOf("จัดตู้เอกสาร"),
            ),
            v.rows.groupBy { it.group }.map { (g, r) -> g to r.map { it.item.title } },
        )
        assertEquals(11, v.left)
        // The last hour of the night shift is over at noon, by itself.
        assertFalse(view(now = time(0, 12)).rows.any { it.item.title == "เวรดึก" })
        assertEquals(listOf("เลย 6 วัน", "เลย 2 วัน", "เลย 1 วัน"), v.rows.take(3).map { v.small(it) })
        assertEquals("14:00 ถึง 15:30", v.small(v.rows.first { it.item.title == "ประชุม" }))
        assertEquals("พรุ่งนี้ 10:00 ถึง 11:00", v.small(v.rows.first { it.item.title == "หมอฟัน" }))
        assertEquals("ศ. 15 ม.ค.", v.small(v.rows.first { it.item.title == "ส่งบทความ" }))
        assertEquals("วันนี้", v.small(v.rows.first { it.item.title == "จองตั๋ว" }))
        assertEquals("ส. 26 ธ.ค. 13:00", v.full(v.rows.first { it.item.title == "โทรหาหมอ" }))
        assertEquals("เลย 2 วัน\nพฤ. 24 ธ.ค.", v.full(v.rows.first { it.item.title == "ส่งใบเบิก" }))
    }

    @Test fun theWidgetHasTheClockAndTheOverdueInTurn() {
        // The shift that runs since yesterday does not hide what is still to begin.
        // What is paused or under way is late by its date only, so it comes last.
        assertEquals(
            listOf("โทรหาหมอ", "ส่งใบเบิก", "ประชุม", "ต่อประกันรถ", "เวรดึก", "จองตั๋ว", "เที่ยว", "หมอฟัน", "ส่งบทความ", "จัดตู้เอกสาร", "รอผลเลือด"),
            view().next.map { it.item.title },
        )
        assertEquals(view().rows.size, view().next.size)
    }

    @Test fun theWeekHasEachDayPastOrFarAhead() {
        val v = view()
        assertEquals(day - 7..day + 91, v.days)
        assertEquals(listOf("เที่ยว", "จบแล้ว", "โทรหาหมอ", "ประชุม", "จองตั๋ว"), v.on(day).map { it.item.title })
        assertEquals(listOf("เที่ยว", "เวรดึก", "ต่อประกันรถ"), v.on(day - 1).map { it.item.title })
        assertEquals("22:00 ถึง ส. 26 ธ.ค. 12:00", v.small(v.on(day - 1)[1], inDay = true))
        assertEquals(listOf("ไกล"), v.on(day + 8).map { it.item.title })
        assertEquals(listOf("ไกล"), v.on(day + 30).map { it.item.title })
        assertEquals(emptyList(), v.on(day + 31))
        assertEquals(listOf(WatchDial.UNKNOWN, WatchAgenda.TASK), v.dots(day))
        // One that the list does not have still opens.
        assertEquals("อา. 3 ม.ค. 09:00 ถึง 10:00", v.full(v.find(v.on(day + 8).single().item.id)!!))
        assertNotNull(v.find("e2.${millis(time(0, 8))}"))
    }

    @Test fun theDetailsAreThoseOfTheNote() {
        val v = view()
        fun lines(title: String) = v.rows.first { it.item.title == title }.item.lines.map { it.label to it.text }
        assertEquals(
            listOf("" to "ใช้ใบเสร็จตัวจริง 2 ใบ\nส่งที่ห้องธุรการ", "ก้าวถัดไป" to "ถ่ายสำเนา", "ครบกำหนด" to "พฤ. 24 ธ.ค.", "ความสำคัญ" to "สูงสุด", "รูปแนบ" to "1 รูป ดูบนมือถือ"),
            lines("ส่งใบเบิก"),
        )
        assertEquals("งานย่อย" to "✓ เช็กวันลา\n○ ถามเพื่อน", lines("จองตั๋ว").first())
        assertFalse(v.rows.any { it.item.title == "ถามเพื่อน" })
        val a = agenda(about = WatchAgenda.About(7, "ห้อง 2", "<b>วาระ</b><br>1. ยอด &amp; แผน<ul><li>แฟ้ม</li></ul>", listOf(30, 1440), true, "งาน"))
        assertEquals(
            listOf("สถานที่" to "ห้อง 2", "รายละเอียด" to "วาระ\n1. ยอด & แผน\n- แฟ้ม", "เตือน" to "ก่อน 30 นาที\nก่อน 1 วัน", "วนซ้ำ" to "นัดซ้ำ", "ปฏิทิน" to "งาน"),
            a.items.first { it.title == "ประชุม" }.lines.map { it.label to it.text },
        )
        assertEquals("ก < ข\n\nค 😀", WatchAgenda.plain("ก < ข\r\n\r\n\r\nค 😀"))
        assertEquals(a, WatchAgenda.parse(a.render()))
    }

    @Test fun aTickMovesNoRowAndTheOldPhoneAnswerDoesNotUndoIt() {
        val v = view()
        val row = v.rows.first { it.item.title == "จองตั๋ว" }
        val ticks = WatchTodo.ticked(listOf(50, 90), emptyList(), row.todo, true, day, 10)
        assertEquals(91, ticks.single().at)
        val after = view(ticks = ticks)
        assertEquals(v.rows.map { it.item.id }, after.rows.map { it.item.id })
        assertEquals(v.left - 1, after.left)
        assertTrue(after.waiting)
        assertFalse(after.next.any { it.item.id == row.item.id })
        // One message heard it and the other not: it is kept.
        assertEquals(1, WatchTodo.ticked(listOf(50, 95), ticks, v.rows.first().todo, true, day, 10).count { it.id == row.item.id })
    }

    @Test fun aFutureOneAndARepeatingOneAreTickedInTheNoteAndTakenBack() {
        val lines = "- [ ] ส่งบทความ 📅 2027-01-15\n- [ ] รดน้ำ 🔁 every day 📅 2026-12-25\n    - หลังบ้านด้วย".lines().toMutableList()
        var kept = WatchTodo.Kept()
        fun now() = agenda(lines.joinToString("\n"), kept.written).copy(heard = kept.heard)
        fun tick(title: String, done: Boolean, at: Long) {
            val row = view(now()).rows.first { it.item.title == title && it.done != done }
            WatchTodo.hear(
                kept, WatchTodo.ticked(listOf(kept.heard), emptyList(), row.todo, done, day, at), day, { tasks(lines.joinToString("\n")) },
                write = { t, k ->
                    val before = lines.subList(t.lineIndex, if (t.recurrence != null) lines.size else t.lineIndex + 1).toList()
                    lines[t.lineIndex] = if (t.recurrence != null) t.raw.replace("12-25", "12-27") else t.raw.replace("- [ ]", "- [x]") + " ✅ 2026-12-26"
                    WatchTodo.Written(k.id, t.title, k.day, k.late, "n", "n.md", t.lineIndex, before, listOf(lines[t.lineIndex]) + before.drop(1), recurring = t.recurrence != null)
                },
                takeBack = { w -> w.before.forEachIndexed { i, l -> lines[w.index + i] = l }; true }, keep = { kept = it },
            )
        }
        val start = lines.toList()
        tick("ส่งบทความ", true, 1)
        assertTrue("- [x] ส่งบทความ" in lines[0])
        assertEquals(listOf(WatchAgenda.Group.NEXT to true), view(now()).rows.filter { it.item.title == "ส่งบทความ" }.map { it.group to it.done })
        tick("รดน้ำ", true, 2)
        // The round just done stands where it was, and the next one is tomorrow's.
        assertEquals(listOf(WatchAgenda.Group.LATE to true, WatchAgenda.Group.TOMORROW to false), view(now()).rows.filter { it.item.title == "รดน้ำ" }.map { it.group to it.done })
        assertEquals("หลังบ้านด้วย", view(now()).rows.first { it.item.title == "รดน้ำ" }.item.lines.first().text)
        // Gone from the list the day after.
        assertFalse(view(now(), now = time(1, 9)).rows.any { it.done })
        tick("รดน้ำ", false, 3)
        tick("ส่งบทความ", false, 4)
        assertEquals(start, lines)
    }

    @Test fun oneOfAnotherDayIsNotCountedForTodayWhenTakenBack() {
        val was = tasks("- [ ] ส่งบทความ 📅 2027-01-15").single()
        assertFalse(WatchTodo.isListed(was, today))
        assertTrue(WatchTodo.isListed(was.copy(due = today), today))
        val done = "- [x] ส่งบทความ 📅 2027-01-15"
        val w = WatchTodo.Written("a", "ส่งบทความ", day, 0, "n", "n.md", 0, listOf(was.raw), listOf(done), listed = false)
        assertEquals(emptyList(), WatchTodo.list(tasks(done), listOf(w), today, today.plusDays(9)))
        assertTrue(agenda(done, listOf(w)).items.single { it.task }.doneOn == day)
    }

    @Test fun todaysRoundTickedBesideAnOlderOneStaysUnderToday() {
        // Yesterday's round is still open; the line is that one's, and the tick was on today's.
        val before = "- [ ] รดน้ำ 🔁 every day 📅 2026-12-25"
        val after = "- [ ] รดน้ำ 🔁 every day 📅 2026-12-27"
        fun ticked(late: Int) = view(agenda(after, listOf(WatchTodo.Written("a", "รดน้ำ", day, late, "n", "n.md", 0, listOf(before), listOf(after), recurring = true)))).rows.single { it.done }
            .let { r -> r.group to r.item.lines.single { it.label == "ครบกำหนด" }.text }
        assertEquals(WatchAgenda.Group.TODAY to "ส. 26 ธ.ค.", ticked(0))
        assertEquals(WatchAgenda.Group.LATE to "ศ. 25 ธ.ค.", ticked(1))
        // With both dates, and with only the one it is planned for, the details move along too.
        fun days(before: String) = agenda(after, listOf(WatchTodo.Written("a", "รดน้ำ", day, 0, "n", "n.md", 0, listOf(before), listOf(after), recurring = true))).items.single { it.doneOn != null }.lines
            .filter { it.label in listOf("ครบกำหนด", "นัดทำ") }.map { it.label to it.text }
        assertEquals(listOf("ครบกำหนด" to "ส. 26 ธ.ค.", "นัดทำ" to "ศ. 25 ธ.ค."), days("- [ ] รดน้ำ 🔁 every day ⏳ 2026-12-24 📅 2026-12-25"))
        assertEquals(listOf("นัดทำ" to "ส. 26 ธ.ค."), days("- [ ] รดน้ำ 🔁 every day ⏳ 2026-12-25"))
    }

    @Test fun whatThePhoneFoldsAwayIsThereToo() {
        val text = "- [ ] ก ⛔ x1 #อ่าน ➕ 2026-12-01\n    - [ ] ข ⏰ 09:00 📅 2026-12-30\n- [ ] ค 🆔 x1"
        val a = WatchAgenda.of(emptyList(), tasks(text), emptyList(), today, today, today.plusDays(2), ::millis, kinds = listOf(CustomKind("อ่าน", "", "อ่าน"))) { WatchAgenda.About() }
        val lines = a.items.first { it.title == "ก" }.lines.associate { it.label to it.text }
        assertEquals("อ่าน", lines["ประเภท"])
        assertEquals("อ. 1 ธ.ค.", lines["วันที่สร้าง"])
        assertEquals("ค", lines["ต้องรอ"])
        assertTrue("พ. 30 ธ.ค. 09:00" in lines["งานย่อย"].orEmpty(), "$lines")
        assertEquals(null, lines["ป้าย"])
    }

    @Test fun tooMuchLosesWordsFirstThenDaysAndNeverATask() {
        val long = agenda(about = WatchAgenda.About(notes = "ก".repeat(9_000)))
        fun size(a: WatchAgenda.Agenda) = a.render().length
        fun fit(most: Int) = WatchAgenda.fit(long, { millis(LocalDate.fromEpochDays(it).atStartOfDay()) }, { it }) { size(it) <= most }
        val shorter = fit(20_000)
        assertEquals(long.until, shorter.until)
        assertTrue(shorter.items.first().cut)
        assertFalse(shorter.items.first { it.title == "ส่งใบเบิก" }.cut)
        val fewer = fit(size(long.shorter(200)) - 1)
        assertTrue(fewer.until < long.until, "${fewer.until}")
        assertEquals(long.items.filter { it.task }.map { it.id }, fewer.items.filter { it.task }.map { it.id })
        assertTrue(fewer.items.none { (it.start ?: 0) >= millis(LocalDate.fromEpochDays(fewer.until).atStartOfDay()) })
    }

    @Test fun changesWithTheNextEvent() {
        val midnight = millis(time(1, 0))
        assertEquals(2 * 3_600_000L, view(now = time(0, 10)).changesIn(midnight))
        assertEquals(30 * 60_000L, view(now = time(0, 23, 30)).changesIn(midnight))
    }

    @Test fun whatIsTappedOnTheDialIsFoundByNameAndTime() {
        val v = view()
        fun minute(d: Int, h: Int) = (day + d) * 1440L + h * 60
        assertEquals("ประชุม", v.match("ประชุม", minute(0, 14), false)?.item?.title)
        assertEquals("โทรหาหมอ", v.match("โทรหาหมอ", minute(0, 13), true)?.item?.title)
        // Over, and further ahead than the list goes, each on its own day.
        assertEquals("จบแล้ว", v.match("จบแล้ว", minute(0, 8), false)?.item?.title)
        assertEquals(listOf(millis(time(8, 9)), millis(time(30, 9))), listOf(8, 30).map { v.match("ไกล", minute(it, 9), false)?.item?.start })
        assertEquals(null, v.match("ประชุม", minute(0, 15), false))
        assertEquals(null, v.match("ประชุม", minute(0, 14), true))
    }
}
