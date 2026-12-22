package app.omnitask.model

import app.omnitask.data.TaskLine
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RunLogTest {
    private fun at(d: Int, h: Int, m: Int, month: Int = 12) = LocalDateTime(2026, month, d, h, m)
    private fun day(d: Int) = LocalDate(2026, 12, d)
    private val run = WatchRun(at(20, 5, 30), at(20, 6, 32), 3700, 8020.0, 134, 152, 166)

    private fun merge(text: String?, runs: List<WatchRun> = emptyList(), sleep: Map<LocalDate, Int> = emptyMap(), hr: Map<LocalDate, Int> = emptyMap()) =
        RunLog.merge(text, "2026-12", runs, sleep, hr)

    @Test
    fun aNewNoteHasBothTables() {
        val out = assertNotNull(merge(null, listOf(run), mapOf(day(20) to 350), mapOf(day(20) to 52)))
        assertContains(out, "| 12-20 05:30 | 8.02 | 1:01:40 | 7:41 | 134/152 | 166 |")
        assertContains(out, "| 12-20 | 5 ชม. 50 | 52 |")
        assertTrue(out.lines().none { TaskLine.parse(it) != null }, "no line may count as a task")
    }

    @Test
    fun whatTheWatchDidNotSendIsSaid() {
        val out = assertNotNull(merge(null, listOf(run.copy(meters = null, avgHr = null, maxHr = null, cadence = null)), mapOf(day(20) to 350)))
        assertContains(out, "| 12-20 05:30 | ไม่มีข้อมูล | 1:01:40 | ไม่มีข้อมูล | ไม่มีข้อมูล | ไม่มีข้อมูล |")
        assertContains(out, "| 12-20 | 5 ชม. 50 | ไม่มีข้อมูล |")
    }

    @Test
    fun readingAgainChangesNothing() {
        val once = merge(null, listOf(run), mapOf(day(20) to 350), mapOf(day(20) to 52))
        assertEquals(once, merge(once, listOf(run), mapOf(day(20) to 350), mapOf(day(20) to 52)))
        assertEquals(once, merge(once))
    }

    @Test
    fun oldRowsAndTheOwnersWordsStay() {
        val first = assertNotNull(merge("# ของฉัน\nคำนำ\n", listOf(run), mapOf(day(20) to 350)))
        val noted = first + "\nเข่าตึงวันที่ 20\n"
        val later = WatchRun(at(22, 5, 0), at(22, 5, 40), 2405, 5100.0, 131, 146)
        val out = assertNotNull(merge(noted, listOf(later), mapOf(day(22) to 430)))
        assertTrue(out.startsWith("# ของฉัน\nคำนำ\n"))
        assertTrue(out.endsWith("\nเข่าตึงวันที่ 20\n"))
        assertContains(out, "| 12-20 05:30 | 8.02 |")
        assertContains(out, "| 12-20 | 5 ชม. 50 |")
        assertTrue(out.indexOf("| 12-20 05:30") < out.indexOf("| 12-22 05:00"))
    }

    @Test
    fun aMissingValueDoesNotWipeTheOneKept() {
        val first = merge(null, listOf(run), mapOf(day(20) to 350), mapOf(day(20) to 52))
        assertEquals(first, merge(first, listOf(run.copy(avgHr = null, maxHr = null, cadence = null)), mapOf(day(20) to 350)))
    }

    @Test
    fun theSameRunFromTwoAppsIsOneRow() {
        val copy = WatchRun(at(20, 5, 31), at(20, 6, 31), 3600)
        assertEquals(listOf(run), RunLog.distinct(listOf(copy, run)))
        // The poorer copy came in first, on its own; the fuller one takes its row's place.
        val out = assertNotNull(merge(merge(null, listOf(copy)), listOf(run)))
        assertFalse(out.contains("12-20 05:31"))
        assertContains(out, "| 12-20 05:30 | 8.02 |")
    }

    @Test
    fun aShortPieceDoesNotReplaceTheWholeRun() {
        val whole = run.copy(cadence = null)
        val piece = WatchRun(at(20, 5, 40), at(20, 5, 52), 720, 1500.0, 130, 140, 160)
        assertEquals(listOf(whole), RunLog.distinct(listOf(piece, whole)))
        val half = WatchRun(at(20, 5, 58), at(20, 6, 30), 1900, 4100.0, 140, 150, 160)
        assertEquals(listOf(whole), RunLog.distinct(listOf(half, whole)))
    }

    @Test
    fun aLongerSessionThatTellsNothingDoesNotReplaceTheRun() {
        val watch = WatchRun(at(20, 5, 30), at(20, 6, 10), 2400, 5100.0, 131, 146, 160)
        val bare = WatchRun(at(20, 5, 20), at(20, 6, 15), 3300)
        assertEquals(listOf(watch), RunLog.distinct(listOf(bare, watch)))
        // However long it is, and over two runs at once.
        val second = watch.copy(start = at(20, 6, 20), end = at(20, 6, 50), seconds = 1800)
        val long = WatchRun(at(20, 5, 0), at(20, 7, 30), 9000)
        assertEquals(listOf(watch, second), RunLog.distinct(listOf(long, second, watch)))
    }

    @Test
    fun twoRunsInADayAreTwoRows() {
        val out = assertNotNull(merge(null, listOf(run, run.copy(start = at(20, 17, 0), end = at(20, 17, 30), seconds = 1800))))
        assertContains(out, "| 12-20 05:30 |")
        assertContains(out, "| 12-20 17:00 |")
    }

    @Test
    fun brokenMarkersWriteNothing() {
        val good = assertNotNull(merge(null, listOf(run)))
        assertNull(merge(good.replace(RunLog.END, ""), listOf(run)))
        assertNull(merge(good.replace(RunLog.START, ""), listOf(run)))
        assertNull(merge(good + good, listOf(run)))
    }

    @Test
    fun onlyTheMonthsOwnRowsGoIn() {
        val out = assertNotNull(merge(null, listOf(run, run.copy(start = at(30, 5, 0, 11), end = at(30, 6, 0, 11)))))
        assertFalse(out.contains("11-30"))
    }

    @Test
    fun sleepAfterANightShiftAndNapsCount() {
        val out = RunLog.sleepByDay(
            listOf(
                WatchSleep(at(21, 21, 30), at(22, 1, 40), awake = 10),
                WatchSleep(at(22, 10, 0), at(22, 13, 0)),
                // The same nap from another app.
                WatchSleep(at(22, 10, 5), at(22, 12, 55)),
                WatchSleep(at(22, 23, 0), at(23, 6, 0)),
            ),
        )
        assertEquals(mapOf(day(22) to 240 + 180, day(23) to 420), out)
    }

    @Test
    fun windowsLineEndingsAreRead() {
        val first = assertNotNull(merge(null, listOf(run)))
        assertContains(assertNotNull(merge(first.replace("\n", "\r\n"))), "| 12-20 05:30 | 8.02 |")
    }
}
