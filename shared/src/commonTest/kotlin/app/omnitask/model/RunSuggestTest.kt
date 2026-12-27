package app.omnitask.model

import app.omnitask.notify.CalendarEvent
import app.omnitask.time.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** When to train next (specs/run-suggest), on the real shifts of the end of December 2026 and the plan's own numbers. */
class RunSuggestTest {

    private val profile = Profile(exists = true, wake = LocalTime.of(7, 0), sleep = LocalTime.of(22, 30))
    private val facts = RealDay.Facts(
        job = RealDay.Job.WEEKDAYS, daysOff = mapOf(d("2026-12-31") to "วันสิ้นปี", d("2027-01-01") to "วันขึ้นปีใหม่"),
        shiftCalendars = setOf(7L), othersCalendars = setOf(5L),
    )
    private var id = 1L

    private fun d(s: String) = LocalDate.parse(s)
    private fun night(day: String, cal: Long = 7) = timed("O11 รอบ 3", "${day}T02:30", "${day}T08:30", cal)
    private fun evening(day: String) = timed("O11 รอบ 1", "${day}T16:30", "${day}T21:30")
    private fun timed(title: String, from: String, to: String, cal: Long = 7) = CalendarEvent(id++, title, LocalDateTime.parse(from), LocalDateTime.parse(to), calendarId = cal)

    /** Keeps the shifts known to the end of January. */
    private val late = evening("2027-01-29")
    private val shifts = listOf(night("2026-12-27"), night("2026-12-28"), night("2026-12-30"), evening("2026-12-28"), evening("2027-01-03"), night("2027-01-05"), night("2027-01-07"), night("2027-01-09"), late)

    private val plan = assertNotNull(RunSuggest.parse(NUMBERS, LONG_RUNS, d("2026-12-28")))

    private fun ran(at: String, km: Double?) = RunLog.Run(LocalDateTime.parse(at), 3600, km, 130, null)
    private val enough = listOf(ran("2026-12-20T06:00", 10.0), ran("2026-12-24T17:00", 5.0))

    private fun advise(now: String, events: List<CalendarEvent> = shifts, runs: List<RunLog.Run>? = enough, sleeps: List<WatchSleep> = emptyList(), plan: RunSuggest.Plan = this.plan, kept: List<RunSuggest.Session> = emptyList(), synced: String = now): RunSuggest.Advice {
        val at = LocalDateTime.parse(now)
        val span = RunSuggest.span(at.date)
        val days = FreeTime.days(DayFill.Input(emptyList(), events, profile, facts, at, DayFill.Memory()), span.start, span.endInclusive)
        return RunSuggest.advise(days, at, plan, { RunPlan.nights(events, profile, facts, it) }, runs, sleeps, RunSuggest.decode(RunSuggest.encode(kept)), LocalDateTime.parse(synced))
    }

    private fun RunSuggest.Advice.told() = sessions.map { RunSuggest.whenText(it, d("2000-01-01")) + " " + RunSuggest.what(it) }
    private fun RunSuggest.Advice.on(day: String) = sessions.firstOrNull { it.date == d(day) }

    @Test
    fun aWeekOfThreeNightsHasTwoRunsAndOneStrengthDay() {
        val a = advise("2026-12-27T00:10")
        assertEquals(3, a.week!!.nights)
        assertEquals("สัปดาห์นี้เวรดึก 3 คืน เป้าวิ่ง 2 ครั้ง เวท 1 ครั้ง วิ่งแล้ว 0 ครั้ง", RunSuggest.target(a))
        val kinds = a.week!!.sessions.map { it.kind }
        assertEquals(1, kinds.count { it == RunSuggest.Kind.LONG })
        assertEquals(1, kinds.count { it == RunSuggest.Kind.EASY })
        assertEquals(1, kinds.count { it == RunSuggest.Kind.STRENGTH })
        assertEquals(3, kinds.size)
        assertNull(RunSuggest.missing(a))
        // The long run is on the mornings with no job, no shift and no night shift after: the two holidays or Saturday.
        val long = a.week!!.sessions.first { it.kind == RunSuggest.Kind.LONG }
        assertTrue(long.date >= d("2026-12-31"))
        assertEquals(5 * 60 + 30, long.from)
    }

    /** Whatever the shifts are, no rule of the plan's is broken. */
    @Test
    fun theRulesHoldWhateverTheShifts() {
        val from = d("2026-12-27")
        // A made-up but fixed spread of shifts: bit patterns of three weeks.
        for (seed in 1..60) {
            var x = seed * 7919
            fun bit(): Boolean { x = (x * 1103 + 12345) % 1000003; return x % 5 < 2 }
            val events = (0L..14L).flatMap { i -> val day = from.plusDays(i).toString(); listOfNotNull(night(day).takeIf { bit() }, evening(day).takeIf { bit() }) } + late
            val a = advise("2026-12-27T00:10", events)
            val nights = { day: LocalDate -> events.any { it.begin.date == day && it.begin.hour == 2 } }
            a.sessions.zipWithNext().forEach { (p, q) ->
                assertTrue(p.date < q.date, "one a day, in order")
                if (p.date.plusDays(1) == q.date) assertTrue(p.kind == RunSuggest.Kind.EASY || q.kind == RunSuggest.Kind.EASY, "hard days side by side, seed $seed ${p.date}")
            }
            a.sessions.forEach { s ->
                val end = s.from + s.minutes
                val at = "seed $seed $s"
                if (nights(s.date)) assertTrue(s.kind == RunSuggest.Kind.EASY && s.minutes <= 30, at)
                if (nights(s.date.plusDays(1))) assertTrue(s.kind != RunSuggest.Kind.LONG && end <= 18 * 60 + 30, at)
                if (s.kind == RunSuggest.Kind.SPEED) assertTrue(s.from >= 16 * 60 && s.date.dayOfWeek.ordinal < 5, at)
                assertTrue(events.none { it.begin.date == s.date && it.begin < s.date.atTime(end / 60, end % 60) && it.end > s.date.atTime(s.from / 60, s.from % 60) }, at)
                val job = s.date.dayOfWeek.ordinal < 5 && s.date !in facts.daysOff
                if (job) assertTrue(s.from >= 17 * 60, at)
            }
            val nightsInWeek = (0L..6L).count { nights(from.plusDays(it)) }
            assertEquals(nightsInWeek, a.week!!.nights)
            val runs = a.week!!.sessions.count { it.kind != RunSuggest.Kind.STRENGTH }
            assertTrue(runs <= if (nightsInWeek < 2) 4 else 2, "seed $seed")
            if (nightsInWeek >= 4) assertTrue(a.week!!.sessions.none { it.kind == RunSuggest.Kind.STRENGTH || it.kind == RunSuggest.Kind.SPEED })
        }
    }

    @Test
    fun aWeekWithoutNightsHasTheFullPlan() {
        val a = advise("2026-12-27T00:10", listOf(late))
        assertEquals("สัปดาห์นี้เวรดึก 0 คืน เป้าวิ่ง 4 ครั้ง เวท 2 ครั้ง วิ่งแล้ว 0 ครั้ง", RunSuggest.target(a))
        assertEquals(6, a.week!!.sessions.size, a.told().toString())
        // Next week only three hard days fit between easy ones: the second strength day follows the speed day.
        assertEquals("วิ่งเร็วในลู่ ต่อด้วยเวทขาเบาๆ", RunSuggest.what(a.sessions.first { it.kind == RunSuggest.Kind.SPEED && it.date > d("2027-01-02") }))
        assertNull(RunSuggest.missing(a))
        // 24 less 11 km over the three other runs.
        assertTrue(a.week!!.sessions.filter { it.kind == RunSuggest.Kind.EASY }.all { it.km == 4.0 })
    }

    @Test
    fun manyNightsLeaveShortRunsAndTheLongOneWaitsOnSleep() {
        val four = listOf("2026-12-27", "2026-12-28", "2026-12-29", "2026-12-30").map { night(it) } + late
        val a = advise("2026-12-27T00:10", four)
        assertEquals(2, a.week!!.sessions.size)
        val long = a.week!!.sessions.first { it.kind == RunSuggest.Kind.LONG }
        assertTrue(long.ifSlept)
        assertEquals("วิ่งยาวเมื่อนอนมา 7 ชม. ขึ้นไป ไม่ถึงให้วิ่งเบา 20 ถึง 30 นาที", RunSuggest.care(long.copy(cut = null), null))
        assertEquals("วิ่งเบา 20 ถึง 30 นาที", RunSuggest.what(a.week!!.sessions.first { it.kind == RunSuggest.Kind.EASY }))
    }

    @Test
    fun aNewShiftMovesThePlanByItself() {
        val before = advise("2026-12-29T08:00").sessions.first { it.kind == RunSuggest.Kind.LONG }
        val after = advise("2026-12-29T08:00", shifts + night(before.date.plusDays(1).toString()))
        assertNull(after.on(before.date.toString())?.takeIf { it.kind == RunSuggest.Kind.LONG })
        assertEquals(4, after.week!!.nights)
    }

    @Test
    fun aMissedSessionIsNotMadeUpFor() {
        val whole = advise("2026-12-27T00:10").sessions
        val later = advise("2027-01-01T23:00", kept = advise("2026-12-27T00:10").keep).sessions
        assertEquals(whole.filter { it.date > d("2027-01-01") }.map { it.date to it.kind }, later.map { it.date to it.kind })
    }

    @Test
    fun whatTheWatchRecordedCounts() {
        val a = advise("2026-12-29T08:00", runs = enough + ran("2026-12-27T17:00", 11.0) + ran("2026-12-28T06:00", 4.0))
        assertEquals(2, a.done)
        assertTrue(a.sessions.filter { it.date < d("2027-01-03") }.none { it.kind != RunSuggest.Kind.STRENGTH }, a.told().toString())
        val long = a.sessions.first { it.kind == RunSuggest.Kind.LONG }
        assertTrue(long.date >= d("2027-01-03"))
        // The partner's shifts are not the owner's nights.
        assertEquals(3, advise("2026-12-29T08:00", shifts + night("2027-01-01", 5)).week!!.nights)
    }

    /** The reviewers' case: a new shift must move the long run, not lose it to a day already gone. */
    @Test
    fun aShiftAddedMidweekNeverLosesASessionToThePast() {
        val kept = advise("2026-12-27T00:10").week!!.sessions
        for (day in listOf("2026-12-31", "2027-01-01", "2027-01-02")) {
            val a = advise("2026-12-30T10:00", shifts + night(day), kept = kept)
            val now = d("2026-12-30")
            assertEquals(kept.filter { it.date < now }.map { it.date to it.kind }, a.week!!.sessions.filter { it.date < now }.map { it.date to it.kind }, "the past stays")
            val asked = a.week!!.quota.let { it.runs + it.strength }
            assertTrue(a.week!!.sessions.size + a.week!!.missing.size >= asked, "$day: ${a.week}")
        }
    }

    /** Three weeks opened again and again with every session done: what is suggested never moves by itself, and the rules hold across weeks. */
    // One spread of shifts a test: a test on JS has two seconds.
    @Test fun withNothingChangedNothingMoves() = openedAgainAndAgain(1, known = true)
    @Test fun withNothingChangedNothingMovesOnOtherShifts() = openedAgainAndAgain(2, known = true)
    @Test fun withNothingChangedNothingMovesWithoutTheWatch() = openedAgainAndAgain(3, known = false)

    private fun openedAgainAndAgain(seed: Int, known: Boolean) {
        run {
            var x = seed * 7919
            fun bit(): Boolean { x = (x * 1103 + 12345) % 1000003; return x % 7 < 2 }
            val first = d("2026-12-27")
            val events = (0L..27L).flatMap { i -> val day = first.plusDays(i).toString(); listOfNotNull(night(day).takeIf { bit() }, evening(day).takeIf { bit() }) } + late
            var kept = emptyList<RunSuggest.Session>()
            val told = HashMap<LocalDate, RunSuggest.Kind>()
            val runs = enough.toMutableList()
            for (i in 0L..16L) for (time in listOf("00:10", "05:45", "12:00", "17:10", "18:10", "21:30")) {
                val day = first.plusDays(i)
                val now = LocalDateTime.parse("${day}T$time")
                val a = advise(now.toString(), events, runs = runs.takeIf { known }, kept = kept)
                kept = a.keep
                val week = a.sessions.filter { it.date < RunPlan.weekOf(day).plusDays(7) }
                week.forEach { s -> assertEquals(told.getOrPut(s.date) { s.kind }.takeIf { time != "00:10" || day.dayOfWeek.ordinal != 6 } ?: s.kind.also { told[s.date] = it }, s.kind, "seed $seed at $now ${s.date} known $known") }
                assertEquals(told.filterKeys { it > day && it < RunPlan.weekOf(day).plusDays(7) }.keys, week.map { it.date }.filter { it > day }.toSet(), "seed $seed at $now known $known")
                a.keep.zipWithNext().forEach { (p, q) ->
                    assertTrue(p.date < q.date, "seed $seed at $now")
                    assertTrue(p.date.plusDays(1) < q.date || p.kind == RunSuggest.Kind.EASY || q.kind == RunSuggest.Kind.EASY, "hard beside hard, seed $seed at $now ${p.date}")
                }
                // Done as suggested, in by the evening.
                if (time == "18:10") a.keep.firstOrNull { it.date == day && it.kind != RunSuggest.Kind.STRENGTH }?.let { s ->
                    runs += ran("${day}T${FreeTime.hm(s.from)}", s.km ?: if (s.kind == RunSuggest.Kind.SPEED) 4.0 else 3.0)
                }
            }
        }
    }

    @Test
    fun aSessionUnderWayStaysAndCountsOnceOver() {
        val none = listOf(late)
        val whole = advise("2026-12-27T00:10", none)
        val speed = whole.week!!.sessions.first { it.kind == RunSuggest.Kind.SPEED }
        val during = advise("${speed.date}T17:40", none, kept = whole.keep)
        assertEquals(speed.date, during.next!!.date)
        val after = advise("${speed.date}T21:30", none, kept = during.keep, synced = "${speed.date}T12:00")
        assertTrue(after.sessions.none { it.kind == RunSuggest.Kind.SPEED && it.date < d("2027-01-03") })
        assertTrue(after.on(speed.date.plusDays(1).toString())?.kind.let { it == null || it == RunSuggest.Kind.EASY }, "not in from the watch yet, so not taken for missed")
    }

    @Test
    fun aLostLongRunIsAlwaysTold() {
        val a = advise("2026-12-29T22:00", runs = enough + ran("2026-12-27T17:00", 3.0) + ran("2026-12-28T06:00", 3.0))
        assertTrue(RunSuggest.missing(a)!!.contains("วิ่งยาว"))
    }

    @Test
    fun hardWorkKeepsAwayFromALongRunOnTheWatch() {
        val none = listOf(late)
        val a = advise("2026-12-27T12:00", none, runs = enough + ran("2026-12-27T06:00", 11.0))
        assertTrue(a.sessions.none { it.date == d("2026-12-27") })
        assertEquals(RunSuggest.Kind.EASY, a.on("2026-12-28")?.kind ?: RunSuggest.Kind.EASY)
        assertTrue(a.sessions.none { it.date < d("2027-01-03") && it.kind == RunSuggest.Kind.LONG })
        // Last Saturday's counts too, and one cut short by the two weeks' rule is the week's long run all the same.
        assertTrue(advise("2026-12-27T04:00", none, runs = enough + ran("2026-12-26T06:00", 9.0)).on("2026-12-27")?.kind.let { it == null || it == RunSuggest.Kind.EASY })
        val back = advise("2026-12-29T08:00", none, runs = listOf(ran("2026-12-28T06:00", 5.5)))
        assertTrue(back.sessions.none { it.date < d("2027-01-03") && it.kind == RunSuggest.Kind.LONG }, back.told().toString())
    }

    @Test
    fun oneOutingInTwoRecordingsIsOneRun() {
        val a = advise("2026-12-29T08:00", runs = enough + ran("2026-12-27T17:00", 1.0).copy(seconds = 600) + ran("2026-12-27T17:20", 3.0))
        assertEquals(1, a.done)
        assertTrue(a.sessions.any { it.kind == RunSuggest.Kind.LONG && it.date < d("2027-01-03") })
    }

    @Test
    fun hardWorkWaitsForTheSecondDayOffAfterThreeNights() {
        val a = advise("2026-12-27T00:10", listOf("2026-12-28", "2026-12-29", "2026-12-30").map { night(it) } + late)
        assertTrue(a.on("2026-12-31")?.kind.let { it == null || it == RunSuggest.Kind.EASY })
        assertEquals(RunSuggest.Kind.LONG, a.week!!.sessions.first { it.kind != RunSuggest.Kind.EASY && it.date > d("2026-12-30") }.kind)
    }

    @Test
    fun theLongRunTakesAMorningWhenThereIsOne() {
        val a = advise("2026-12-27T00:10", listOf(evening("2026-12-27"), evening("2026-12-29"), night("2027-01-02"), late))
        assertEquals(5 * 60 + 30, a.week!!.sessions.first { it.kind == RunSuggest.Kind.LONG }.from)
    }

    @Test
    fun anAppointmentThatOnlySoundsLikeTrainingTakesItsTime() {
        val talk = timed("เวทีเสวนาเภสัช", "2026-12-29T16:00", "2026-12-29T20:30", cal = 3)
        assertNull(advise("2026-12-29T08:00", shifts + talk).on("2026-12-29"))
    }

    @Test
    fun runsNotKnownAreNotCountedAsNone() {
        val a = advise("2026-12-29T08:00", runs = null)
        assertNull(a.done)
        assertFalse("วิ่งแล้ว" in RunSuggest.target(a)!!)
        assertEquals(11.0, a.sessions.first { it.kind == RunSuggest.Kind.LONG }.km)
    }

    @Test
    fun theLongRunIsHeldToTheLongestOfThirtyDays() {
        val long = { runs: List<RunLog.Run> -> advise("2026-12-29T08:00", runs = runs).sessions.first { it.kind == RunSuggest.Kind.LONG } }
        assertEquals(11.0, long(enough).km, "10 km allows 11")
        val held = long(listOf(ran("2026-12-20T06:00", 8.0)))
        assertEquals(8.5, held.km)
        assertEquals("แผนตั้งไว้ 11 กม. ลดลงเพราะไม่ควรเกินครั้งไกลสุดใน 30 วันเกิน 10%", RunSuggest.care(held, null))
        val broke = long(emptyList())
        assertEquals(5.5, broke.km)
        assertEquals(RunSuggest.Cut.BREAK, broke.cut)
        assertEquals(8.5, long(listOf(ran("2026-11-20T06:00", 20.0), ran("2026-12-20T06:00", 8.0))).km, "older than 30 days")
    }

    @Test
    fun aShortNightOnTheWatchMakesTodayLighter() {
        val whole = advise("2026-12-27T00:10")
        val long = whole.week!!.sessions.first { it.kind == RunSuggest.Kind.LONG }
        fun slept(hours: Int) = listOf(WatchSleep(long.date.atTime(5, 15).minusHours(hours.toLong()), long.date.atTime(5, 15)))
        val at = "${long.date}T05:20"
        assertEquals(RunSuggest.Kind.LONG, advise(at, sleeps = slept(8)).next!!.kind)
        assertEquals(11.0, advise(at, sleeps = slept(8)).next!!.km)
        val six = advise(at, sleeps = slept(6))
        assertEquals(7.5, six.next!!.km)
        assertEquals("นาฬิกาบันทึกนอน 6 ชม. จึงลดจาก 11 กม.", RunSuggest.care(six.next!!, six.slept))
        val five = advise(at, sleeps = slept(5))
        assertEquals(RunSuggest.Kind.EASY, five.next!!.kind)
        assertEquals("นาฬิกาบันทึกนอน 5 ชม. จึงเปลี่ยนเป็นวิ่งเบา", RunSuggest.care(five.next!!, five.slept))
        // An easy run is never more after less sleep.
        val easy = whole.week!!.sessions.first { it.kind == RunSuggest.Kind.EASY && it.date > d("2026-12-30") }
        val little = advise("${easy.date}T05:20", sleeps = listOf(WatchSleep(easy.date.atTime(0, 15), easy.date.atTime(5, 15), awake = 30)), kept = whole.week!!.sessions)
        assertEquals(270, little.slept)
        assertEquals(2.5, little.next!!.km)
        // Nothing recorded, or the night still to come: nothing is said about sleep.
        assertNull(advise(at).slept)
        assertNull(advise("${long.date}T00:30", sleeps = listOf(WatchSleep(long.date.minusDays(1).atTime(17, 30), long.date.minusDays(1).atTime(18, 0)))).slept)
    }

    @Test
    fun shiftsNotPostedAreTold() {
        val a = advise("2026-12-29T08:00", shifts.filter { it.begin.date < d("2027-01-01") })
        assertTrue(a.sessions.filter { it.date > d("2027-01-01") }.let { l -> l.isNotEmpty() && l.none { it.posted } })
    }

    @Test
    fun aRunTheOwnerPutInTheCalendarKeepsItsPlace() {
        val long = advise("2026-12-29T08:00").sessions.first { it.kind == RunSuggest.Kind.LONG }
        val mine = timed("วิ่งยาว", "${long.date}T05:30", "${long.date}T07:00", cal = 3)
        assertEquals(long.date to long.from, advise("2026-12-29T08:00", shifts + mine).sessions.first { it.kind == RunSuggest.Kind.LONG }.let { it.date to it.from })
    }

    @Test
    fun aFinishedPlanSaysSo() {
        val a = advise("2027-05-05T08:00", listOf(evening("2027-05-30")))
        assertNull(a.next)
        assertNull(RunSuggest.target(a))
        assertEquals("แผนในโน้ตจบแล้วเมื่อ 1 พ.ค.", RunSuggest.nothing(a, d("2027-05-05")))
    }

    @Test
    fun changedNumbersInTheNoteChangeTheSuggestion() {
        val later = assertNotNull(RunSuggest.parse(NUMBERS.replace("| Long run starts | 05:30 |", "| Long run starts | 05:00 |"), LONG_RUNS.replace("| 11 | 24 |", "| 9 | 24 |"), d("2026-12-28")))
        val long = advise("2026-12-29T08:00", plan = later).sessions.first { it.kind == RunSuggest.Kind.LONG }
        assertEquals(5 * 60 to 9.0, long.from to long.km)
    }

    @Test
    fun aHalfReadPlanIsNoPlan() {
        val today = d("2026-12-28")
        assertNull(RunSuggest.parse(NUMBERS, LONG_RUNS.replace("| 12 | 26 |", "| 12 | 26 km |"), today))
        assertNull(RunSuggest.parse("", LONG_RUNS, today))
        assertNull(RunSuggest.parse(NUMBERS, "", today))
        assertNull(RunSuggest.parse(NUMBERS.replace("| Evening starts | 17:00 |\n", ""), LONG_RUNS, today))
        assertNull(RunSuggest.parse(NUMBERS.replace("17:00", "ห้าโมง"), LONG_RUNS, today))
        assertNull(RunSuggest.parse(NUMBERS.replace("| 3 | 1 | 2 | yes |", "| 3 | 1 | สอง | yes |"), LONG_RUNS, today))
        assertNull(RunSuggest.parse(NUMBERS.replace("20-30", "20"), LONG_RUNS, today))
    }

    private companion object {
        /** The note as it is in the vault. */
        const val NUMBERS = """
| Setting | Value |
|---|---|
| Long run starts | 05:30 |
| Easy run starts | 06:00 |
| Evening starts | 17:00 |
| Speed day starts | 16:00 |
| Minutes per km | 8 |
| Strength minutes | 60 |
| Speed minutes | 60 |

## Sessions per week
| From | To | Easy | Speed | Strength | By nights |
|---|---|---|---|---|---|
| 2026-12-06 | 2027-01-30 | 3 | 1 | 2 | yes |
| 2027-01-31 | 2027-04-17 | 3 | 1 | 2 | yes |
| 2027-04-18 | 2027-05-01 | 3 | 0 | 1 | no |

| Nights from | Easy | Speed | Strength | Long run | Easy minutes |
|---|---|---|---|---|---|
| 2 | 2 | 0 | 1 | yes | |
| 4 | 2 | 0 | 0 | 7h | 20-30 |
"""
        const val LONG_RUNS = """
| Wk | Start | Long km | Week km | Note |
|---|---|---|---|---|
| 4 | 20 Dec | 8 | 18 | down week |
| 5 | 27 Dec | 11 | 24 | |
| 6 | 3 Jan | 12 | 26 | |
| 7 | 10 Jan | 13 | 28 | |
| 8 | 17 Jan | 9 | 20 | |
| 9 | 24 Jan | 14 | 30 | |
| 23 | 2 May | 21.1 | race | |
"""
    }
}
