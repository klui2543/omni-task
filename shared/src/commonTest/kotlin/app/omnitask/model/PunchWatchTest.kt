package app.omnitask.model

import app.omnitask.model.PunchClock.Kind
import app.omnitask.model.PunchWatch.Plan
import app.omnitask.model.PunchWatch.Tap
import app.omnitask.model.PunchWatch.Watch
import app.omnitask.time.*
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The phone's reminders on the watch (specs/watch-punch/eval.md). */
class PunchWatchTest {
    private fun t(s: String) = LocalDateTime.parse("2026-12-23T$s")
    private val job = PunchClock.Block(t("08:30"), t("16:30"), hasJob = true)
    private val shift = PunchClock.Block(LocalDateTime.parse("2026-12-24T16:30"), LocalDateTime.parse("2026-12-24T20:30"), endsWithShift = true)
    private val inId = job.id(Kind.IN)
    private val none = PunchClock.State()

    private fun phone(state: PunchClock.State, now: LocalDateTime, inAt: LocalDateTime = t("07:30"), last: Plan = Plan(), read: Boolean = true): Plan {
        val alarms = listOf(PunchClock.Alarm(Kind.IN, job, inAt), PunchClock.Alarm(Kind.OUT, job, t("16:30")))
        return Plan.of(alarms.filter { !PunchClock.isLogged(it.block, it.kind, state) }, state, 10, last, read, now)
    }

    /** As the data layer does: only text goes across. */
    private fun Watch.gets(p: Plan) = received(Plan.parse(p.render()))
    private val planned = Watch().gets(phone(none, t("06:00")))
    private val ringing = planned.rangAt(listOf(inId), t("07:30:01"))

    @Test
    fun ringsOnceForEachTimeWithNoPhone() {
        assertEquals(t("07:30"), planned.next(t("06:00")))
        assertEquals(emptyList(), planned.due(t("07:29:59")))
        assertEquals(listOf(inId), planned.due(t("07:30")).map { it.id })
        assertFalse(ringing.over(inId, t("07:35")))
        assertEquals(t("16:30"), ringing.next(t("07:35")), "the same time does not ring again; the punch out does")
    }

    @Test
    fun keepsRingingWhenThePhoneRingsToo() {
        val state = none.showedAt(inId, t("07:30:02"))
        val w = ringing.gets(phone(state, t("07:30:03"), inAt = t("07:40:02")))
        assertFalse(w.over(inId, t("07:30:04")))
        assertEquals(t("07:40:02"), w.next(t("07:30:04")), "the phone rings again in ten minutes, and so does the watch")
    }

    @Test
    fun ringsWhenThePhonesNewPlanBeatsTheWatchesOwnAlarm() {
        val state = none.showedAt(inId, t("07:30"))
        val w = planned.gets(phone(state, t("07:30:01"), inAt = t("07:40")))
        assertEquals(listOf(inId), w.due(t("07:30:02")).map { it.id })
    }

    @Test
    fun loggedOnThePhoneStopsTheWatch() {
        val sent = phone(none, t("06:00")).with(none.showedAt(inId, t("07:30")).logged(inId))
        val w = ringing.gets(sent)
        assertTrue(w.over(inId, t("07:31")))
        assertEquals(t("16:30"), w.next(t("07:31")))
    }

    @Test
    fun snoozedOnThePhoneStopsTheWatchUntilThen() {
        val sent = phone(none, t("06:00")).with(none.showedAt(inId, t("07:30")).snooze(inId, t("07:45")))
        val w = ringing.gets(sent)
        assertTrue(w.over(inId, t("07:31")))
        assertEquals(t("07:45"), w.next(t("07:31")))
    }

    @Test
    fun loggedOnTheWatchStaysQuietWhileThePhoneDoesNotKnow() {
        val w = ringing.tapped(Tap(inId, t("07:31")))
        assertTrue(w.over(inId, t("07:31")))
        val old = w.gets(phone(none.showedAt(inId, t("07:40")), t("07:40"), inAt = t("07:50")))
        assertEquals(t("16:30"), old.next(t("07:41")))
        assertEquals(listOf(inId), PunchWatch.news(old.taps, none, null, t("09:00")).map { it.id })
        val learned = old.gets(phone(none.logged(inId), t("09:00")))
        assertEquals(emptyList(), learned.taps)
    }

    @Test
    fun snoozedOnTheWatchRingsAgainThen() {
        val w = ringing.tapped(Tap(inId, t("07:31"), t("07:41")))
        assertTrue(w.over(inId, t("07:31")))
        assertEquals(t("07:41"), w.next(t("07:32")))
        // The phone rang at 07:30 and has not heard of the snooze.
        val old = w.gets(phone(none.showedAt(inId, t("07:30")), t("07:32"), inAt = t("07:40")))
        assertEquals(t("07:41"), old.next(t("07:33")))
        assertFalse(old.rangAt(listOf(inId), t("07:41")).over(inId, t("07:42")), "the snooze tapped before this ring does not end it")
    }

    @Test
    fun aPunchInSaidEarlyIsAskedAboutTwiceBeforeWork() {
        val first = PunchWatch.punched(inId, t("07:31"))
        assertEquals(Tap(inId, t("07:31"), t("08:00"), claim = true), first)
        // On the watch, with no phone.
        var w = ringing.tapped(first)
        assertTrue(w.over(inId, t("07:31")))
        assertEquals(t("08:00"), w.next(t("07:32")))
        w = w.rangAt(listOf(inId), t("08:00"))
        assertTrue(w.asks(w.plan.items.first()))
        w = w.tapped(PunchWatch.punched(inId, t("08:01")))
        assertEquals(t("08:20"), w.next(t("08:02")))
        w = w.rangAt(listOf(inId), t("08:20")).tapped(PunchWatch.punched(inId, t("08:20:05")))
        assertEquals(t("16:30"), w.next(t("08:21")), "tapped less than ten minutes before work, it is logged")
        assertNull(PunchWatch.punched(job.id(Kind.OUT), t("16:30")).until, "a punch out is not asked about")
        assertNull(PunchWatch.punched("punch-test-in", t("07:31")).until, "nor is a try")
    }

    @Test
    fun anAskNobodyAnswersComesAgainWithNoPhone() {
        var w = ringing.tapped(PunchWatch.punched(inId, t("07:31"))).rangAt(listOf(inId), t("08:00"))
        assertEquals(t("08:10"), w.next(t("08:01")))
        w = w.rangAt(listOf(inId), t("08:10"))
        assertEquals(t("08:20"), w.next(t("08:11")))
        // Said on the phone, which then went out of reach.
        val told = ringing.gets(phone(none, t("06:00")).with(none.showedAt(inId, t("07:30")).punched(inId, t("07:31"))))
        w = told.rangAt(listOf(inId), t("08:00"))
        assertEquals(t("08:10"), w.next(t("08:01")))
        val notYet = w.tapped(Tap(inId, t("08:01"), t("08:11")))
        assertEquals(t("08:11"), notYet.next(t("08:02")))
        assertFalse(notYet.asks(notYet.plan.items.first()), "not yet: a plain reminder again")
        // Answered on the phone: nothing at 08:10.
        val answered = w.gets(phone(none, t("06:00")).with(none.punched(inId, t("08:01"))))
        assertEquals(t("08:20"), answered.next(t("08:02")))
        val later = w.gets(phone(none, t("06:00")).with(none.snooze(inId, t("08:11"))))
        assertFalse(later.asks(later.plan.items.first()))
    }

    @Test
    fun aClaimOnThePhoneBeatsASnoozeTappedEarlierHere() {
        val tap = Tap(inId, t("07:51"), t("08:01"))
        val base = phone(none, t("06:00"))
        val w = ringing.tapped(tap).gets(base.with(none.snooze(inId, t("08:01"))))
        val claimed = w.gets(base.with(none.punched(inId, t("07:55"))))
        assertEquals(t("08:00"), claimed.next(t("07:56")))
        assertTrue(claimed.asks(claimed.plan.items.first()))
    }

    @Test
    fun outOfReachItGivesUpAnHourIntoTheRound() {
        var w = ringing.tapped(PunchWatch.punched(inId, t("07:31")))
        var rings = 0
        while (true) {
            val at = w.next(t("08:00"))!!
            if (at >= t("16:30")) break
            w = w.rangAt(listOf(inId), at)
            rings++
        }
        assertEquals(9, rings, "08:00, then every ten minutes to 09:20")
    }

    @Test
    fun aLongSnoozeDoesNotSkipTheLastAsk() {
        assertEquals(t("08:20"), PunchClock.againAt(inId, t("08:00"), claimed = true, 30))
        assertEquals(t("08:30"), PunchClock.againAt(inId, t("08:00"), claimed = false, 30))
        assertEquals(t("08:50"), PunchClock.againAt(inId, t("08:20"), claimed = true, 30))
        assertEquals(t("08:20"), PunchClock.askAt(inId, t("07:59:45")), "an ask seconds away is not one")
    }

    @Test
    fun aClaimOnThePhoneAsksOnTheWatchToo() {
        val state = none.showedAt(inId, t("07:30")).punched(inId, t("07:31"))
        assertEquals(state, PunchClock.State.parse(state.render()))
        val w = ringing.gets(phone(none, t("06:00")).with(state))
        assertTrue(w.over(inId, t("07:31")))
        assertEquals(t("08:00"), w.next(t("07:32")))
        assertTrue(w.asks(w.plan.items.first()))
        // Not yet: a plain snooze, and the reminder is itself again.
        assertFalse(inId in state.snooze(inId, t("08:11")).claimed)
        assertEquals(setOf(inId), state.punched(inId, t("08:25")).done)
        assertEquals(emptySet(), state.punched(inId, t("08:25")).claimed)
    }

    @Test
    fun theClaimFromTheWatchReachesThePhone() {
        val tap = PunchWatch.punched(inId, t("07:31"))
        assertEquals(listOf(tap), PunchWatch.parseTaps(tap.render()))
        assertEquals(listOf(tap), PunchWatch.news(listOf(tap), none.showedAt(inId, t("07:30")), null, t("07:32")))
        assertEquals(emptyList(), PunchWatch.news(listOf(tap), none.punched(inId, t("07:31")), null, t("07:32")))
    }

    @Test
    fun aRoundThatGrewAroundAClaimIsNotAskedAgain() {
        val grown = PunchClock.Block(t("02:30"), t("16:30"), hasJob = true)
        val state = none.punched(inId, t("07:31"))
        assertTrue(PunchClock.isLogged(grown, Kind.IN, state))
        assertFalse(PunchClock.isLogged(job, Kind.IN, state))
    }

    @Test
    fun theLaterSnoozeHoldsOnBoth() {
        val tap = Tap(inId, t("07:31"), t("07:41"))
        val phone = none.showedAt(inId, t("07:30")).snooze(inId, t("07:55"))
        val w = ringing.tapped(tap).gets(phone(none, t("06:00")).with(phone))
        assertEquals(t("07:55"), w.next(t("07:36")))
        assertEquals(emptyList(), PunchWatch.news(w.taps, phone, null, t("07:36")))
    }

    @Test
    fun anOldTapSentAgainChangesNothing() {
        val snooze = Tap(inId, t("07:31"), t("07:41"))
        assertEquals(listOf(snooze), PunchWatch.news(listOf(snooze), none, null, t("07:32")))
        assertEquals(emptyList(), PunchWatch.news(listOf(snooze), none, null, t("07:50")))
        assertEquals(emptyList(), PunchWatch.news(listOf(snooze), none.snooze(inId, t("08:00")), null, t("07:35")))
        assertEquals(emptyList(), PunchWatch.news(listOf(snooze, Tap(inId, t("07:31"))), none.logged(inId), null, t("07:35")))
        assertEquals(emptyList(), PunchWatch.news(listOf(Tap("nonsense", t("07:31"))), none, null, t("07:35")))
    }

    @Test
    fun namesTheWorkThePunchIsFor() {
        val round = PunchClock.Block(t("02:30"), t("16:30"), hasJob = true)
        val work = PunchWatch.work(
            listOf(
                PunchClock.Source(PunchClock.SourceKind.SHIFT, t("02:30"), t("08:30"), title = "O11\tรอบ 3\nจาก  เพลง"),
                PunchClock.Source(PunchClock.SourceKind.JOB, t("08:30"), t("16:30")),
            ),
        )
        val alarms = listOf(PunchClock.Alarm(Kind.IN, round, t("01:30")), PunchClock.Alarm(Kind.OUT, round, t("16:30")))
        val sent = Plan.of(alarms, none, 10, Plan(), true, t("01:00"), work = mapOf(round to work))
        val watch = Watch.parse(Watch().gets(sent).render())
        val (into, out) = watch.plan.items
        assertEquals("O11 รอบ 3 จาก เพลง 02:30 ถึง 08:30", into.now?.let { "${it.name} ${it.hours}" })
        assertEquals("08:30 ถึง 16:30", out.now?.hours)
        assertEquals(sent, watch.plan)
        // One from before this has the alarm lines only.
        val old = Plan.parse(sent.render().lines().filterNot { it.startsWith("work") }.joinToString("\n"))
        assertNull(old.items.first().now)
        assertEquals(sent.items.map { it.id }, old.items.map { it.id })
    }

    @Test
    fun namesTheWorkThatEndsLastOnTheWayOut() {
        val short = PunchWatch.Work("เวรสั้น", t("10:00"), t("12:00"))
        val long = PunchWatch.Work("งานประจำ", t("08:30"), t("16:30"))
        val round = PunchClock.Block(t("08:30"), t("16:30"), hasJob = true)
        fun item(kind: Kind) = PunchWatch.Item(round.id(kind), t("08:00"), t("20:00"), null, round, work = listOf(long, short))
        assertEquals(long, item(Kind.OUT).now)
        assertEquals(long, item(Kind.IN).now)
    }

    @Test
    fun aPlanThatCouldNotReadTheCalendarsKeepsTheShifts() {
        val last = Plan(listOf(PunchWatch.Item(shift.id(Kind.IN), shift.start.minusHours(1), shift.end, null, shift)))
        val now = t("06:00")
        assertTrue(shift.id(Kind.IN) in phone(none, now, last = last, read = false).items.map { it.id })
        assertFalse(shift.id(Kind.IN) in phone(none, now, last = last, read = true).items.map { it.id })
        assertFalse(shift.id(Kind.IN) in phone(none.logged(shift.id(Kind.IN)), now, last = last, read = false).items.map { it.id })
    }

    @Test
    fun aTryRingsEachTimeAndATapOnAnEarlierOneLeavesItAlone() {
        fun trial(at: LocalDateTime) = PunchWatch.Item("punch-test-in", at, at.plusMinutes(10), null, job)
        val first = Watch().received(Plan(listOf(trial(t("12:00"))))).rangAt(listOf("punch-test-in"), t("12:00"))
        val tap = Tap("punch-test-in", t("12:00:05"))
        val second = first.tapped(tap).received(Plan(listOf(trial(t("12:01")))))
        assertTrue(first.tapped(tap).over("punch-test-in", t("12:00:06")))
        assertEquals(t("12:01"), second.next(t("12:00:50")))
        assertEquals(listOf(tap), PunchWatch.news(listOf(tap), none, trial(t("12:00")), t("12:00:06")))
        assertEquals(emptyList(), PunchWatch.news(listOf(tap), none, trial(t("12:01")), t("12:00:50")))
        assertEquals(Kind.IN, trial(t("12:00")).kind)
    }

    @Test
    fun stopsForGoodWhenTheRoundIsOver() {
        assertNull(Watch(Plan(planned.plan.items.filter { it.id == inId })).next(t("16:30")))
        assertTrue(ringing.over(inId, t("16:30")))
    }

    @Test
    fun whatTheWatchKeepsReadsBack() {
        val w = ringing.tapped(Tap(inId, t("07:31"), t("07:41"))).tapped(Tap(job.id(Kind.OUT), t("16:31")))
        assertEquals(w, Watch.parse(w.render()))
        assertEquals(Watch(), Watch.parse(null))
        assertEquals(planned, Watch.parse(planned.render() + "\nalarm broken\ntap x\nrang y z"))
    }

    @Test
    fun aLengthPickedOnTheWatchHoldsUntilThePhoneHasIt() {
        val w = PunchWatch.Watch(PunchWatch.Plan(snoozeMinutes = 10)).picked(30, t("07:31"))
        assertEquals(30, w.snoozeMinutes)
        // Kept over a restart, and told to the phone.
        assertEquals(w, PunchWatch.Watch.parse(w.render()))
        assertEquals(PunchWatch.Pick(30, t("07:31")), PunchWatch.parsePick(w.outbox()))
        // A plan the phone made before it heard: still 30.
        assertEquals(30, w.received(PunchWatch.Plan(snoozeMinutes = 10)).snoozeMinutes)
        assertEquals(30, w.received(PunchWatch.Plan(snoozeMinutes = 10, pickedAt = t("07:00"))).snoozeMinutes)
        // The phone has it, or picked again since: the phone's holds.
        assertEquals(30, w.received(PunchWatch.Plan(snoozeMinutes = 30, pickedAt = t("07:31"))).snoozeMinutes)
        assertNull(w.received(PunchWatch.Plan(snoozeMinutes = 30, pickedAt = t("07:31"))).pick)
        assertEquals(5, w.received(PunchWatch.Plan(snoozeMinutes = 5, pickedAt = t("07:40"))).snoozeMinutes)
    }

    @Test
    fun thePickedTimeGoesToTheWatchWithThePlan() {
        val plan = PunchWatch.Plan(snoozeMinutes = 15, pickedAt = t("07:31"))
        assertEquals(plan, PunchWatch.Plan.parse(plan.render()))
    }

    private fun times(changed: Map<PunchWatch.Field, LocalDateTime> = emptyMap(), lead: Int = 20) =
        PunchWatch.Times(lead, 60, 0, on = true, nightOn = true, changed = changed)

    @Test
    fun theTimesAndATimeSetOnTheWatchCrossAsText() {
        val plan = Plan(times = times(mapOf(PunchWatch.Field.LEAD to t("06:00"))))
        assertEquals(plan, Plan.parse(plan.render()))
        val watch = Watch().gets(plan).changed(PunchWatch.Field.OUT_DELAY, 15, t("07:00"))
        assertEquals(watch, Watch.parse(watch.render()))
        assertEquals(listOf(PunchWatch.Change(PunchWatch.Field.OUT_DELAY, 15, t("07:00"))), PunchWatch.parseChanges(watch.outbox()))
        assertEquals(15, watch.minutes(PunchWatch.Field.OUT_DELAY))
        assertEquals(20, watch.minutes(PunchWatch.Field.LEAD))
    }

    @Test
    fun aChangeHereStaysUntilThePhoneHasOneAsLate() {
        val set = Watch().gets(Plan(times = times())).changed(PunchWatch.Field.LEAD, 45, t("07:00"))
        // A plan from before the phone heard it.
        assertEquals(45, set.gets(Plan(times = times())).minutes(PunchWatch.Field.LEAD))
        // The phone has taken it.
        val taken = set.gets(Plan(times = times(mapOf(PunchWatch.Field.LEAD to t("07:00")), lead = 45)))
        assertEquals(emptyList(), taken.changes)
        // Changed on the phone since.
        val later = set.gets(Plan(times = times(mapOf(PunchWatch.Field.LEAD to t("08:00")), lead = 90)))
        assertEquals(90, later.minutes(PunchWatch.Field.LEAD))
    }

    @Test
    fun aChangeAfterThePhonesIsTheLaterOneWithASlowClock() {
        val seen = Watch().gets(Plan(times = times(mapOf(PunchWatch.Field.LEAD to t("07:00")))))
        assertEquals(t("07:00:01"), seen.changed(PunchWatch.Field.LEAD, 45, t("06:59:50")).changes.single().at)
    }

    @Test
    fun aPhoneThatSendsNoTimesGivesNothingToSet() {
        assertNull(Watch().gets(Plan()).minutes(PunchWatch.Field.LEAD))
    }

    @Test
    fun minusAndPlusGoByFiveAndStayInRange() {
        val lead = PunchWatch.Field.LEAD
        assertEquals(25, lead.step(20, up = true))
        assertEquals(15, lead.step(20, up = false))
        assertEquals(25, lead.step(23, up = true))
        assertEquals(20, lead.step(23, up = false))
        assertEquals(1, lead.step(5, up = false))
        assertEquals(5, lead.step(1, up = true))
        assertEquals(PunchClock.MAX_MINUTES, lead.step(PunchClock.MAX_MINUTES, up = true))
        assertEquals(0, PunchWatch.Field.OUT_DELAY.step(0, up = false))
    }
}
