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
        // On the screen and not snoozed: it rings again a snooze length (10) after it showed.
        assertEquals(listOf("IN 2026-12-21T07:40", "OUT 2026-12-21T16:30"), onDay(plan(emptyList(), "2026-12-21T07:31", shown), "2026-12-21"))
        // Snoozed to 07:40, and the phone was off until 08:00: it rings at once.
        val snoozed = shown.snooze(id, t("2026-12-21T07:40"))
        assertEquals(listOf("IN 2026-12-21T08:00", "OUT 2026-12-21T16:30"), onDay(plan(emptyList(), "2026-12-21T08:00", snoozed), "2026-12-21"))
        // A snooze still ahead rings at its time.
        assertEquals(listOf("IN 2026-12-21T07:40", "OUT 2026-12-21T16:30"), onDay(plan(emptyList(), "2026-12-21T07:32", snoozed), "2026-12-21"))
        // Once the snooze has rung, the next plan rings it again only a snooze length later.
        val rang = snoozed.showedAt(id, t("2026-12-21T07:40:02"))
        assertEquals(listOf("IN 2026-12-21T07:50:02", "OUT 2026-12-21T16:30"), onDay(plan(emptyList(), "2026-12-21T07:41", rang), "2026-12-21"))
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

    // Owner 2026-12-24, "day time 20 mins before, but night ... 1 hours before" and "Let me set" the night span.
    private val nightOwn = on.copy(punchLeadMinutes = 20, punchNightOn = true, punchNightLeadMinutes = 60)

    private fun ins(events: List<CalendarEvent>, now: String, settings: NotifySettings) =
        plan(events, now, settings = settings).filter { it.kind == PunchClock.Kind.IN }.map { it.at.toString() }

    @Test
    fun aNightRoundRingsItsOwnLeadAndTheOthersTheUsualOne() {
        val events = listOf(
            timed(1, shiftCal, "O11 รอบ 3 จาก เติม", "2026-12-26T02:30", "2026-12-26T08:30"),
            // Ends after midnight but starts in the evening: not a night round.
            timed(2, shiftCal, "O9 รอบ 2", "2026-12-26T21:30", "2026-12-27T00:30"),
        )
        assertEquals(listOf("2026-12-26T01:30", "2026-12-26T21:10"), ins(events, "2026-12-25T18:00", nightOwn))
        // Off, as it is until turned on: one lead for all.
        assertEquals(listOf("2026-12-26T02:10", "2026-12-26T21:10"), ins(events, "2026-12-25T18:00", nightOwn.copy(punchNightOn = false)))
        assertFalse(NotifySettings().punchNightOn)
        // The card and the look ahead ring by the same lead.
        assertEquals(t("2026-12-26T01:30"), PunchClock.next(nightOwn, events, profile, facts, PunchClock.State(done = setOf("punch-out-2026-12-25T08:30")), t("2026-12-25T18:00"))!!.ringAt)
        val rows = PunchClock.preview(nightOwn, events, profile, facts, PunchClock.State(), t("2026-12-25T18:00")).rows
        assertEquals(listOf(t("2026-12-26T01:30"), t("2026-12-26T21:10")), rows.take(2).map { it.inAt })
    }

    @Test
    fun aNightShiftIntoTheJobIsANightRound() {
        val events = listOf(timed(1, shiftCal, "O11 รอบ 3", "2026-12-22T02:30", "2026-12-22T08:30"))
        assertEquals(listOf("IN 2026-12-22T01:30", "OUT 2026-12-22T16:30"), onDay(plan(events, "2026-12-21T18:00", settings = nightOwn), "2026-12-22"))
    }

    @Test
    fun theNightSpanIsTheOwnersAndMayRunPastMidnight() {
        fun night(at: String, from: String, to: String) =
            PunchClock.isNightStart(LocalTime.parse(at), nightOwn.copy(punchNightFrom = LocalTime.parse(from), punchNightTo = LocalTime.parse(to)))
        assertEquals(listOf(true, true, false), listOf("00:00", "05:59", "06:00").map { night(it, "00:00", "06:00") })
        assertEquals(listOf(false, true, true, false), listOf("21:59", "22:00", "02:30", "05:00").map { night(it, "22:00", "05:00") })
        assertFalse(night("08:30", "00:00", "00:00") || night("00:00", "00:00", "00:00"), "the same time twice is no night")
        val late = listOf(timed(1, shiftCal, "O9 รอบ 2", "2026-12-26T22:00", "2026-12-27T00:30"))
        assertEquals("2026-12-26T21:00", ins(late, "2026-12-26T09:00", nightOwn.copy(punchNightFrom = LocalTime.of(22, 0))).first())
    }

    @Test
    fun aNightLeadLongerThanTheUsualOneIsPlannedInTime() {
        // At the horizon's edge the round is a day further than the usual lead looks.
        val events = listOf(timed(1, shiftCal, "O11 รอบ 3", "2026-12-27T02:30", "2026-12-27T08:30"))
        assertEquals(listOf("2026-12-26T18:30"), ins(events, "2026-12-24T18:31", nightOwn.copy(punchNightLeadMinutes = 480)).filter { it.startsWith("2026-12-26") })
        assertEquals(t("2026-12-26T01:30"), PunchClock.leadFor(t("2026-12-26T02:30"), nightOwn.copy(punchNightLeadMinutes = 0)).let { t("2026-12-26T02:30").minusMinutes(it.toLong()) })
    }

    // Owner 2026-12-23, ก: one delay after the end for every punch out, "we might not end on time".
    @Test
    fun aPunchOutRingsTheDelayAfterTheJobOrTheShiftEnds() {
        val later = on.copy(punchOutDelayMinutes = 30)
        assertEquals(listOf("IN 2026-12-21T07:30", "OUT 2026-12-21T17:00"), onDay(plan(emptyList(), "2026-12-21T06:00", settings = later), "2026-12-21"))
        val shift = listOf(timed(1, shiftCal, "O9 รอบ 2", "2026-12-21T16:30", "2026-12-21T20:30"))
        assertEquals(listOf("IN 2026-12-21T07:30", "OUT 2026-12-21T21:00"), onDay(plan(shift, "2026-12-21T06:00", settings = later), "2026-12-21"))
        // After the end and before the ring: nothing rings now, and the card still counts to the end itself.
        val waiting = plan(emptyList(), "2026-12-21T16:40", PunchClock.State(done = setOf("punch-in-2026-12-21T08:30")), later)
        assertEquals(t("2026-12-21T17:00"), waiting.first { it.kind == PunchClock.Kind.OUT }.at)
        val next = PunchClock.next(later, emptyList(), profile, facts, PunchClock.State(done = setOf("punch-in-2026-12-21T08:30")), t("2026-12-21T16:40"))!!
        assertEquals(t("2026-12-21T16:30") to t("2026-12-21T17:00"), next.target to next.ringAt)
    }

    @Test
    fun aDelayOfZeroOrABadOneRingsOnTime() {
        fun outAt(delay: Int) = plan(emptyList(), "2026-12-21T05:00", settings = on.copy(punchOutDelayMinutes = delay))
            .first { it.kind == PunchClock.Kind.OUT && it.block.start.date == day("2026-12-21") }.at
        assertEquals(t("2026-12-21T16:30"), outAt(0))
        assertEquals(t("2026-12-21T16:30"), outAt(-5))
        assertEquals(t("2026-12-21T16:30"), outAt(100_000))
        assertEquals(t("2026-12-21T17:45"), outAt(75))
        assertEquals(0, NotifySettings().punchOutDelayMinutes)
    }

    @Test
    fun switchingOnBetweenTheEndAndTheDelayedRingStillRings() {
        val later = on.copy(punchOutDelayMinutes = 30)
        fun outAfterSwitchOn(at: String) = PunchClock.switchedOn(later, emptyList(), profile, facts, PunchClock.State(), t(at))
            .done.contains("punch-out-2026-12-21T08:30")
        assertFalse(outAfterSwitchOn("2026-12-21T16:40"))
        assertTrue(outAfterSwitchOn("2026-12-21T17:10"))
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
        // Rounds the plan no longer sees are dropped once they started KEEP_DAYS (10) ago; newer ones stay.
        val old = s.logged("punch-in-2026-12-15T08:30").endOn(day("2026-12-15"), LocalTime.of(20, 30))
        assertEquals(s, old.pruned(t("2026-12-27T09:00"), emptyList()))
    }

    @Test
    fun aRoundRunningSinceYesterdayStillHasItsPunchOut() {
        // Saturday's all-day shift with 00:30 picked: at 00:10 on Sunday the punch out is still ahead.
        val events = listOf(allDay(1, shiftCal, "เวรห้องยา", "2026-12-26"))
        val state = PunchClock.State().endOn(day("2026-12-26"), LocalTime.of(0, 30)).logged("punch-in-2026-12-26T08:30")
        assertEquals(listOf("OUT 2026-12-27T00:30"), onDay(plan(events, "2026-12-27T00:10", state), "2026-12-26"))
    }

    @Test
    fun aShownAlarmNobodyTappedRingsAgainAfterTheSnoozeLength() {
        // Shown at 07:30, then the shade was opened (the vibration stops) or an update took the notification down.
        val id = "punch-in-2026-12-21T08:30"
        val shown = PunchClock.State().showedAt(id, t("2026-12-21T07:30"))
        val ins = { now: String, s: PunchClock.State, snooze: Int ->
            PunchClock.plan(on, emptyList(), profile, facts, s, t(now), snooze).filter { it.id == id }.map { it.at }
        }
        assertEquals(listOf(t("2026-12-21T07:45")), ins("2026-12-21T07:31", shown, 15), "at T + the snooze length picked")
        // The plan made at T + snooze (the alarm firing) rings it then, and the show after it moves the next one on.
        assertEquals(listOf(t("2026-12-21T07:45")), ins("2026-12-21T07:45", shown, 15))
        val again = shown.showedAt(id, t("2026-12-21T07:45"))
        assertEquals(listOf(t("2026-12-21T08:00")), ins("2026-12-21T07:45", again, 15), "and every snooze length after")
        // The phone was off past T + snooze: it rings at once.
        assertEquals(listOf(t("2026-12-21T08:20")), ins("2026-12-21T08:20", shown, 15))
        // Not past its round: a punch in stops once the round is over (16:30).
        assertEquals(emptyList(), ins("2026-12-21T16:25", PunchClock.State().showedAt(id, t("2026-12-21T16:20")), 15))
    }

    @Test
    fun aShowRecordedNowNeverRingsBeforeTheSnoozeLength() {
        // Notifications not allowed: the attempt is recorded as shown, so the plan right after does not wake the phone at once.
        val id = "punch-out-2026-12-21T08:30"
        val now = "2026-12-21T16:30:04"
        val s = PunchClock.State().showedAt(id, t(now))
        val out = plan(emptyList(), now, s).single { it.id == id }
        assertEquals(t("2026-12-21T16:40:04"), out.at)
        assertTrue(plan(emptyList(), now, s).none { it.at < t(now).plusMinutes(10) && it.id == id })
    }

    @Test
    fun loggedStopsTheRingingAgain() {
        val id = "punch-in-2026-12-21T08:30"
        val s = PunchClock.State().showedAt(id, t("2026-12-21T07:30")).logged(id)
        assertTrue(plan(emptyList(), "2026-12-21T07:31", s).none { it.id == id })
        assertTrue(plan(emptyList(), "2026-12-21T09:00", s).none { it.id == id })
    }

    @Test
    fun aLongRoundKeepsItsIdsWhenPlannedTheNextDay() {
        // Job Monday, a shift Monday 16:30 to Tuesday 08:30, job Tuesday: one round of 32 hours.
        val events = listOf(timed(1, shiftCal, "O10 รอบ 2 ต่อดึก", "2026-12-21T16:30", "2026-12-22T08:30"))
        val tue = plan(events, "2026-12-22T09:00")
        val wed = plan(events, "2026-12-23T00:10")
        val round = tue.single { it.kind == PunchClock.Kind.OUT && it.block.end == t("2026-12-22T16:30") }.block
        assertEquals(t("2026-12-21T08:30") to t("2026-12-22T16:30"), round.start to round.end)
        val wedOut = wed.single { it.kind == PunchClock.Kind.OUT && it.block.end == t("2026-12-22T16:30") }
        assertEquals(round.id(PunchClock.Kind.OUT), wedOut.id, "same id on Tuesday and on Wednesday")
        // Logged on Tuesday: Wednesday's plan does not ring it again.
        val logged = PunchClock.State().logged(round.id(PunchClock.Kind.IN)).logged(round.id(PunchClock.Kind.OUT))
        assertTrue(plan(events, "2026-12-23T00:10", logged).none { it.block.end == t("2026-12-22T16:30") })
        assertEquals("เลิกงานแล้ว", PunchClock.mainLine(PunchClock.Kind.OUT, round, t("2026-12-22T16:30")))
    }

    @Test
    fun theJobEndingWithTheShiftSaysWorkIsOver() {
        // A weekday shift 08:30 to 16:30 ends with the day job: "เลิกงานแล้ว"; a shift alone at the end: "เลิกเวรแล้ว".
        val same = listOf(timed(1, shiftCal, "I-8 รอบกลางวัน", "2026-12-23T08:30", "2026-12-23T16:30"))
        val b = blocksOn(same, "2026-12-23").single()
        assertTrue(b.hasJob)
        assertFalse(b.endsWithShift)
        assertEquals("เลิกงานแล้ว", PunchClock.mainLine(PunchClock.Kind.OUT, b, t("2026-12-23T16:30")))
        assertEquals("วันนี้เลิก 16:30", PunchClock.subLine(PunchClock.Kind.IN, b))
    }

    @Test
    fun turningTheSwitchOnRingsOnlyWhatIsAhead() {
        // On at 10:00 Monday: the round is running, so its punch in is counted as done; the punch out at 16:30 rings.
        val s = PunchClock.switchedOn(on, emptyList(), profile, facts, PunchClock.State(), t("2026-12-21T10:00"))
        assertEquals(setOf("punch-in-2026-12-21T08:30"), s.done)
        assertEquals(listOf("OUT 2026-12-21T16:30"), onDay(plan(emptyList(), "2026-12-21T10:00", s), "2026-12-21"))
        // On at 17:00: Monday's punch out is past too; Tuesday's round still rings.
        val late = PunchClock.switchedOn(on, emptyList(), profile, facts, PunchClock.State(), t("2026-12-21T17:00"))
        // (Its punch in is over with the round, so the plan has nothing of it to skip.)
        assertEquals(setOf("punch-out-2026-12-21T08:30"), late.done)
        val after = plan(emptyList(), "2026-12-21T17:00", late)
        assertTrue(after.none { it.block.start.date == day("2026-12-21") })
        assertEquals(listOf("IN 2026-12-22T07:30", "OUT 2026-12-22T16:30"), onDay(after, "2026-12-22"))
        // Before anything is due, nothing is skipped.
        assertEquals(PunchClock.State(), PunchClock.switchedOn(on, emptyList(), profile, facts, PunchClock.State(), t("2026-12-21T06:00")))
        // On at 08:00: the lead (07:30) has passed but the round starts at 08:30, so its punch in is not skipped and rings now.
        val lead = PunchClock.switchedOn(on, emptyList(), profile, facts, PunchClock.State(), t("2026-12-21T08:00"))
        assertEquals(PunchClock.State(), lead)
        assertEquals(listOf("IN 2026-12-21T08:00", "OUT 2026-12-21T16:30"), onDay(plan(emptyList(), "2026-12-21T08:00", lead), "2026-12-21"))
        // On at 06:00 Monday, the calendars first read at 10:00 Wednesday: only what was due at 06:00 Monday is skipped,
        // so Wednesday's punch in still rings.
        val read = PunchClock.switchedOn(on, emptyList(), profile, facts, PunchClock.State(), t("2026-12-23T10:00"), onAt = t("2026-12-21T06:00"))
        assertEquals(PunchClock.State(), read)
        assertEquals(listOf("IN 2026-12-23T10:00", "OUT 2026-12-23T16:30"), onDay(plan(emptyList(), "2026-12-23T10:00", read), "2026-12-23"))
    }

    // CONTROL: passes before and after round 4 (which changed no shared main code); it pins switchedOn's use of onAt.
    @Test
    fun aPunchOutDueAfterTheSwitchWentOnRingsWhenTheCalendarsAreReadLater() {
        // On at 10:00 Monday, the calendars first read at 17:00: the punch out at 16:30 came after the switch went on,
        // so it is not skipped and rings at once. (The punch in is over with the round, so there is nothing to skip.)
        val s = PunchClock.switchedOn(on, emptyList(), profile, facts, PunchClock.State(), t("2026-12-21T17:00"), onAt = t("2026-12-21T10:00"))
        assertEquals(PunchClock.State(), s, "nothing that ends after 10:00 is skipped")
        assertEquals(listOf("OUT 2026-12-21T17:00"), onDay(plan(emptyList(), "2026-12-21T17:00", s), "2026-12-21"))
    }

    @Test
    fun aPlanThatCouldNotReadTheCalendarsSkipsForItselfOnlyAndKeepsTheSwitchOnTime() {
        // On at 17:00 Monday. At 17:05 the calendars cannot be read, so the plan has the day job only (as the phone
        // plans then: no holidays, no shifts): its punch out at 16:30 was due before 17:00 and is skipped for this plan.
        val onAt = t("2026-12-21T17:00")
        val jobOnly = RealDay.Facts(job = RealDay.Job.WEEKDAYS)
        val failed = PunchClock.planning(on, emptyList(), profile, jobOnly, PunchClock.State(), t("2026-12-21T17:05"), onAt, read = false)
        assertTrue(PunchClock.plan(on, emptyList(), profile, jobOnly, failed.ringBy, t("2026-12-21T17:05")).none { it.block.start.date == day("2026-12-21") })
        // Nothing of it is kept and the switch-on time is not settled, as the real round may end later.
        assertEquals(PunchClock.State(), failed.keep, "the skip of a plan that did not read the calendars is not kept")
        assertFalse(failed.settled)
        // At 17:10 the calendars are read: a shift 16:30 to 20:30 makes Monday one round to 20:30, under the job's ids.
        val shift = listOf(timed(1, shiftCal, "O9 รอบ 2 จาก พี่มิ้น", "2026-12-21T16:30", "2026-12-21T20:30"))
        val read = PunchClock.planning(on, shift, profile, facts, failed.keep, t("2026-12-21T17:10"), onAt, read = true)
        assertTrue(read.settled)
        assertEquals(setOf("punch-in-2026-12-21T08:30"), read.keep.done, "only the punch in of the round running at 17:00 is skipped")
        assertEquals(read.keep, read.ringBy)
        assertEquals(listOf("OUT 2026-12-21T20:30"), onDay(plan(shift, "2026-12-21T17:10", read.ringBy), "2026-12-21"))
    }

    /**
     * The owner's Monday 21 Dec 2026: the night shift 02:30 to 08:30 reached the phone only around 12:32, after the
     * day job round 08:30 to 16:30 had its punch in counted. With the shift the round is 02:30 to 16:30 under new ids.
     */
    private val lateNight = listOf(timed(1, shiftCal, "O11 รอบ 3 จาก เพลง", "2026-12-21T02:30", "2026-12-21T08:30"))

    /** The plan at [now] after the shift synced, from the kept [state]: what it keeps and the alarms of Monday's round. */
    private fun afterSync(state: PunchClock.State, now: String): Pair<PunchClock.State, List<String>> {
        val p = PunchClock.planning(on, lateNight, profile, facts, state, t(now), null, read = true)
        return p.keep to onDay(plan(lateNight, now, p.ringBy), "2026-12-21")
    }

    @Test
    fun aShiftThatSyncsLateDoesNotRingPunchInOnceTheSwitchSkippedIt() {
        // On at 08:40 Monday, the calendars read at 08:41 without the shift: the job round has started, so its punch in is skipped.
        val first = PunchClock.planning(on, emptyList(), profile, facts, PunchClock.State(), t("2026-12-21T08:41"), t("2026-12-21T08:40"), read = true)
        assertEquals(setOf("punch-in-2026-12-21T08:30"), first.keep.done)
        // 12:32: the shift synced; the punch in of 08:30 lies inside the round 02:30 to 16:30, so it counts as in (owner: "ไม่เตือน ถือว่าเข้าแล้ว").
        val (kept, alarms) = afterSync(first.keep, "2026-12-21T12:32")
        assertEquals(listOf("OUT 2026-12-21T16:30"), alarms, "no punch in mid-shift, the punch out still rings")
        assertTrue("punch-in-2026-12-21T02:30" in kept.done, "the mark is carried onto the round's own punch in")
        // The next plans keep it: 12:40, and 16:30 when the punch out rings.
        val (again, later) = afterSync(kept, "2026-12-21T12:40")
        assertEquals(listOf("OUT 2026-12-21T16:30"), later)
        assertEquals(listOf("OUT 2026-12-21T16:30"), afterSync(again, "2026-12-21T16:30").second)
        // CONTROL: passes before the fix too (both times are past at 16:31); kept to show the row goes once both are logged.
        val out = again.logged("punch-out-2026-12-21T02:30")
        assertTrue(PunchClock.preview(on, lateNight, profile, facts, out, t("2026-12-21T16:31")).rows.none { it.block.start.date == day("2026-12-21") })
    }

    @Test
    fun aShiftThatSyncsLateDoesNotRingPunchInOnceItWasLoggedByHand() {
        // 07:30 Monday the job's punch in rang and the owner tapped "ลงเวลาแล้ว"; the night shift synced at 12:32.
        val logged = PunchClock.State().logged("punch-in-2026-12-21T08:30")
        val (kept, alarms) = afterSync(logged, "2026-12-21T12:32")
        assertEquals(listOf("OUT 2026-12-21T16:30"), alarms)
        assertTrue("punch-in-2026-12-21T02:30" in kept.done)
        // Without the carry the plan alone (the settings' "ลองเตือนตอนนี้" and look ahead read the kept state) agrees.
        assertEquals(listOf("OUT 2026-12-21T16:30"), onDay(plan(lateNight, "2026-12-21T12:32", logged), "2026-12-21"))
    }

    // CONTROL: passes before and after the fix of 21 Dec (late synced shift): a round that grows with nothing logged still rings.
    @Test
    fun aRoundThatGrowsEarlierWithNothingLoggedStillRingsItsPunchIn() {
        assertEquals(listOf("IN 2026-12-21T07:30", "OUT 2026-12-21T16:30"), onDay(plan(emptyList(), "2026-12-21T06:00"), "2026-12-21"))
        // The shift synced at 06:30: the round is 02:30 to 16:30 and its punch in is late, so it rings now.
        val (kept, alarms) = afterSync(PunchClock.State(), "2026-12-21T06:30")
        assertEquals(listOf("IN 2026-12-21T06:30", "OUT 2026-12-21T16:30"), alarms)
        assertEquals(emptySet(), kept.done)
        // A punch in logged for another round (Friday's) does not count for Monday's.
        val friday = PunchClock.State().logged("punch-in-2026-12-18T08:30")
        assertEquals(listOf("IN 2026-12-21T06:30", "OUT 2026-12-21T16:30"), afterSync(friday, "2026-12-21T06:30").second)
    }

    /**
     * Four days in one round: the job Friday 18 Dec, a shift Friday 16:30 to Saturday 08:30, all-day shifts Saturday
     * and Sunday each with 08:30 picked as its end (the next morning), and the job Monday: Friday 08:30 to Monday 16:30.
     */
    private val chain = listOf(
        timed(1, shiftCal, "O10 รอบ 2 ต่อดึก", "2026-12-18T16:30", "2026-12-19T08:30"),
        allDay(2, shiftCal, "เวรห้องยา", "2026-12-19"),
        allDay(3, shiftCal, "เวรห้องยา", "2026-12-20"),
    )
    private val chainEnds = PunchClock.State().endOn(day("2026-12-19"), LocalTime.of(8, 30)).endOn(day("2026-12-20"), LocalTime.of(8, 30))

    @Test
    fun aRoundOfManyDaysKeepsItsIdsWhenPlannedTheNextDay() {
        val mon = plan(chain, "2026-12-21T16:30", chainEnds).single { it.kind == PunchClock.Kind.OUT && it.block.end == t("2026-12-21T16:30") }
        assertEquals(t("2026-12-18T08:30"), mon.block.start, "the round starts with Friday's job")
        val tue = plan(chain, "2026-12-22T00:10", chainEnds).single { it.kind == PunchClock.Kind.OUT && it.block.end == t("2026-12-21T16:30") }
        assertEquals("punch-out-2026-12-18T08:30", mon.id)
        assertEquals(mon.id, tue.id, "same id on Monday and on Tuesday")
    }

    @Test
    fun aRoundOfManyDaysKeepsWhatWasShownAndLogged() {
        // Friday's punch in was logged; Monday 16:30:05 the punch out rings, three plans in a row with a show and a prune between.
        var s = chainEnds.logged("punch-in-2026-12-18T08:30")
        val now = t("2026-12-21T16:30:05")
        repeat(3) { i ->
            val alarms = PunchClock.plan(on, chain, profile, facts, s, now)
            assertTrue(alarms.none { it.id == "punch-in-2026-12-18T08:30" }, "the punch in logged Friday does not ring (plan ${i + 1})")
            val out = alarms.single { it.id == "punch-out-2026-12-18T08:30" }
            if (i == 0) assertEquals(now, out.at, "never shown: it rings at once")
            else assertEquals(now.plusMinutes(10), out.at, "shown at 16:30:05: not again before 16:40:05 (plan ${i + 1})")
            assertEquals(if (i == 0) listOf(out.id) else emptyList(), alarms.filter { it.at <= now }.map { it.id }, "what rings at now (plan ${i + 1})")
            if (out.at <= now) s = s.showedAt(out.id, now)
            s = s.pruned(now, PunchClock.rounds(on, chain, profile, facts, s, now))
        }
        // Monday 09:00, with the round running: the punch in logged Friday is kept through a prune and does not ring.
        val nine = t("2026-12-21T09:00")
        val logged = chainEnds.logged("punch-in-2026-12-18T08:30").let { it.pruned(nine, PunchClock.rounds(on, chain, profile, facts, it, nine)) }
        assertTrue("punch-in-2026-12-18T08:30" in logged.done, "the punch in logged Friday is kept through a prune on Monday")
        assertTrue(PunchClock.plan(on, chain, profile, facts, logged, nine).none { it.kind == PunchClock.Kind.IN && it.block.start == t("2026-12-18T08:30") })
        // Once the round is stale (its end plus 12 hours), its entries go.
        val late = t("2026-12-22T04:30")
        assertEquals(emptySet(), s.pruned(late, PunchClock.rounds(on, chain, profile, facts, s, late)).done)
    }
}
