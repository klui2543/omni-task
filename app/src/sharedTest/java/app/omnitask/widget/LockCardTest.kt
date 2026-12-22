package app.omnitask.widget

import app.omnitask.data.TaskLine
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import app.omnitask.time.*
import org.junit.Assert.assertEquals
import org.junit.Test

/** The lock-screen card: today's widget rows without what is over, at most four, "more" for the rest. */
class LockCardTest {
    private val day = LocalDate(2026, 10, 31)
    private fun ev(t: String, past: Boolean = false) = TodayWeek.Row.Event(t, "11:00", null, past)
    private fun todo(t: String, done: Boolean = false) =
        TodayWeek.Row.Todo(TaskLine.parse("- [${if (done) "x" else " "}] $t")!!, "", late = false)
    private val now = TodayWeek.Row.Now(LocalTime(14, 0))

    private fun titles(c: LockCard.Card) = c.rows.map {
        when (it) { is TodayWeek.Row.Event -> it.title; is TodayWeek.Row.Todo -> it.task.title; is TodayWeek.Row.Now -> "NOW"; is TodayWeek.Row.Link -> it.link.title }
    }

    @Test fun pastEventsAndDoneWorkAreLeftOut() {
        val c = LockCard.card(TodayWeek.Day(day, listOf(ev("เวร", past = true), todo("เสร็จแล้ว", done = true), now, ev("ร้านยา"), todo("ไปรับบัตร"))))
        assertEquals(listOf("NOW", "ร้านยา", "ไปรับบัตร"), titles(c))
        assertEquals(0, c.more)
    }

    @Test fun moreThanFourRowsFoldIntoMore() {
        val rows = listOf(now) + (1..7).map { ev("งาน$it") }
        val c = LockCard.card(TodayWeek.Day(day, rows))
        assertEquals(listOf("NOW", "งาน1", "งาน2", "งาน3", "งาน4"), titles(c))
        assertEquals(3, c.more)
    }

    @Test fun nowLineAfterTheCutIsDropped() {
        val rows = (1..5).map { ev("งาน$it") } + now
        val c = LockCard.card(TodayWeek.Day(day, rows))
        assertEquals(listOf("งาน1", "งาน2", "งาน3", "งาน4"), titles(c))
        assertEquals(1, c.more)
    }

    // CONTROL: LockCard.card did not change; this only pins that a running event is kept like any other.
    @Test fun anEventHappeningNowStaysWithItsLine() {
        val shop = TodayWeek.Row.Event("ร้านยาโลตัส", "11:00 ถึง 20:00", null, past = false, run = 0.26f)
        val c = LockCard.card(TodayWeek.Day(day, listOf(ev("เวร", past = true), shop, todo("ไปรับบัตร"))))
        assertEquals(listOf(shop), c.rows.take(1))
        assertEquals(listOf("ร้านยาโลตัส", "ไปรับบัตร"), titles(c))
    }

    @Test fun anEmptyDayKeepsOnlyTheNowLine() {
        val c = LockCard.card(TodayWeek.Day(day, listOf(ev("จบแล้ว", past = true), now)))
        assertEquals(listOf("NOW"), titles(c))
    }

    /**
     * Real case (owner, 2026-10-31 19:58): the folded card's headline was "ไปรับบัตรเปนเพื่อนพี่กาน", an all-day
     * event of the calendar "เบบี้รักยิ้ม". With way ค the card holds only the owner's own.
     */
    @Test fun anotherPersonsCalendarIsLeftOffTheCard() {
        val partner = 5L
        fun e(id: Long, t: String, a: String, b: String, cal: Long, allDay: Boolean = false) = app.omnitask.notify.CalendarEvent(
            id, t, kotlinx.datetime.LocalDateTime.parse(a), kotlinx.datetime.LocalDateTime.parse(b), allDay = allDay, calendarId = cal,
        )
        val events = listOf(
            e(1, "ไปรับบัตรเปนเพื่อนพี่กาน", "2026-10-31T00:00", "2026-11-01T00:00", partner, allDay = true),
            e(2, "กินข้าวกับที่บ้าน", "2026-10-31T21:00", "2026-10-31T21:30", partner),
            e(3, "ร้านยาโลตัส", "2026-10-31T11:00", "2026-10-31T21:00", 1),
        )
        val now = kotlinx.datetime.LocalDateTime.parse("2026-10-31T19:58")
        val c = LockCard.card(LockCard.today(day, now, emptyList(), events, { it == partner }) { null })
        assertEquals(listOf("ร้านยาโลตัส"), titles(c).filter { it != "NOW" })
        // As before the change (nothing counted as another person's): their all-day event led the card.
        val before = LockCard.card(LockCard.today(day, now, emptyList(), events, { false }) { null })
        assertEquals("ไปรับบัตรเปนเพื่อนพี่กาน", titles(before).first())
    }

    /**
     * Real case (owner, 2026-11-01 18:35): the card said "ไม่มีอะไรเหลือวันนี้" while the today page had "กินข้าว พัก"
     * on and two late tasks put at 20:15 and 21:30. From the page's plan (way ก) the card has them.
     */
    @Test fun theCardFollowsTheTodayPagesPlan() {
        val d = LocalDate(2026, 11, 1)
        fun m(h: Int, mm: Int) = h * 60 + mm
        val copy = app.omnitask.model.LockPlan.Copy(
            d,
            listOf(
                app.omnitask.model.LockPlan.Slot("ตื่น", m(9, 59), null, card = false),
                app.omnitask.model.LockPlan.Slot("กินข้าว พัก", m(18, 35), m(19, 20), card = false),
                app.omnitask.model.LockPlan.Slot("เขียนถ้อยคำ", m(20, 15), m(20, 30), card = true, ident = "a"),
                app.omnitask.model.LockPlan.Slot("ปรับระบบ", m(21, 30), m(22, 15), card = true, ident = "b"),
                app.omnitask.model.LockPlan.Slot("นอน", m(22, 45), null, card = false),
            ),
        )
        val at = kotlinx.datetime.LocalDateTime.parse("2026-11-01T18:40")
        val day = LockCard.fromPlan(copy, at, emptySet(), 7)
        assertEquals(listOf("กินข้าว พัก", "เขียนถ้อยคำ", "ปรับระบบ", "นอน"), titles(LockCard.card(day)))
        val run = day.rows.first() as TodayWeek.Row.Event
        assertEquals("18:35 ถึง 19:20", run.time)
        assertEquals(5f / 45f, run.run!!, 0.001f)
        // Work shows when it starts, as the mock; bed has no end.
        assertEquals(listOf("20:15", "21:30", "22:45"), day.rows.drop(1).filterIsInstance<TodayWeek.Row.Event>().map { it.time })
        // Between blocks the red line stands before what is next; ticked work is gone.
        val later = LockCard.fromPlan(copy, kotlinx.datetime.LocalDateTime.parse("2026-11-01T19:40"), setOf("a"), 7)
        assertEquals(listOf("NOW", "ปรับระบบ", "นอน"), titles(LockCard.card(later)))
        // CONTROL, the widget's rows the card used before: both tasks are past their due date, so nothing is left.
        val late = listOf(
            TaskLine.parse("- [ ] เขียนถ้อยคำ #remind-at-scheduled 🎯 20:15 ⏳ 2026-11-01 📅 2026-10-21")!!,
            TaskLine.parse("- [ ] ปรับระบบ #remind-at-scheduled 🎯 21:30 ⏳ 2026-11-01 📅 2026-10-14")!!,
        )
        assertEquals(listOf("NOW"), titles(LockCard.card(LockCard.today(d, at, late, emptyList(), { false }) { null })))
    }

    /**
     * Real case (owner, 2026-11-03 13:17, APK 0.2.456): the card showed "ถัดไป: เขียนถ้อยคำ..." in its own box and again
     * at 16:45 in the list. With pick ก the next thing is its own row in the list, once.
     */
    @Test fun theNextThingIsItsOwnRowNotASecondCopy() {
        val words = TodayWeek.Row.Event("เขียนถ้อยคำให้ครบ 25 ข้อ (เหลือ 22)", "16:45", null, past = false)
        val c = LockCard.card(TodayWeek.Day(day, listOf(ev("งานประจำ"), ev("ไปวิ่งเก็บแต้ม"), words, ev("How to ดูหุ้น"))))
        val (placed, at) = LockCard.placeNext(c, emptyList(), setOf("เขียนถ้อยคำให้ครบ 25 ข้อ (เหลือ 22)"), "vault#7")
        assertEquals(2, at)
        assertEquals(titles(c), titles(placed))
        assertEquals(1, titles(placed).count { it.startsWith("เขียนถ้อยคำ") })
    }

    @Test fun aNextThingWithNoTimeTodayComesFirstAndTheLastRowFolds() {
        val c = LockCard.card(TodayWeek.Day(day, listOf(now) + (1..4).map { ev("งาน$it") }))
        val (placed, at) = LockCard.placeNext(c, emptyList(), setOf("เขียนถ้อยคำ"), "vault#7")
        assertEquals(0, at)
        assertEquals(listOf("เขียนถ้อยคำ", "NOW", "งาน1", "งาน2", "งาน3"), titles(placed))
        assertEquals(c.more + 1, placed.more)
    }

    @Test fun aTaskRowIsMatchedByItsKey() {
        val t = todo("ส่งรายงาน")
        val c = LockCard.card(TodayWeek.Day(day, listOf(now, t)))
        val (placed, at) = LockCard.placeNext(c, emptyList(), setOf("ชื่ออื่น"), t.task.key)
        assertEquals(1, at)
        assertEquals(titles(c), titles(placed))
    }

    /** The plan's copy can name the task differently: any name the plan gave it counts, so it is still shown once. */
    @Test fun aRenamedTaskInThePlanCopyIsStillOneRow() {
        val words = TodayWeek.Row.Event("เขียนถ้อยคำ (เก่า)", "16:45", null, past = false)
        val c = LockCard.card(TodayWeek.Day(day, listOf(ev("ไปวิ่ง"), words)))
        val (placed, at) = LockCard.placeNext(c, emptyList(), setOf("เขียนถ้อยคำ", "เขียนถ้อยคำ (เก่า)"), "vault#7")
        assertEquals(1, at)
        assertEquals(titles(c), titles(placed))
    }

    /** A row folded into "อีก N" comes up first with its own time, and the now line goes when the cut is before it. */
    @Test fun aFoldedNextRowComesFirstAndTheNowLineFollowsTheCut() {
        val rows = (1..4).map { ev("ทั้งวัน$it") } + now + ev("เขียนถ้อยคำ")
        val c = LockCard.card(TodayWeek.Day(day, rows))
        assertEquals(listOf("ทั้งวัน1", "ทั้งวัน2", "ทั้งวัน3", "ทั้งวัน4", "NOW"), titles(c))
        val (placed, at) = LockCard.placeNext(c, rows, setOf("เขียนถ้อยคำ"), "vault#7")
        assertEquals(0, at)
        assertEquals(listOf("เขียนถ้อยคำ", "ทั้งวัน1", "ทั้งวัน2", "ทั้งวัน3"), titles(placed))
        assertEquals(c.more, placed.more)
    }
}
