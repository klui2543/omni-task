package app.omnitask.model

import app.omnitask.model.PunchClock.Kind
import app.omnitask.model.PunchWatch.DayOff
import app.omnitask.model.PunchWatch.Plan
import app.omnitask.model.PunchWatch.Watch
import app.omnitask.notify.CalendarEvent
import app.omnitask.notify.NotifySettings
import app.omnitask.time.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** "วันนี้หยุด" on the punch reminder (specs/day-off/eval.md). 2026-12-22 is a Tuesday. */
class PunchDayOffTest {
    private val day = LocalDate.parse("2026-12-22")
    private fun t(s: String, d: String = "2026-12-22") = LocalDateTime.parse("${d}T$s")
    private val settings = NotifySettings(punchOn = true)
    private val facts = RealDay.Facts(job = RealDay.Job.WEEKDAYS, shiftCalendars = setOf(7L))
    private fun shift(from: String, to: String) = CalendarEvent(1, "O11 รอบ 3", t(from), t(to), calendarId = 7L)
    private val jobOnly = PunchClock.Block(t("08:30"), t("16:30"), hasJob = true)
    private fun plan(state: PunchClock.State, now: LocalDateTime, events: List<CalendarEvent> = emptyList(), f: RealDay.Facts = facts) =
        PunchClock.plan(settings, events, Profile(), f.withOff(state.offDays()), state, now).filter { it.block.start.date == day }

    @Test
    fun aDayOffTakesTheJobAwayAndTheUndoBringsItBack() {
        val before = PunchClock.State()
        assertEquals(2, plan(before, t("07:30")).size) // CONTROL
        val off = before.dayOff(day, true, t("07:31"))
        assertEquals(emptyList(), plan(off, t("07:32")))
        assertEquals(2, plan(off.dayOff(day, false, t("07:33")), t("07:34")).size)
    }

    @Test
    fun aShiftStillRingsOnADayOff() {
        val events = listOf(shift("00:30", "08:30"))
        val off = PunchClock.State().dayOff(day, true, t("00:00"))
        val left = plan(off, t("00:10"), events)
        assertEquals(listOf(Kind.IN, Kind.OUT), left.map { it.kind })
        assertEquals(t("08:30"), left.last().block.end)
    }

    @Test
    fun theLaterWordOnADayHoldsAndIsKept() {
        val off = PunchClock.State().dayOff(day, true, t("07:31"))
        assertEquals(off, off.dayOff(day, false, t("07:00")))
        assertEquals(setOf(day), PunchClock.State.parse(off.render()).offDays())
        assertEquals(setOf(day), off.pruned(t("12:00"), emptyList()).offDays())
        assertEquals(emptySet(), off.pruned(t("12:00", "2027-01-20"), emptyList()).offDays())
    }

    @Test
    fun theDayItMeans() {
        assertEquals(day, PunchClock.offDay(jobOnly, t("07:30")))
        // A punch out tapped after midnight is still about the day worked.
        assertEquals(day, PunchClock.offDay(jobOnly, t("00:10", "2026-12-23")))
        // A night shift running into the job, rung the evening before.
        val night = PunchClock.Block(t("00:30"), t("16:30"), hasJob = true)
        assertEquals(day, PunchClock.offDay(night, t("23:30", "2026-12-21")))
        assertNull(PunchClock.offDay(PunchClock.Block(t("17:00"), t("20:30"), endsWithShift = true), t("16:00")))
        assertFalse(PunchClock.shiftStays(jobOnly))
        assertTrue(PunchClock.shiftStays(night))
    }

    @Test
    fun aBareWordForLeaveCountsAsAWholeTitleOnly() {
        fun away(title: String) = RealDay.isDayAway(CalendarEvent(2, title, t("00:00"), t("00:00", "2026-12-23"), allDay = true), facts)
        assertTrue(away("ลา"))
        assertTrue(away(" หยุด "))
        assertFalse(away("ตลาดนัด"))
        assertFalse(away("หยุดยา"))
        assertFalse(away("ต่อเวลา"))
    }

    private fun sent(state: PunchClock.State, block: PunchClock.Block) = Plan.of(
        listOf(PunchClock.Alarm(Kind.IN, block, t("07:30")), PunchClock.Alarm(Kind.OUT, block, t("16:30"))), state, 10, Plan(), true, t("06:00"),
    )
    private fun Watch.gets(p: Plan) = received(Plan.parse(p.render()))
    private fun Watch.kept() = Watch.parse(render())

    @Test
    fun heldOnTheWatchItStopsThereAtOnceAndIsSentUntilThePhoneHasIt() {
        val id = jobOnly.id(Kind.IN)
        val rang = Watch().gets(sent(PunchClock.State(), jobOnly)).rangAt(listOf(id), t("07:30"))
        val off = rang.dayOff(DayOff(day, true, t("07:31"), id)).kept()
        assertTrue(off.over(id, t("07:31")))
        assertNull(off.next(t("07:32")))
        assertEquals(listOf(DayOff(day, true, t("07:31"), id)), PunchWatch.parseDaysOff(off.outbox()))
        val heard = off.gets(sent(PunchClock.State().dayOff(day, true, t("07:31")), jobOnly))
        assertEquals(emptyList(), heard.daysOff)
        assertEquals(emptyList(), heard.plan.items)
    }

    @Test
    fun theUndoOutOfReachRingsAgain() {
        val id = jobOnly.id(Kind.IN)
        val w = Watch().gets(sent(PunchClock.State(), jobOnly)).rangAt(listOf(id), t("07:30"))
            .dayOff(DayOff(day, true, t("07:31"), id)).dayOff(DayOff(day, false, t("07:31:10"), id))
        assertEquals(listOf(id), w.due(t("07:32")).map { it.id })
    }

    @Test
    fun aRoundWithAShiftStopsOnlyTheRingHeld() {
        val night = PunchClock.Block(t("00:30"), t("16:30"), hasJob = true)
        val id = night.id(Kind.IN)
        val p = Plan.of(listOf(PunchClock.Alarm(Kind.IN, night, t("23:30", "2026-12-21")), PunchClock.Alarm(Kind.OUT, night, t("16:30"))), PunchClock.State(), 10, Plan(), true, t("23:00", "2026-12-21"))
        val w = Watch().gets(p).rangAt(listOf(id), t("23:30", "2026-12-21")).dayOff(DayOff(day, true, t("23:31", "2026-12-21"), id))
        assertTrue(w.over(id, t("23:32", "2026-12-21")))
        // The shift still has to be punched: it comes again a snooze later, out of the phone's reach.
        assertEquals(t("23:41", "2026-12-21"), w.next(t("23:32", "2026-12-21")))
    }

    @Test
    fun heldOnThePhoneItStopsTheWatchOnARoundWithAShift() {
        val night = PunchClock.Block(t("00:30"), t("16:30"), hasJob = true)
        val id = night.id(Kind.IN)
        val at = t("23:30", "2026-12-21")
        val alarms = listOf(PunchClock.Alarm(Kind.IN, night, at))
        val w = Watch().gets(Plan.of(alarms, PunchClock.State(), 10, Plan(), true, at)).rangAt(listOf(id), at)
        assertFalse(w.over(id, t("23:31", "2026-12-21"))) // CONTROL
        val held = PunchClock.State().showedAt(id, at).dayOff(day, true, t("23:31", "2026-12-21"), id)
        assertTrue(w.gets(Plan.of(alarms, held, 10, Plan(), true, at)).over(id, t("23:32", "2026-12-21")))
    }

    @Test
    fun aShiftInsideTheJobsHoursIsNotSilencedOnTheWatch() {
        val id = jobOnly.id(Kind.IN)
        val work = listOf(PunchWatch.Work("งานประจำ", t("08:30"), t("16:30")), PunchWatch.Work("O11", t("12:30"), t("16:30")))
        val p = Plan.of(listOf(PunchClock.Alarm(Kind.IN, jobOnly, t("07:30"))), PunchClock.State(), 10, Plan(), true, t("06:00"), work = mapOf(jobOnly to work))
        val w = Watch().gets(p).rangAt(listOf(id), t("07:30")).dayOff(DayOff(day, true, t("07:31"), id))
        // The job's punch at 08:30 is gone: the shift's comes, the same hour ahead of it.
        assertEquals(t("11:30"), w.next(t("07:32")))
    }

    @Test
    fun theUndoRingsAgainThoughThePhoneHadDroppedTheAlarm() {
        val id = jobOnly.id(Kind.IN)
        val before = Watch().gets(sent(PunchClock.State(), jobOnly)).rangAt(listOf(id), t("07:30"))
        val heard = before.dayOff(DayOff(day, true, t("07:31"), id)).gets(sent(PunchClock.State().dayOff(day, true, t("07:31"), id), jobOnly))
        assertEquals(emptyList(), heard.plan.items) // CONTROL
        val undone = heard.dayOff(DayOff(day, false, t("07:31:10"), id), before.plan.items)
        assertEquals(listOf(id), undone.due(t("07:32")).map { it.id })
    }

    @Test
    fun theJobsOwnDayWhereItIsKnown() {
        val long = PunchClock.Block(t("08:30", "2026-12-21"), t("16:30"), hasJob = true)
        assertEquals(day, PunchClock.offDay(long, t("07:30", "2026-12-21"), listOf(day)))
    }
}
