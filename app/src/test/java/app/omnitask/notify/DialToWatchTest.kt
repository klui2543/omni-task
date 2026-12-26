package app.omnitask.notify

import app.omnitask.model.WatchAgenda
import app.omnitask.model.WatchDial
import java.util.Random
import java.util.zip.GZIPInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DialToWatchTest {
    private val dayMs = 86_400_000L

    private fun read(bytes: ByteArray) = WatchDial.parse(GZIPInputStream(bytes.inputStream()).readBytes().decodeToString())!!

    @Test fun aNormalScheduleGoesWhole() {
        val plan = WatchDial.Plan(100, 138, List(200) { WatchDial.Timed("ประชุมกรรมการยา", (100 + it % 38) * dayMs, (100 + it % 38) * dayMs + 3_600_000, -1) }.sortedBy { it.start })
        assertEquals(plan, read(DialToWatch.packed(plan, { it * dayMs })))
    }

    @Test fun oneTooLargeGoesWithFewerDaysAndSaysSo() {
        val random = Random(1)
        // Names that hardly compress, far more of them than anyone has.
        val timed = List(3800) { i -> WatchDial.Timed(List(40) { ('a' + random.nextInt(26)) }.joinToString(""), (100 + i / 100) * dayMs, (100 + i / 100) * dayMs + 1) }
        val bytes = DialToWatch.packed(WatchDial.Plan(100, 138, timed), { it * dayMs })
        assertTrue("${bytes.size}", bytes.size <= 90_000)
        val sent = read(bytes)
        assertTrue("${sent.until}", sent.until in 110..135)
        assertEquals("every day it says it knows is whole", timed.filter { it.start < sent.until * dayMs }, sent.timed)
    }

    @Test fun theListLosesWordsBeforeItLosesATask() {
        val random = Random(1)
        fun words(n: Int) = List(n) { ('a' + random.nextInt(26)) }.joinToString("")
        val events = List(300) { i -> WatchAgenda.Item("e$i", words(20), start = (100 + i / 4) * dayMs, end = (100 + i / 4) * dayMs + 1, lines = listOf(WatchAgenda.Line("รายละเอียด", words(2_000)))) }
        val tasks = List(100) { i -> WatchAgenda.Item("t$i", words(20), task = true, due = 900 + i, lines = listOf(WatchAgenda.Line("", words(100)))) }
        val bytes = DialToWatch.packed(WatchAgenda.Agenda(100, 199, events + tasks), { it * dayMs })
        assertTrue("${bytes.size}", bytes.size <= 90_000)
        val sent = WatchAgenda.parse(GZIPInputStream(bytes.inputStream()).readBytes().decodeToString())!!
        assertEquals("every task whole", tasks, sent.items.filter { it.task })
        assertEquals("every day", 400, sent.items.size)
        assertTrue(sent.items.first().cut)
    }
}
