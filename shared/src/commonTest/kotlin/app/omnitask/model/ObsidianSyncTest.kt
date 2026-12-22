package app.omnitask.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ObsidianSyncTest {
    private val h = 3_600_000L
    private val now = 1_000 * h

    @Test fun sixHoursWithoutObsidianShowsTheStrip() {
        assertNull(ObsidianSync.strip(now - 6 * h, now))
        assertEquals(9 * h, ObsidianSync.strip(now - 9 * h, now)?.agoMs)
        // Nothing known, or a file dated ahead of the phone's clock: no strip.
        assertNull(ObsidianSync.strip(null, now))
        assertNull(ObsidianSync.strip(now + h, now))
    }

    @Test fun theNewerOfObsidiansFilesAndTheButtonCounts() {
        assertEquals(20, ObsidianSync.lastOpen(10, 20))
        assertEquals(30, ObsidianSync.lastOpen(30, 20))
        assertEquals(10, ObsidianSync.lastOpen(10, null))
        assertNull(ObsidianSync.lastOpen(0, null))
    }

    @Test fun newAndChangedNotesCountAndGoneOnesDoNot() {
        val before = mapOf("a.md" to "1:1", "b.md" to "1:1", "c.md" to "1:1")
        assertEquals(2, ObsidianSync.changed(before, mapOf("a.md" to "1:1", "b.md" to "2:1", "d.md" to "1:1")))
        assertEquals(0, ObsidianSync.changed(before, before - "a.md"))
    }

    @Test fun agoIsInHoursThenDays() {
        assertEquals("ไม่ถึง 1 ชม. ที่แล้ว", ObsidianSync.ago(h / 2))
        assertEquals("ไม่ถึง 1 ชม. ที่แล้ว", ObsidianSync.ago(-h))
        assertEquals("47 ชม. ที่แล้ว", ObsidianSync.ago(47 * h))
        assertEquals("2 วันที่แล้ว", ObsidianSync.ago(48 * h))
    }
}
