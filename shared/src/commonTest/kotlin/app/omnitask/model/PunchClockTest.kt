package app.omnitask.model

import app.omnitask.notify.CalendarEvent
import app.omnitask.notify.NotifySettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import app.omnitask.time.*

/**
 * The punch clock reminders (specs/punch-clock-alarm/eval.md section ก, items 1 to 13), over calendars shaped like the
 * owner's: the shift calendar "SiRxShift" whose titles read "O11 รอบ 3", the owner's own calendar, Google's Thai
 * holidays (through daysOff, as the phone reads them) and a calendar labelled as someone else's.
 * December 2026: the 21st is a Monday, the 10th (วันรัฐธรรมนูญ) a Thursday holiday, the 26th a Saturday.
 */
class PunchClockTest {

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

    private fun t(s: String) = LocalDateTime.parse(s)
    private fun day(s: String) = LocalDate.parse(s)

    private fun timed(id: Long, cal: Long, title: String, from: String, to: String) = CalendarEvent(id, title, t(from), t(to), calendarId = cal)

    /** All-day on [first]; the phone stores the end as the next midnight. */
    private fun allDay(id: Long, cal: Long, title: String, first: String) =
        CalendarEvent(id, title, day(first).atStartOfDay(), day(first).plusDays(1).atStartOfDay(), allDay = true, calendarId = cal)

    private fun plan(events: List<CalendarEvent>, now: String, state: PunchClock.State = PunchClock.State(), settings: NotifySettings = on) =
        PunchClock.plan(settings, events, profile, facts, state, t(now))

    /** The alarms of the rounds that start on [d], as "IN 2026-12-21T07:30". */
    private fun onDay(alarms: List<PunchClock.Alarm>, d: String) =
        alarms.filter { it.block.start.date == day(d) }.map { "${it.kind} ${it.at}" }

    private fun blocksOn(events: List<CalendarEvent>, d: String, ends: Map<LocalDate, LocalTime> = emptyMap()) =
        PunchClock.blocks(day(d).minusDays(1), day(d).plusDays(1), events, profile, facts, ends).filter { it.start.date == day(d) }

    @Test
    fun aPlainMondayIsTheDayJobWithPunchInAnHourBefore() { // 1
        val alarms = plan(emptyList(), "2026-12-21T06:00")
        assertEquals(listOf("IN 2026-12-21T07:30", "OUT 2026-12-21T16:30"), onDay(alarms, "2026-12-21"))
        val b = blocksOn(emptyList(), "2026-12-21").single()
        assertEquals(t("2026-12-21T08:30") to t("2026-12-21T16:30"), b.start to b.end)
        assertEquals("punch-in-2026-12-21T08:30", b.id(PunchClock.Kind.IN))
    }

    @Test
    fun aShiftRightAfterTheJobIsOneRoundEndingAfterTheShift() { // 2
        val events = listOf(timed(1, shiftCal, "O9 รอบ 2 จาก พี่มิ้น", "2026-12-21T16:30", "2026-12-21T20:30"))
        val alarms = plan(events, "2026-12-21T06:00")
        assertEquals(listOf("IN 2026-12-21T07:30", "OUT 2026-12-21T20:30"), onDay(alarms, "2026-12-21"))
        assertTrue(alarms.none { it.at == t("2026-12-21T16:30") }, "no punch out at 16:30 between the job and the shift")
        val b = blocksOn(events, "2026-12-21").single()
        assertTrue(b.hasJob && b.endsWithShift)
        assertEquals("วันนี้เลิก 20:30 (มีเวรต่อ)", PunchClock.subLine(PunchClock.Kind.IN, b))
        assertEquals("เลิกเวรแล้ว", PunchClock.mainLine(PunchClock.Kind.OUT, b, t("2026-12-21T20:30")))
    }

    @Test
    fun aHolidayWithNoShiftHasNoAlarms() { // 3
        assertEquals(emptyList(), onDay(plan(emptyList(), "2026-12-10T05:00"), "2026-12-10"))
        assertEquals(emptyList(), blocksOn(emptyList(), "2026-12-10"))
    }

    @Test
    fun aShiftOnAHolidayStillRings() { // 4
        val events = listOf(timed(1, shiftCal, "I-8 รอบกลางวัน จาก จังคนิภา", "2026-12-10T08:30", "2026-12-10T16:30"))
        assertEquals(listOf("IN 2026-12-10T07:30", "OUT 2026-12-10T16:30"), onDay(plan(events, "2026-12-10T05:00"), "2026-12-10"))
        val b = blocksOn(events, "2026-12-10").single()
        assertFalse(b.hasJob)
        assertEquals("เลิกเวรแล้ว", PunchClock.mainLine(PunchClock.Kind.OUT, b, t("2026-12-10T16:30")))
        assertEquals("วันนี้เลิก 16:30", PunchClock.subLine(PunchClock.Kind.IN, b))
    }

    @Test
    fun aSaturdayWithNoShiftHasNoAlarms() { // 5
        assertEquals(emptyList(), onDay(plan(emptyList(), "2026-12-26T05:00"), "2026-12-26"))
    }

    @Test
    fun aNightShiftIntoTheJobIsOneRoundFromTheNightStart() { // 6
        val events = listOf(timed(1, shiftCal, "O10 รอบดึก", "2026-12-22T00:30", "2026-12-22T08:30"))
        val alarms = plan(events, "2026-12-21T20:00")
        assertEquals(listOf("IN 2026-12-21T23:30", "OUT 2026-12-22T16:30"), onDay(alarms, "2026-12-22"))
        val b = blocksOn(events, "2026-12-22").single()
        assertEquals(t("2026-12-22T00:30") to t("2026-12-22T16:30"), b.start to b.end)
        assertEquals("เลิกงานแล้ว", PunchClock.mainLine(PunchClock.Kind.OUT, b, t("2026-12-22T16:30")))
        assertEquals("วันนี้เลิก 16:30", PunchClock.subLine(PunchClock.Kind.IN, b))

        // The owner's real "O11 รอบ 3", 02:30 to 08:30, runs into the job the same way.
        val o11 = listOf(timed(2, shiftCal, "O11 รอบ 3 จาก อิง", "2026-12-23T02:30", "2026-12-23T08:30"))
        val b2 = blocksOn(o11, "2026-12-23").single()
        assertEquals(t("2026-12-23T02:30") to t("2026-12-23T16:30"), b2.start to b2.end)
        assertEquals(listOf("IN 2026-12-23T01:30", "OUT 2026-12-23T16:30"), onDay(plan(o11, "2026-12-22T20:00"), "2026-12-23"))
    }

    @Test
    fun anAllDayShiftStartsAt0830AndAsksItsEnd() { // 7
        val events = listOf(allDay(1, shiftCal, "เวรห้องยา", "2026-12-26"))
        val b = blocksOn(events, "2026-12-26").single()
        assertEquals(t("2026-12-26T08:30") to t("2026-12-26T16:30"), b.start to b.end, "not picked yet: 16:30")
        assertTrue(b.askEnd)
        assertEquals(day("2026-12-26"), b.askDay)
        assertNull(PunchClock.subLine(PunchClock.Kind.IN, b), "the screen asks instead")
        assertEquals(listOf("IN 2026-12-26T07:30", "OUT 2026-12-26T16:30"), onDay(plan(events, "2026-12-26T05:00"), "2026-12-26"))

        // 00:30 picked: the night after.
        val picked = PunchClock.State().endOn(day("2026-12-26"), LocalTime.of(0, 30))
        val late = blocksOn(events, "2026-12-26", picked.ends).single()
        assertEquals(t("2026-12-27T00:30"), late.end)
        assertTrue(late.askEnd, "still asked, with the pick shown")
        assertEquals(listOf("IN 2026-12-26T07:30", "OUT 2026-12-27T00:30"), onDay(plan(events, "2026-12-26T05:00", picked), "2026-12-26"))
        // The punch out keeps its id when the end moves, so a snooze or a tap still applies to it.
        assertEquals(b.id(PunchClock.Kind.OUT), late.id(PunchClock.Kind.OUT))
    }

    @Test
    fun aGapBeforeTheShiftMakesTwoRounds() { // 8
        val events = listOf(timed(1, shiftCal, "O9 รอบเย็น", "2026-12-23T18:00", "2026-12-23T22:00"))
        val alarms = plan(events, "2026-12-23T06:00").filter { it.block.start.date == day("2026-12-23") }
        assertEquals(
            listOf("IN 2026-12-23T07:30", "OUT 2026-12-23T16:30", "IN 2026-12-23T17:00", "OUT 2026-12-23T22:00"),
            alarms.map { "${it.kind} ${it.at}" },
        )
        assertEquals(2, alarms.map { it.block }.distinct().size)
    }

    @Test
    fun aLoggedPunchInRingsNoMoreButItsPunchOutStays() { // 9
        val state = PunchClock.State().logged("punch-in-2026-12-21T08:30")
        assertEquals(listOf("OUT 2026-12-21T16:30"), onDay(plan(emptyList(), "2026-12-21T07:35", state), "2026-12-21"))
    }

    @Test
    fun aSnoozeWhoseTimeHasPassedRingsNow() { // 10
        val id = "punch-in-2026-12-21T08:30"
        val shown = PunchClock.State().showedAt(id, t("2026-12-21T07:30"))
        // On the screen and not snoozed: nothing new is set, it stays up until tapped.
        assertEquals(listOf("OUT 2026-12-21T16:30"), onDay(plan(emptyList(), "2026-12-21T07:31", shown), "2026-12-21"))
        // Snoozed to 07:40, and the phone was off until 08:00: it rings at once.
        val snoozed = shown.snooze(id, t("2026-12-21T07:40"))
        assertEquals(listOf("IN 2026-12-21T08:00", "OUT 2026-12-21T16:30"), onDay(plan(emptyList(), "2026-12-21T08:00", snoozed), "2026-12-21"))
        // A snooze still ahead rings at its time.
        assertEquals(listOf("IN 2026-12-21T07:40", "OUT 2026-12-21T16:30"), onDay(plan(emptyList(), "2026-12-21T07:32", snoozed), "2026-12-21"))
        // Once the snooze has rung, the next plan does not ring it again.
        val rang = snoozed.showedAt(id, t("2026-12-21T07:40:02"))
        assertEquals(listOf("OUT 2026-12-21T16:30"), onDay(plan(emptyList(), "2026-12-21T07:41", rang), "2026-12-21"))
        // A punch in never shown (the phone was off at 07:30) rings at once while its round runs.
        assertEquals(listOf("IN 2026-12-21T08:10", "OUT 2026-12-21T16:30"), onDay(plan(emptyList(), "2026-12-21T08:10"), "2026-12-21"))
        // Logged: the snooze is gone too.
        assertEquals(listOf("OUT 2026-12-21T16:30"), onDay(plan(emptyList(), "2026-12-21T08:00", snoozed.logged(id)), "2026-12-21"))
    }

    @Test
    fun someoneElsesCalendarMakesNoRound() { // 11
        val events = listOf(
            timed(1, partnerCal, "เวรดึก คลังยาดี", "2026-12-26T18:00", "2026-12-26T22:00"),
            allDay(2, partnerCal, "เวรทั้งวัน", "2026-12-27"),
        )
        assertEquals(emptyList(), PunchClock.blocks(day("2026-12-26"), day("2026-12-27"), events, profile, facts))
        assertEquals(emptyList(), plan(events, "2026-12-26T05:00"))
    }

    @Test
    fun theSwitchOffPlansNothing() { // 12
        val events = listOf(timed(1, shiftCal, "O9 รอบ 2", "2026-12-21T16:30", "2026-12-21T20:30"))
        assertEquals(emptyList(), plan(events, "2026-12-21T06:00", settings = NotifySettings()))
        assertFalse(NotifySettings().punchOn, "off until the owner turns it on")
    }

    @Test
    fun aTypedLeadIsUsedAndABadOneFallsBackTo60() { // 13
        fun inAt(lead: Int) = plan(emptyList(), "2026-12-21T05:00", settings = on.copy(punchLeadMinutes = lead))
            .first { it.kind == PunchClock.Kind.IN && it.block.start.date == day("2026-12-21") }.at
        assertEquals(t("2026-12-21T07:15"), inAt(75))
        assertEquals(t("2026-12-21T07:30"), inAt(0))
        assertEquals(t("2026-12-21T07:30"), inAt(-5))
        assertEquals(t("2026-12-21T07:30"), inAt(100_000))
        // A blank field reads as no number.
        assertEquals(60, PunchClock.minutes("".toIntOrNull(), PunchClock.DEFAULT_LEAD))
        assertEquals(10, PunchClock.minutes(0, PunchClock.DEFAULT_SNOOZE))
        assertEquals(5, PunchClock.minutes(5, PunchClock.DEFAULT_SNOOZE))
    }

    @Test
    fun theScreenSaysWhatTheMockSays() {
        val b = blocksOn(emptyList(), "2026-12-21").single()
        assertEquals("ทาบบัตรเข้างาน", PunchClock.title(PunchClock.Kind.IN))
        assertEquals("ทาบบัตรออก", PunchClock.title(PunchClock.Kind.OUT))
        assertEquals("เริ่ม 08:30 อีก 60 นาที", PunchClock.mainLine(PunchClock.Kind.IN, b, t("2026-12-21T07:30")))
        assertEquals("เริ่ม 08:30 อีก 60 นาที", PunchClock.mainLine(PunchClock.Kind.IN, b, t("2026-12-21T07:30:30")), "a part minute counts")
        assertEquals("เริ่ม 08:30", PunchClock.mainLine(PunchClock.Kind.IN, b, t("2026-12-21T08:40")))
        assertEquals("วันนี้เลิก 16:30", PunchClock.subLine(PunchClock.Kind.IN, b))
        assertEquals("เลิกงานแล้ว", PunchClock.mainLine(PunchClock.Kind.OUT, b, t("2026-12-21T16:30")))
        assertEquals("ยังไม่ได้ลงเวลาออก", PunchClock.subLine(PunchClock.Kind.OUT, b))
        assertEquals("เลื่อน 10 นาที", PunchClock.snoozeLabel(10))
        assertEquals(listOf("30 นาที", "45 นาที", "60 นาที", "90 นาที", "2 ชม."), PunchClock.LEAD_PRESETS.map(PunchClock::leadLabel))
    }

    @Test
    fun aRoundGoesThroughAnIntentAndTheStoreAndBack() {
        val b = PunchClock.Block(t("2026-12-26T08:30"), t("2026-12-27T00:30"), day("2026-12-26"), hasJob = false, endsWithShift = true)
        assertEquals(b, PunchClock.Block.decode(b.encode()))
        assertNull(PunchClock.Block.decode("not a round"))
        assertEquals(t("2026-12-26T08:30"), PunchClock.startOf("punch-out-2026-12-26T08:30"))
        assertNull(PunchClock.startOf("snooze:task"))

        val s = PunchClock.State()
            .logged("punch-in-2026-12-26T08:30")
            .showedAt("punch-out-2026-12-26T08:30", t("2026-12-27T00:30:05"))
            .snooze("punch-out-2026-12-26T08:30", t("2026-12-27T00:40"))
            .endOn(day("2026-12-26"), LocalTime.of(0, 30))
        assertEquals(s, PunchClock.State.parse(s.render()))
        // Rounds over three days old are dropped; newer ones stay.
        val old = s.logged("punch-in-2026-12-20T08:30").endOn(day("2026-12-20"), LocalTime.of(20, 30))
        assertEquals(s, old.pruned(t("2026-12-27T09:00")))
    }

    @Test
    fun aRoundRunningSinceYesterdayStillHasItsPunchOut() {
        // Saturday's all-day shift with 00:30 picked: at 00:10 on Sunday the punch out is still ahead.
        val events = listOf(allDay(1, shiftCal, "เวรห้องยา", "2026-12-26"))
        val state = PunchClock.State().endOn(day("2026-12-26"), LocalTime.of(0, 30)).logged("punch-in-2026-12-26T08:30")
        assertEquals(listOf("OUT 2026-12-27T00:30"), onDay(plan(events, "2026-12-27T00:10", state), "2026-12-26"))
    }
}
