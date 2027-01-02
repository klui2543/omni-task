package app.omnitask.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NagPlanTest {
    private val day = LocalDate(2027, 1, 2)
    private val counts = NagPlan.Counts()
    private fun block(from: String, to: String) = PunchClock.Block(LocalDateTime.parse(from), LocalDateTime.parse(to))
    private fun hours(blocks: List<PunchClock.Block>, c: NagPlan.Counts = counts) = NagPlan.day(day, blocks, c).map { it.at.hour }

    @Test
    fun aDayOffRingsThreeTimes() {
        assertEquals(NagPlan.DayKind.OFF, NagPlan.kindOf(day, emptyList()))
        assertEquals(listOf(10, 14, 19), hours(emptyList()))
        assertTrue(NagPlan.day(day, emptyList(), counts).all { it.at.minute < 20 })
    }

    @Test
    fun aDayShiftRingsOnceAnHourAfterItEnds() {
        val shift = listOf(block("2027-01-02T08:30", "2027-01-02T16:30"))
        val r = NagPlan.day(day, shift, counts).single()
        assertTrue(r.at >= LocalDateTime.parse("2027-01-02T17:30") && r.at < LocalDateTime.parse("2027-01-02T17:50"), "$r")
        assertEquals(shift.single().end, r.after)
        assertEquals(listOf(17, 20), hours(shift, NagPlan.Counts(work = 2)))
    }

    @Test
    fun anEveningShiftRingsBeforeItAndBelongsToItsOwnDay() {
        val shift = listOf(block("2027-01-02T16:30", "2027-01-03T00:30"))
        assertEquals(listOf(14), hours(shift))
        assertEquals(NagPlan.DayKind.OFF, NagPlan.kindOf(day.let { LocalDate(2027, 1, 3) }, shift))
    }

    @Test
    fun aNightShiftLetsTheOwnerSleepFirst() {
        for (b in listOf(block("2027-01-02T00:30", "2027-01-02T08:30"), block("2027-01-01T20:30", "2027-01-02T08:30"))) {
            assertEquals(NagPlan.DayKind.NIGHT, NagPlan.kindOf(day, listOf(b)))
            assertEquals(listOf(18), hours(listOf(b)))
        }
    }

    @Test
    fun itNeverRingsAtWorkOrJustBeforeIt() {
        val from = listOf(0, 8, 12, 16, 20)
        for (a in from) for (len in listOf(4, 8, 12, 16, 24)) for (n in 1..4) {
            val start = LocalDateTime(2027, 1, 2, a, 30)
            val end = LocalDateTime(LocalDate.fromEpochDays(day.toEpochDays() + (a + len) / 24), kotlinx.datetime.LocalTime((a + len) % 24, 30))
            val rings = NagPlan.day(day, listOf(PunchClock.Block(start, end)), NagPlan.Counts(n, n, n))
            assertTrue(rings.none { it.at > start && it.at < end }, "$start $end $rings")
            assertTrue(rings.all { it.at.hour in 8..22 })
        }
    }

    @Test
    fun aRingComesOnceALittleLateIsStillRungAndAnAnsweredDayIsQuiet() {
        val first = NagPlan.day(day, emptyList(), counts).first().at
        fun next(now: LocalDateTime, last: LocalDateTime?, answered: LocalDate? = null) = NagPlan.next(now, emptyList(), counts, last, answered)?.at
        val late = LocalDateTime(day, kotlinx.datetime.LocalTime(first.hour, first.minute + 5))
        assertEquals(first, next(late, null))
        assertEquals(14, next(late, first)?.hour)
        assertEquals(LocalDate(2027, 1, 3), next(late, first, day)?.date)
        assertNull(NagPlan.next(late, emptyList(), NagPlan.Counts(0, 0, 0), null, null))
    }
}
