package app.omnitask.notify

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
}
