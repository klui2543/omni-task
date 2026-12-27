package app.omnitask.model

import app.omnitask.model.RunStats.Factor
import app.omnitask.model.RunStats.Kind
import app.omnitask.model.RunStats.Topic
import app.omnitask.notify.CalendarEvent
import app.omnitask.time.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RunStatsTest {
    private val today = LocalDate(2026, 12, 27)

    /** A run [ago] days back at [pace] seconds a km. */
    private fun run(ago: Int, pace: Int, hr: Int? = 130, km: Double = 5.0, slept: Int? = null) =
        RunLog.Run(today.minusDays(ago.toLong()).atTime(5, 30), (pace * km).toInt(), km, hr, slept)

    private fun day(ago: Int, weight: Double? = null, fat: Double? = null, hr: Int? = null, slept: Int? = null) =
        RunLog.Day(today.minusDays(ago.toLong()), slept, hr, weight, fat)

    private fun data(runs: List<RunLog.Run>, days: List<RunLog.Day> = emptyList()) = RunStats.Data(runs, days)
    private fun kind(now: Int, before: Int, hr: Int = 130) =
        RunStats.verdict(data(listOf(1, 5, 9).map { run(it, now, hr) } + listOf(15, 22, 30).map { run(it, before) }), today).kind

    @Test
    fun theVerdictFollowsPaceAtTheSameHeartRate() {
        assertEquals(Kind.BETTER, kind(450, 480))
        assertEquals(Kind.WORSE, kind(500, 480))
        assertEquals(Kind.SAME, kind(475, 480))
        // Faster only because the heart worked harder.
        assertEquals(Kind.SAME, kind(462, 480, hr = 135))
    }

    @Test
    fun theEdgeDaysFallOnOneSideOnly() {
        // 13 days ago is the last of the two weeks, 14 the first of the four before, 41 their last, 42 is out.
        val runs = listOf(0, 5, 13).map { run(it, 450) } + listOf(14, 30, 41).map { run(it, 480) }
        assertEquals(Kind.BETTER, RunStats.verdict(data(runs), today).kind)
        assertEquals(Kind.UNKNOWN, RunStats.verdict(data(runs.dropLast(1) + run(42, 480)), today).kind)
    }

    @Test
    fun tooFewEasyRunsSaysHowMany() {
        val v = RunStats.verdict(data(listOf(run(1, 450), run(3, 450), run(5, 400, hr = 150), run(20, 480))), today)
        assertEquals(Kind.UNKNOWN, v.kind)
        assertContains(v.why, "ล่าสุดมี 2 ครั้ง")
        assertContains(v.why, "ก่อนหน้ามี 1 ครั้ง")
        assertEquals(Kind.UNKNOWN, RunStats.verdict(data(emptyList()), today).kind)
    }

    @Test
    fun weightIsNamedOnlyWhenBetterAndSleepOnlyWhenNot() {
        val lighter = listOf(day(2, 74.0), day(20, 75.0))
        fun verdict(now: Int, slept: Int) = RunStats.verdict(data(listOf(1, 5, 9).map { run(it, now, slept = slept) } + listOf(15, 22, 30).map { run(it, 480, slept = 440) }, lighter), today)
        assertContains(assertNotNull(verdict(450, 440).note), "1.0 กก.")
        assertContains(assertNotNull(verdict(500, 380).note), "1 ชม.")
        assertNull(verdict(500, 440).note)
    }

    @Test
    fun weeksStartOnSunday() {
        assertEquals(LocalDate(2026, 12, 27), RunPlan.weekOf(today))
        assertEquals(LocalDate(2026, 12, 20), RunPlan.weekOf(LocalDate(2026, 12, 26)))
        val weeks = RunStats.weeks(today)
        assertEquals(LocalDate(2026, 11, 22), weeks.first())
        val d = data(listOf(run(1, 480, km = 4.0), run(3, 480, km = 3.5), run(20, 480)), listOf(day(2, 74.0, 16.0, 52), day(4, 75.0)))
        assertEquals(7.5, RunStats.value(d, Topic.DISTANCE, weeks[4], today))
        assertEquals(0.0, RunStats.value(d, Topic.DISTANCE, weeks[5], today))
        assertNull(RunStats.value(d, Topic.DISTANCE, weeks[3], today))
        assertEquals(5.0, RunStats.value(d, Topic.DISTANCE, weeks[2], today))
        assertNull(RunStats.value(d, Topic.DISTANCE, weeks[1], today))
        assertEquals(74.5, RunStats.value(d, Topic.WEIGHT, weeks[4], today))
        assertEquals(52.0, RunStats.value(d, Topic.RESTING, weeks[4], today))
        assertNull(RunStats.value(d, Topic.SPEED, weeks[3], today))
    }

    @Test
    fun sleepThatGoesWithPaceIsSaid() {
        val runs = (1..12).map { run(it * 3, if (it % 2 == 0) 460 else 490, slept = if (it % 2 == 0) 450 else 320) }
        val l = RunStats.link(data(runs), Factor.SLEEP, today)
        assertEquals("นอนมากกว่า มักวิ่งเร็วกว่า", l.title)
        assertEquals(true, l.good)
        assertEquals(6 to 6, l.more!!.runs to l.less!!.runs)
        assertEquals("รออีก 1 ครั้ง", RunStats.link(data(runs.drop(1)), Factor.SLEEP, today).title)
        // All in one group: nothing to compare with.
        assertEquals("ยังเทียบไม่ได้", RunStats.link(data(runs.map { it.copy(slept = 450) }), Factor.SLEEP, today).title)
        assertEquals("ยังไม่เห็นว่าเกี่ยวกัน", RunStats.link(data(runs.map { it.copy(seconds = 2400) }), Factor.SLEEP, today).title)
    }

    @Test
    fun weightAndTrainingThatMoveTogetherAreNotToldApart() {
        // Each week a little longer, lighter and faster.
        val runs = (0 until 28).map { i -> run(84 - i * 3, 520 - i * 3, km = 3.0 + i * 0.25) }
        val days = (0 until 28).map { i -> day(84 - i * 3, 78.0 - i * 0.15) }
        for (f in listOf(Factor.TRAINING, Factor.WEIGHT)) {
            val l = RunStats.link(data(runs, days), f, today)
            assertEquals("ยังแยกไม่ออก", l.title)
            assertContains(l.why, "สวนทางกัน")
            assertTrue(l.unsure)
        }
        // Both up together.
        val up = data(runs, days.mapIndexed { i, d -> d.copy(weight = 70.0 + i * 0.15) })
        assertContains(RunStats.link(up, Factor.WEIGHT, today).why, "ขึ้นลงพร้อมกัน")
        // Weight that never moved: training is said, weight is not.
        val still = data(runs, days.map { it.copy(weight = 75.0) })
        assertEquals("ยังดูไม่ได้", RunStats.link(still, Factor.WEIGHT, today).title)
        assertEquals("ซ้อมมากกว่า มักวิ่งเร็วกว่า", RunStats.link(still, Factor.TRAINING, today).title)
    }

    @Test
    fun aRunOfTheFirstWeekHasNoTrainingBeforeIt() {
        val dots = RunStats.link(data((0..13).map { run(it, 480) }), Factor.TRAINING, today).dots
        assertEquals(7, dots.size)
        assertEquals(35.0, dots.first().x)
    }

    private val table = """
        | Wk | Start | Long km | Week km | Note |
        |---|---|---|---|---|
        | 4 | 20 Dec | 8 | 18 | down week |
        | 5 | 27 Dec | 11 | 24 | |
        | 6 | 3 Jan | 12 | 26 | |
        | 23 | 2 May | 21.1 | race | |
    """.trimIndent()

    @Test
    fun thePlansWeeksGetTheNearestYear() {
        val plan = RunPlan.parse(table, today)
        assertEquals(mapOf(LocalDate(2026, 12, 20) to 18.0, LocalDate(2026, 12, 27) to 24.0, LocalDate(2027, 1, 3) to 26.0), plan)
        assertEquals(plan, RunPlan.parse(table, LocalDate(2027, 1, 5)))
        assertTrue(RunPlan.parse("# nothing", today).isEmpty())
    }

    @Test
    fun aWeekOfNightShiftsHasNoKilometresToReach() {
        val plan = RunPlan.parse(table, today)
        assertEquals(24.0, RunPlan.km(today, plan, 1))
        assertNull(RunPlan.km(today, plan, 2))
        assertNull(RunPlan.km(today, plan, null))
        // Before the plan counted night shifts.
        assertEquals(18.0, RunPlan.km(LocalDate(2026, 12, 20), plan, 5))
    }

    @Test
    fun nightShiftsAreCountedByTheirMorning() {
        fun e(id: Long, from: String, to: String, name: String = "O11 รอบ 3") = CalendarEvent(id, name, LocalDateTime.parse(from), LocalDateTime.parse(to), calendarId = 7)
        val facts = RealDay.Facts(shiftCalendars = setOf(7L))
        val events = listOf(
            e(1, "2026-12-27T02:30", "2026-12-27T08:30"), e(2, "2026-12-28T02:30", "2026-12-28T08:30"),
            e(3, "2026-12-29T16:30", "2026-12-29T21:30", "O11 รอบ 1"), e(4, "2027-01-03T02:30", "2027-01-03T08:30"),
        )
        assertEquals(2, RunPlan.nights(events, Profile(), facts, today))
        assertEquals(1, RunPlan.nights(events, Profile(), facts, today.plusDays(7)))
    }

    @Test
    fun theMarkdownHasTheRangeAskedFor() {
        val d = data(listOf(run(2, 480), run(50, 500)), listOf(day(3, 74.0)))
        val four = RunStats.markdown(d, today, all = false)
        assertContains(four, "| 2026-12-25 05:30 | 5.00 | 8:00 | 130 | ไม่มีข้อมูล | 74.0 |")
        assertFalse("2026-11-07" in four)
        assertContains(RunStats.markdown(d, today, all = true), "2026-11-07")
        assertContains(four, "สัปดาห์หน้าควรปรับอะไร 1 อย่าง")
    }

    @Test
    fun aWeekIsZeroOnlyWhenTheWatchToldSomething() {
        val weeks = RunStats.weeks(today)
        val worn = data(listOf(run(30, 480)), listOf(day(10, slept = 400)))
        assertEquals(0.0, RunStats.value(worn, Topic.DISTANCE, weeks[3], today))
        assertNull(RunStats.value(worn, Topic.DISTANCE, weeks[4], today))
        assertNull(RunStats.value(worn, Topic.DISTANCE, weeks[5], today))
        // A run without its distance makes the sum unknown.
        assertNull(RunStats.value(data(listOf(run(2, 480), run(3, 480).copy(km = null))), Topic.DISTANCE, weeks[4], today))
    }

    @Test
    fun aMonthNotReadIsNeverZero() {
        val d = RunStats.Data((30..41).map { run(it, 480) }, emptyList(), setOf("2026-12"))
        for (w in RunStats.weeks(today).drop(1)) assertNull(RunStats.value(d, Topic.DISTANCE, w, today))
        val v = RunStats.verdict(d, today)
        assertEquals(Kind.UNKNOWN, v.kind)
        assertContains(v.why, "2026-12")
        assertContains(RunStats.markdown(d, today, true, "อ่านไม่ได้"), "ข้อควรระวัง: อ่านไม่ได้")
        // An older one that is not compared changes nothing.
        val ok = listOf(1, 5, 9).map { run(it, 450) } + listOf(15, 22, 30).map { run(it, 480) }
        assertEquals(Kind.BETTER, RunStats.verdict(RunStats.Data(ok, emptyList(), setOf("2026-09")), today).kind)
    }

    @Test
    fun twoPercentIsTheLine() {
        assertEquals(Kind.SAME, kind(491, 500))
        assertEquals(Kind.BETTER, kind(489, 500))
    }

    @Test
    fun shortRunsAreNotWeighed() {
        val runs = listOf(1, 5, 9).map { run(it, 450, km = 0.9) } + listOf(15, 22, 30).map { run(it, 480) }
        assertEquals(Kind.UNKNOWN, RunStats.verdict(data(runs), today).kind)
    }

    @Test
    fun equalWeightsAreNotSplit() {
        // Ten runs at one weight and the last two heavier, faster all along.
        val runs = (0 until 12).map { run(60 - it * 5, 500 - it * 4) }
        fun link(of: (Int) -> Double) = RunStats.link(data(runs, (0 until 12).map { day(60 - it * 5, of(it)) }), Factor.WEIGHT, today)
        assertEquals("ยังเทียบไม่ได้", link { if (it < 10) 70.0 else 71.0 }.title)
        // Six at the lowest weight are all on the light side, though a third is four.
        val l = link { if (it < 6) 70.0 else 70.0 + it }
        assertEquals(6 to 4, l.less!!.runs to l.more!!.runs)
    }

    @Test
    fun whatIsNotCheckedIsSaid() {
        val runs = (0 until 14).map { run(80 - it * 5, 500 - it * 5, km = 3.0 + it * 0.5) }
        val l = RunStats.link(data(runs), Factor.TRAINING, today)
        assertEquals(true, l.good)
        assertContains(l.why, "ยังไม่รู้ว่าน้ำหนักเปลี่ยน")
    }

    @Test
    fun onlyTheLastTwelveWeeksAreLinkedAndAWeighingLastsSevenDays() {
        val runs = listOf(83, 84, 90).map { run(it, 480, slept = 400) }
        assertEquals(1, RunStats.link(data(runs), Factor.SLEEP, today).dots.size)
        val weighed = data(listOf(run(3, 480), run(2, 480)), listOf(day(10, 74.0)))
        assertEquals(1, RunStats.link(weighed, Factor.WEIGHT, today).dots.size)
    }

    @Test
    fun thePartnersNightsAndAllDayNamesInNights() {
        fun e(id: Long, calendar: Long) = CalendarEvent(id, "เวรดึก", LocalDateTime.parse("2026-12-28T00:00"), LocalDateTime.parse("2026-12-29T00:00"), allDay = true, calendarId = calendar)
        val facts = RealDay.Facts(shiftCalendars = setOf(7L), othersCalendars = setOf(9L))
        assertEquals(1, RunPlan.nights(listOf(e(1, 7)), Profile(), facts, today))
        assertEquals(0, RunPlan.nights(listOf(e(1, 9)), Profile(), facts, today))
    }

    @Test
    fun aWeekHalfInAMonthNotReadIsNotKnown() {
        // 29 and 30 November were read, the rest of that week is December's.
        val d = RunStats.Data(listOf(run(27, 480)), emptyList(), setOf("2026-12"))
        assertNull(RunStats.value(d, Topic.DISTANCE, LocalDate(2026, 11, 29), today))
        assertContains(RunStats.link(d, Factor.TRAINING, today).why, "2026-12")
        val lost = RunStats.Data(emptyList(), emptyList(), lost = true)
        assertContains(RunStats.verdict(lost, today).why, "อ่านโน้ตการวิ่งไม่ได้")
        assertEquals("ยังสรุปไม่ได้", RunStats.link(lost, Factor.SLEEP, today).title)
    }

    @Test
    fun aWeekWithoutTheWatchBeforeARunIsNoTraining() {
        val d = data(listOf(run(40, 480), run(20, 480), run(18, 480)))
        assertEquals(listOf(5.0), RunStats.link(d, Factor.TRAINING, today).dots.map { it.x })
    }

    @Test
    fun theWeekBegunLeansOnTheLastOneForTwoDaysOnly() {
        val d = data(listOf(run(2, 480)))
        assertEquals(0.0, RunStats.value(d, Topic.DISTANCE, today, today.plusDays(1)))
        assertNull(RunStats.value(d, Topic.DISTANCE, today, today.plusDays(2)))
    }
}
