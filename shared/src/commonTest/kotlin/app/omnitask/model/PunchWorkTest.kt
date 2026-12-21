package app.omnitask.model

import app.omnitask.notify.CalendarEvent
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import app.omnitask.time.*

/**
 * The box of work on the full-screen punch reminder (specs/punch-alarm-detail/eval.md), over calendars shaped like the
 * owner's: the shift calendar "SiRxShift" and the owner's real night shift of Monday 21 December 2026 ("O11 รอบ 3 จาก
 * เพลง" 02:30 to 08:30), which runs into the day job.
 */
class PunchWorkTest {

    private val shiftCal = 7L
    private val profile = Profile(exists = true)
    private val facts = RealDay.Facts(
        job = RealDay.Job.WEEKDAYS,
        shiftCalendars = setOf(shiftCal),
        calendarNames = mapOf(shiftCal to "SiRxShift"),
    )

    @BeforeTest
    fun thai() {
        Lang.english = false
    }

    private fun t(s: String) = LocalDateTime.parse(s)
    private fun timed(id: Long, title: String, from: String, to: String) = CalendarEvent(id, title, t(from), t(to), calendarId = shiftCal)

    /** Each line of the box as the screen shows it: "name | hours | from". */
    private fun box(work: List<PunchClock.Source>) =
        work.map { listOf(PunchClock.workName(it), PunchClock.workHours(it), PunchClock.workFrom(it) ?: "-").joinToString(" | ") }

    private fun roundOn(day: String, events: List<CalendarEvent>, ends: Map<LocalDate, LocalTime> = emptyMap()) =
        PunchClock.blocks(LocalDate.parse(day), LocalDate.parse(day), events, profile, facts, ends).first()

    @Test
    fun theMockRoundListsTheNightShiftThenTheDayJob() { // 1
        val events = listOf(timed(1, "O11 รอบ 3 จาก เพลง", "2026-12-21T02:30", "2026-12-21T08:30"))
        val b = roundOn("2026-12-21", events)
        assertEquals(t("2026-12-21T02:30"), b.start)
        assertEquals(
            listOf("O11 รอบ 3 จาก เพลง | 02:30 ถึง 08:30 | เวรจาก SiRxShift", "งานประจำ | 08:30 ถึง 16:30 | -"),
            box(PunchClock.work(b, events, profile, facts)),
        )
    }

    @Test
    fun aDayWithNoShiftIsTheDayJobAlone() { // 2
        val b = roundOn("2026-12-22", emptyList())
        assertEquals(listOf("งานประจำ | 08:30 ถึง 16:30 | -"), box(PunchClock.work(b, emptyList(), profile, facts)))
    }

    @Test
    fun aShiftAfterAGapIsItsOwnRoundAndBoxAlone() { // 3
        val events = listOf(timed(1, "E5 เย็น", "2026-12-22T17:00", "2026-12-22T21:00"))
        val late = PunchClock.blocks(LocalDate.parse("2026-12-22"), LocalDate.parse("2026-12-22"), events, profile, facts).last()
        assertEquals(t("2026-12-22T17:00"), late.start)
        assertEquals(listOf("E5 เย็น | 17:00 ถึง 21:00 | เวรจาก SiRxShift"), box(PunchClock.work(late, events, profile, facts)))
    }

    @Test
    fun anAllDayShiftShowsTheEndThatWasPicked() { // 4
        val d = LocalDate.parse("2026-12-26")
        val events = listOf(CalendarEvent(1, "เวรเสาร์", d.atStartOfDay(), d.plusDays(1).atStartOfDay(), allDay = true, calendarId = shiftCal))
        val ends = mapOf(d to LocalTime(20, 30))
        val b = roundOn("2026-12-26", events, ends)
        assertEquals(listOf("เวรเสาร์ | 08:30 ถึง 20:30 | เวรจาก SiRxShift"), box(PunchClock.work(b, events, profile, facts, ends)))
    }

    @Test
    fun aRoundTheCalendarNoLongerHasGivesNoBox() { // 5
        val gone = PunchClock.Block(t("2026-12-21T02:30"), t("2026-12-21T16:30"), hasJob = true)
        assertTrue(PunchClock.work(gone, emptyList(), profile, facts).isEmpty())
    }

    @Test
    fun aShiftWithNoNameAndACalendarWithNoNameStillSaysWhatItIs() { // 6
        val events = listOf(CalendarEvent(1, "  ", t("2026-12-22T17:00"), t("2026-12-22T21:00"), calendarId = 99))
        val f = facts.copy(shiftCalendars = setOf(99L))
        val late = PunchClock.blocks(LocalDate.parse("2026-12-22"), LocalDate.parse("2026-12-22"), events, profile, f).last()
        assertEquals(listOf("เวร | 17:00 ถึง 21:00 | -"), box(PunchClock.work(late, events, profile, f)))
    }
}
