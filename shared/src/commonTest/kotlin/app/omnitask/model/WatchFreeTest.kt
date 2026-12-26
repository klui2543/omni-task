package app.omnitask.model

import app.omnitask.notify.CalendarEvent
import app.omnitask.time.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

class WatchFreeTest {
    private val today = LocalDate(2026, 12, 26)
    private val day = today.toEpochDays()
    private val until = LocalDate.fromEpochDays(day + 9)
    private fun millis(t: LocalDateTime) = (t.date.toEpochDays() * 1440L + t.hour * 60 + t.minute) * 60_000
    private fun spot(ms: Long) = (ms / 60_000).let { WatchAgenda.Spot((it / 1440).toInt(), (it % 1440).toInt()) }
    private fun ms(d: Int, minute: Int) = ((day + d) * 1440L + minute) * 60_000
    private fun stretch(d: Int, from: Int, to: Int) = WatchFree.Stretch(ms(d, from), ms(d, to))
    private fun time(d: Int, h: Int, m: Int = 0) = LocalDate.fromEpochDays(day + d).atTime(h, m)
    private fun allDay(title: String, d: Int = 0) = CalendarEvent(title.hashCode().toLong(), title, time(d, 0), time(d + 1, 0), allDay = true)

    private fun free(d: Int, posted: Boolean = true) = FreeTime.Day(LocalDate.fromEpochDays(day + d), emptyList(), emptyList(), listOf(FreeTime.Span(1080, 1440)), null, false, false, null, posted)
    private val yoga = CalendarEvent(1, " โยคะ ", time(0, 19), time(0, 20))

    private fun sent(events: List<CalendarEvent>, answers: Map<String, Boolean> = emptyMap(), days: List<FreeTime.Day> = listOf(free(0))) =
        WatchFree.days(FreeTime.withPartner(days, events, answers), events, today, until, place = { if (it.id == 1L) "สตูดิโอ" else "" }, millis = ::millis)

    private fun plan(open: List<WatchFree.Day>, answered: Long = 0) = WatchDial.Plan(day - 7, day + 31, open = open, answered = answered)

    @Test fun onlyDaysThatAreKnownGoAndToMidnight() {
        val days = WatchFree.days(listOf(free(-1), free(0), free(1, posted = false), free(2), free(9)), null, today, until, millis = ::millis)
        assertEquals(listOf(WatchFree.Day(day, listOf(stretch(0, 1080, 1440))), WatchFree.Day(day + 2, listOf(stretch(2, 1080, 1440)))), days, "and nothing of a partner whose calendar was not read")
    }

    @Test fun thePartnersEventsTakeTheirTime() {
        val d = sent(listOf(yoga)).single()
        assertEquals(listOf(stretch(0, 1080, 1140), stretch(0, 1200, 1440)), d.both)
        assertEquals(listOf(stretch(0, 1140, 1200)), d.busy)
        assertEquals(emptyList(), d.maybe)
        assertEquals(listOf(WatchFree.Entry("โยคะ", ms(0, 1140), ms(0, 1200), "สตูดิโอ")), d.entries)
        val away = sent(listOf(yoga, allDay("กลับบ้าน"))).single()
        assertEquals(away.free, away.busy)
        assertEquals(listOf("กลับบ้าน" to true, "โยคะ" to null), away.entries.map { it.title to it.takes })
    }

    @Test fun onlyWhatTheirEventTakesIsBusy() {
        // Half an hour before it is too short to be time together, but it is not theirs.
        val d = sent(listOf(CalendarEvent(1, "โยคะ", time(0, 18, 30), time(0, 20)))).single()
        assertEquals(listOf(stretch(0, 1110, 1200)), d.busy)
        assertEquals(listOf(stretch(0, 1200, 1440)), d.both)
        // A shift with no times takes the hours of a day at work, none of this evening.
        val shift = sent(listOf(allDay("ซ้อมเวร"))).single()
        assertEquals(shift.free to emptyList(), shift.both to shift.busy)
        assertEquals(true, shift.entries.single().shift)
        assertEquals(true to false, sent(emptyList()).single().partnerKnown to WatchFree.days(listOf(free(0)), null, today, until, millis = ::millis).single().partnerKnown)
    }

    @Test fun anAnswerHereSaysWhatThePhoneWillSay() {
        val events = listOf(yoga, allDay("Ambu กินเลี้ยง"), allDay("จ่าย shopee"))
        val asked = sent(events)
        val d = asked.single()
        assertEquals(emptyList(), d.both)
        assertEquals(listOf(stretch(0, 1080, 1140), stretch(0, 1200, 1440)), d.maybe)
        assertEquals(listOf(stretch(0, 1140, 1200)), d.busy)
        assertEquals(listOf("Ambu กินเลี้ยง"), d.entries.filter { it.ask }.map { it.title })
        for (busy in listOf(true, false)) {
            val said = WatchFree.answered(plan(asked), emptyList(), "Ambu กินเลี้ยง", busy, now = 5)
            assertEquals(sent(events, mapOf(FreeTime.askKey("Ambu กินเลี้ยง") to busy)), WatchFree.settled(plan(asked), said), "$busy")
            assertEquals(asked, WatchFree.settled(plan(asked, answered = said.single().at), said), "heard: the phone's word counts")
        }
    }

    @Test fun ofTwoQuestionsOneYesSettlesTheDay() {
        val events = listOf(allDay("Ambu กินเลี้ยง"), allDay("ปีใหม่ฝ่าย"))
        val p = plan(sent(events))
        val no = WatchFree.answered(p, emptyList(), "Ambu กินเลี้ยง", false, 5)
        assertEquals(listOf("ปีใหม่ฝ่าย"), WatchFree.settled(p, no).single().let { d -> d.entries.filter { it.ask }.map { it.title }.takeIf { d.maybe.isNotEmpty() } })
        val both = WatchFree.answered(p, no, "ปีใหม่ฝ่าย", false, 6)
        assertEquals(p.open!!.single().free, WatchFree.settled(p, both).single().both)
        val yes = WatchFree.settled(p, WatchFree.answered(p, emptyList(), "ปีใหม่ฝ่าย", true, 5)).single()
        assertEquals(yes.free to true, yes.busy to yes.entries.none { it.ask })
    }

    @Test fun anAnswerIsLaterThanAllThatWasHeard() {
        val p = plan(emptyList(), answered = 100)
        // A watch whose clock is behind, and a changed mind.
        val one = WatchFree.answered(p, emptyList(), "ก", true, now = 5)
        assertEquals(listOf(WatchFree.Answer("ก", true, 101)), one)
        val two = WatchFree.answered(p, one, "ก", false, now = 5)
        assertEquals(listOf(WatchFree.Answer("ก", false, 102)), two)
        assertEquals(two, WatchFree.parse(WatchFree.render(two)))
        assertEquals(emptyList(), WatchFree.parse("x"))
    }

    @Test fun aTimeSaysTheEndsItHasThatDay() {
        fun text(from: Long, to: Long) = WatchFree.time(WatchFree.Entry("", from, to), day, ::spot)
        assertEquals("09:00 ถึง 16:30", text(ms(0, 540), ms(0, 990)))
        assertEquals("16:00 ถึง 24:00", text(ms(0, 960), ms(1, 0)))
        assertEquals("ตั้งแต่ 22:00", text(ms(0, 1320), ms(1, 480)))
        assertEquals("ถึง 08:00", text(ms(-1, 1320), ms(0, 480)))
        assertEquals("ทั้งวัน", text(ms(-1, 0), ms(2, 0)))
        assertEquals("09:00", text(ms(0, 540), ms(0, 540)))
    }

    @Test fun aShorterPlanLosesTheFarDaysOnly() {
        val p = plan(listOf(WatchFree.Day(day), WatchFree.Day(day + 5)))
        assertEquals(listOf(day), p.upTo(day + 2, ms(2, 0)).open!!.map { it.day })
        assertEquals(p, WatchDial.parse(p.render()))
        assertEquals(null, WatchDial.parse("""{"from":1,"until":2}""")!!.open)
    }
}
