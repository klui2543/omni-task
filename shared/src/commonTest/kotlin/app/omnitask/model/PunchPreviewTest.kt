package app.omnitask.model

import app.omnitask.notify.CalendarEvent
import app.omnitask.notify.NotifySettings
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import app.omnitask.time.*

/**
 * The settings' look ahead of the punch clock and its "ลองเตือนตอนนี้" (specs/punch-clock-check/eval.md section ก,
 * items 1 to 7), over calendars shaped like the owner's, as in [PunchClockTest]: the shift calendar "SiRxShift", the
 * owner's own calendar, Google's Thai holidays (through daysOff) and a calendar labelled as someone else's.
 * December 2026: the 21st is a Monday, the 10th (วันรัฐธรรมนูญ) a Thursday holiday, the 26th a Saturday.
 */
class PunchPreviewTest {

    private val shiftCal = 7L
    private val ownCal = 3L
    private val holidayCal = 9L
    private val partnerCal = 5L
    private val profile = Profile(exists = true)
    private val facts = RealDay.Facts(
        job = RealDay.Job.WEEKDAYS,
        daysOff = mapOf(LocalDate.parse("2026-12-10") to "วันรัฐธรรมนูญ"),
        shiftCalendars = setOf(shiftCal),
        holidayCalendars = setOf(holidayCal),
        othersCalendars = setOf(partnerCal),
        calendarNames = mapOf(shiftCal to "SiRxShift", ownCal to "Klui", holidayCal to "วันหยุดในประเทศไทย", partnerCal to "Job"),
    )
    private val on = NotifySettings(punchOn = true)

    @BeforeTest
    fun thai() {
        Lang.english = false
    }

    private fun t(s: String) = LocalDateTime.parse(s)
    private fun day(s: String) = LocalDate.parse(s)
    private fun timed(id: Long, cal: Long, title: String, from: String, to: String) = CalendarEvent(id, title, t(from), t(to), calendarId = cal)
    private fun allDay(id: Long, cal: Long, title: String, first: String) =
        CalendarEvent(id, title, day(first).atStartOfDay(), day(first).plusDays(1).atStartOfDay(), allDay = true, calendarId = cal)

    private fun preview(events: List<CalendarEvent>, now: String, state: PunchClock.State = PunchClock.State(), facts: RealDay.Facts = this.facts) =
        PunchClock.preview(on, events, profile, facts, state, t(now))

    /** Each row as the settings show it: "จ. 21 ธ.ค. | เข้า 07:30 | ออก 16:30 | งานประจำ". */
    private fun lines(p: PunchClock.Preview) =
        p.rows.map { listOf(PunchClock.rowDay(it), PunchClock.rowIn(it), PunchClock.rowOut(it), PunchClock.rowSources(it)).joinToString(" | ") }

    @Test
    fun aWorkdayWithNoShiftIsTheDayJob() { // 1
        val p = preview(emptyList(), "2026-12-21T06:00")
        assertEquals(
            listOf(
                "จ. 21 ธ.ค. | เข้า 07:30 | ออก 16:30 | งานประจำ",
                "อ. 22 ธ.ค. | เข้า 07:30 | ออก 16:30 | งานประจำ",
                "พ. 23 ธ.ค. | เข้า 07:30 | ออก 16:30 | งานประจำ",
                "พฤ. 24 ธ.ค. | เข้า 07:30 | ออก 16:30 | งานประจำ",
                "ศ. 25 ธ.ค. | เข้า 07:30 | ออก 16:30 | งานประจำ",
            ),
            lines(p),
        )
        // A typed lead moves the punch in as it moves the alarm.
        val lead75 = PunchClock.preview(on.copy(punchLeadMinutes = 75), emptyList(), profile, facts, PunchClock.State(), t("2026-12-21T06:00"))
        assertEquals("เข้า 07:15", PunchClock.rowIn(lead75.rows.first()))
    }

    @Test
    fun theLookAheadShowsWhenThePunchOutRingsWithADelay() {
        val later = on.copy(punchOutDelayMinutes = 30)
        val p = PunchClock.preview(later, emptyList(), profile, facts, PunchClock.State(), t("2026-12-21T06:00"))
        assertEquals("ออก 17:00", PunchClock.rowOut(p.rows.first()))
        assertEquals("งานประจำ เลิก 16:30", PunchClock.rowSources(p.rows.first()))
        // Past the end with the reminder still to ring: today's row stays.
        val waiting = PunchClock.preview(later, emptyList(), profile, facts, PunchClock.State(done = setOf("punch-in-2026-12-21T08:30")), t("2026-12-21T16:40"))
        assertEquals("จ. 21 ธ.ค.", PunchClock.rowDay(waiting.rows.first()))
        assertEquals("ตรงเวลา", PunchClock.outDelayLabel(0))
        assertEquals("15 นาที", PunchClock.outDelayLabel(15))
    }

    @Test
    fun aShiftAfterTheJobEndsTheRowAfterTheShiftAndNamesSiRxShift() { // 2
        val events = listOf(timed(1, shiftCal, "O9 รอบ 2 จาก พี่มิ้น", "2026-12-22T16:30", "2026-12-22T20:30"))
        val row = lines(preview(events, "2026-12-21T06:00"))[1]
        assertEquals("อ. 22 ธ.ค. | เข้า 07:30 | ออก 20:30 | งานประจำ + เวร 16:30 ถึง 20:30 จาก SiRxShift", row)
    }

    @Test
    fun aNightShiftIntoTheJobRingsTheNightBefore() { // 3
        val events = listOf(timed(1, shiftCal, "O10 รอบดึก", "2026-12-25T00:30", "2026-12-25T08:30"))
        val rows = lines(preview(events, "2026-12-21T06:00"))
        assertEquals(
            listOf(
                "พฤ. 24 ธ.ค. | เข้า 07:30 | ออก 16:30 | งานประจำ",
                "พฤ. 24 ธ.ค. | เข้า 23:30 | ออก 16:30 (ศ.) | เวรดึก 00:30 ถึง 08:30 จาก SiRxShift + งานประจำ",
            ),
            rows.drop(3),
        )
    }

    @Test
    fun anAllDayShiftAsksItsEndInTheMorning() { // 4
        val events = listOf(allDay(1, shiftCal, "เวรห้องยา", "2026-12-26"))
        assertEquals("ส. 26 ธ.ค. | เข้า 07:30 | ออก ถามตอนเช้า | เวรทั้งวัน จาก SiRxShift", lines(preview(events, "2026-12-21T06:00")).last())
        // Once the end is picked on the punch-in screen, the row shows it.
        val picked = PunchClock.State().endOn(day("2026-12-26"), LocalTime.of(20, 30))
        assertEquals("ส. 26 ธ.ค. | เข้า 07:30 | ออก 20:30 | เวรทั้งวัน จาก SiRxShift", lines(preview(events, "2026-12-21T06:00", picked)).last())
    }

    @Test
    fun aHolidayHasNoRowUnlessItHasAShift() { // 5
        val days = lines(preview(emptyList(), "2026-12-08T06:00")).map { it.substringBefore(" |") }
        assertEquals(listOf("อ. 8 ธ.ค.", "พ. 9 ธ.ค.", "ศ. 11 ธ.ค.", "จ. 14 ธ.ค."), days, "no Thursday 10th (วันรัฐธรรมนูญ), no weekend")
        val shift = listOf(timed(1, shiftCal, "I-8 รอบกลางวัน จาก จังคนิภา", "2026-12-10T08:30", "2026-12-10T16:30"))
        assertTrue("พฤ. 10 ธ.ค. | เข้า 07:30 | ออก 16:30 | เวร 08:30 ถึง 16:30 จาก SiRxShift" in lines(preview(shift, "2026-12-08T06:00")))
    }

    @Test
    fun theShiftsAndTheShiftCalendarAreCountedButNotSomeoneElses() { // 6
        val events = listOf(
            timed(1, shiftCal, "O11 รอบ 3 จาก อิง", "2026-12-20T02:30", "2026-12-20T08:30"), // over before now
            timed(2, shiftCal, "O9 รอบ 2", "2026-12-22T16:30", "2026-12-22T20:30"),
            allDay(3, shiftCal, "เวรห้องยา", "2026-12-26"),
            timed(4, shiftCal, "O9 รอบ 2", "2026-12-29T16:30", "2026-12-29T20:30"), // past the 7 days
            timed(5, partnerCal, "เวรดึก คลังยาดี", "2026-12-23T18:00", "2026-12-23T22:00"), // someone else's
            timed(6, ownCal, "ประชุมทีม", "2026-12-23T13:00", "2026-12-23T14:00"),
        )
        val p = preview(events, "2026-12-21T06:00")
        assertEquals(listOf("SiRxShift"), p.shiftCalendars)
        assertEquals(2, p.shifts)
        assertEquals("อ่านปฏิทินเวร SiRxShift เจอ 2 เวรใน 7 วันข้างหน้า", PunchClock.foundLine(p))
        assertTrue(lines(p).none { "คลังยาดี" in it || "Job" in it || "18:00" in it }, "someone else's shift is in no row")
        assertEquals("พ. 23 ธ.ค. | เข้า 07:30 | ออก 16:30 | งานประจำ", lines(p)[2])
        // A shift word in a normal calendar is a row but is not counted: the line proves SiRxShift itself was read.
        val wordInOwn = listOf(timed(7, ownCal, "เวรแทนเพื่อน", "2026-12-23T16:30", "2026-12-23T20:30"))
        val own = preview(wordInOwn, "2026-12-21T06:00")
        assertEquals(0, own.shifts)
        assertTrue(lines(own).any { "16:30 ถึง 20:30" in it }, "still a row")
        // No calendar called a shift calendar on the phone.
        val none = preview(emptyList(), "2026-12-21T06:00", facts = facts.copy(shiftCalendars = emptySet()))
        assertEquals("ไม่พบปฏิทินเวรในเครื่อง", PunchClock.foundLine(none))
        assertEquals(5, none.rows.size, "the day job is still listed")
    }

    @Test
    fun roundsThatArePastAreLeftOutAndTheListStopsAtSevenDays() { // 7
        // Monday 10:00: the punch in has rung, the punch out is ahead, so Monday stays.
        assertEquals("จ. 21 ธ.ค.", PunchClock.rowDay(preview(emptyList(), "2026-12-21T10:00").rows.first()))
        // Monday 17:00: the round is over.
        assertEquals("อ. 22 ธ.ค.", PunchClock.rowDay(preview(emptyList(), "2026-12-21T17:00").rows.first()))
        // Monday 10:00 with the punch out logged early: nothing of Monday is ahead any more.
        val logged = PunchClock.State().logged("punch-in-2026-12-21T08:30").logged("punch-out-2026-12-21T08:30")
        assertEquals("อ. 22 ธ.ค.", PunchClock.rowDay(preview(emptyList(), "2026-12-21T10:00", logged).rows.first()))
        // Tuesday: the seven days run to next Monday the 28th; a shift on Tuesday the 29th is not listed.
        val later = listOf(timed(1, shiftCal, "O9 รอบ 2", "2026-12-29T16:30", "2026-12-29T20:30"))
        val p = preview(later, "2026-12-22T06:00")
        assertEquals(listOf("อ. 22 ธ.ค.", "พ. 23 ธ.ค.", "พฤ. 24 ธ.ค.", "ศ. 25 ธ.ค.", "จ. 28 ธ.ค."), p.rows.map(PunchClock::rowDay))
        // A night shift starting on the 29th rings on the 28th, inside the seven days.
        val night = listOf(timed(2, shiftCal, "O10 รอบดึก", "2026-12-29T00:30", "2026-12-29T08:30"))
        assertEquals("จ. 28 ธ.ค. | เข้า 23:30 | ออก 16:30 (อ.) | เวรดึก 00:30 ถึง 08:30 จาก SiRxShift + งานประจำ", lines(preview(night, "2026-12-22T06:00")).last())
    }

    @Test
    fun theRowsAreTheRoundsThePlanSetsItsAlarmsBy() {
        val events = listOf(
            timed(1, shiftCal, "O9 รอบ 2", "2026-12-21T16:30", "2026-12-21T20:30"),
            timed(2, shiftCal, "O10 รอบดึก", "2026-12-23T00:30", "2026-12-23T08:30"),
        )
        val now = t("2026-12-21T06:00")
        val alarms = PunchClock.plan(on, events, profile, facts, PunchClock.State(), now)
        val rows = PunchClock.preview(on, events, profile, facts, PunchClock.State(), now).rows
        // Every alarm the plan sets (48 hours ahead) is a row's punch in or punch out, with the same round.
        alarms.forEach { a ->
            val row = rows.single { it.block == a.block }
            assertEquals(if (a.kind == PunchClock.Kind.IN) row.inAt else row.outAt, a.at, "${a.id}")
        }
        assertEquals(alarms.map { it.block }.distinct(), rows.map { it.block }.filter { b -> alarms.any { it.block == b } })
    }

    @Test
    fun theSwitchOffListsNothing() {
        val p = PunchClock.preview(NotifySettings(), emptyList(), profile, facts, PunchClock.State(), t("2026-12-21T06:00"))
        assertEquals(emptyList(), p.rows)
    }

    @Test
    fun theTryUsesTheNextRealReminderOrTheNextDayJob() {
        val shift = listOf(timed(1, shiftCal, "O9 รอบ 2", "2026-12-21T16:30", "2026-12-21T20:30"))
        // Monday 10:00 with the punch in logged: the next reminder is the punch out of the job and shift round, at 20:30.
        val loggedIn = PunchClock.State().logged("punch-in-2026-12-21T08:30")
        val next = PunchClock.sample(NotifySettings(), shift, profile, facts, loggedIn, t("2026-12-21T10:00"))
        assertEquals(PunchClock.Kind.OUT, next.kind)
        assertEquals(t("2026-12-21T20:30"), next.block.end)
        assertEquals(t("2026-12-21T10:00"), next.at)
        // Friday evening with Friday logged: nothing in the next 48 hours, so Monday's day job punch in.
        val fridayLogged = PunchClock.State().logged("punch-in-2026-12-25T08:30").logged("punch-out-2026-12-25T08:30")
        val friday = PunchClock.sample(on, emptyList(), profile, facts, fridayLogged, t("2026-12-25T18:00"))
        assertEquals(PunchClock.Kind.IN to t("2026-12-28T08:30"), friday.kind to friday.block.start)
        // With Monday a holiday, Tuesday's.
        val holiday = facts.copy(daysOff = facts.daysOff + (day("2026-12-28") to "วันหยุดชดเชย"))
        val tuesday = PunchClock.sample(on, emptyList(), profile, holiday, fridayLogged, t("2026-12-25T18:00"))
        assertEquals(t("2026-12-29T08:30"), tuesday.block.start)
    }

    @Test
    fun theTryTakesALaterShiftBeforeTheNextJobDay() {
        // Friday evening logged, Monday the 28th a holiday with a day shift 62 hours away (past the plan's 48): the shift, not Tuesday's job.
        val fridayLogged = PunchClock.State().logged("punch-in-2026-12-25T08:30").logged("punch-out-2026-12-25T08:30")
        val holiday = facts.copy(daysOff = facts.daysOff + (day("2026-12-28") to "วันหยุดชดเชย"))
        val shift = listOf(timed(1, shiftCal, "I-8 รอบกลางวัน", "2026-12-28T08:30", "2026-12-28T16:30"))
        val s = PunchClock.sample(on, shift, profile, holiday, fridayLogged, t("2026-12-25T18:00"))
        assertEquals(PunchClock.Kind.IN to t("2026-12-28T08:30"), s.kind to s.block.start)
    }
}
