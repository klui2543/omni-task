package app.omnitask.notify

import app.omnitask.data.CalendarReader
import app.omnitask.data.CalendarReader.Calendar
import app.omnitask.ui.CalendarStyles
import app.omnitask.ui.CalendarStyles.Style
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The watch face shows the owner's own calendars (owner, 2026-12-26). */
class NotMineTest {
    private fun calendar(id: Long, name: String, shared: Boolean = false, holiday: Boolean = false) =
        Calendar(id, name, "me@x", isGoogle = true, visible = true, writable = !shared, holiday = holiday, shared = shared)

    private val mine = calendar(1, "me@x")
    private val shifts = calendar(2, "SiRxShift")
    private val job = calendar(3, "Job", shared = true)
    private val holidays = calendar(4, "วันหยุด", shared = true, holiday = true)

    @Test fun aCalendarSharedToSeeOnlyIsNotTheOwnersWithNothingSetUp() =
        assertEquals(setOf(3L), CalendarStyles.notMine(listOf(mine, shifts, job, holidays), emptyMap()))

    @Test fun thePartnersSwitchAndALabelSayWhoseItIs() =
        assertEquals(setOf(1L, 2L), CalendarStyles.notMine(listOf(mine, shifts), mapOf(1L to Style(null, "พี่สาว"), 2L to Style(null, "", partner = true))))

    @Test fun aLabelOrColourOnTheOwnersShiftsKeepsThem() =
        assertEquals(emptySet<Long>(), CalendarStyles.notMine(listOf(mine, shifts), mapOf(1L to Style(3, ""), 2L to Style(1, "เวร"))))

    @Test fun googlesOwnCalendarsAreNobodyElses() {
        assertFalse(CalendarReader.isShared(200, "com.google", "addressbook#contacts@group.v.calendar.google.com"))
        assertTrue(CalendarReader.isShared(200, "com.google", "job@group.calendar.google.com"))
        assertFalse(CalendarReader.isShared(700, "com.google", "me@x"))
        assertFalse(CalendarReader.isShared(200, null, "phone"))
    }
}
