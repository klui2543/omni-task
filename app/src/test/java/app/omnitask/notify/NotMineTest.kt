package app.omnitask.notify

import app.omnitask.data.CalendarReader
import app.omnitask.data.CalendarReader.Calendar
import app.omnitask.model.Profile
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

    private fun shown(calendars: List<Calendar>, kept: Map<Long, Style> = emptyMap(), hidden: Set<Long> = emptySet()) = CalendarStyles.onWatch(calendars, hidden, kept)

    @Test fun aCalendarSharedToSeeOnlyIsNotTheOwnersWithNothingSetUp() =
        assertEquals(setOf(1L, 2L, 4L), shown(listOf(mine, shifts, job, holidays)))

    @Test fun thePartnersSwitchAndALabelSayWhoseItIs() =
        assertEquals(emptySet<Long>(), shown(listOf(mine, shifts), mapOf(1L to Style(null, "พี่สาว"), 2L to Style(null, "", partner = true))))

    @Test fun aLabelOrColourOnTheOwnersShiftsKeepsThem() =
        assertEquals(setOf(1L, 2L), shown(listOf(mine, shifts), mapOf(1L to Style(3, ""), 2L to Style(1, "เวร"))))

    @Test fun theOwnersOwnSwitchComesFirst() =
        assertEquals(setOf(2L, 3L), shown(listOf(mine, shifts, job), mapOf(1L to Style(null, "", watch = false), 3L to Style(null, "", partner = true, watch = true))))

    @Test fun oneSwitchedOffInOmniIsNotOnTheWatchEither() =
        assertEquals(setOf(2L), shown(listOf(mine, shifts), mapOf(1L to Style(null, "", watch = true)), hidden = setOf(1L)))

    @Test fun theOwnersShiftWordsCount() =
        assertEquals(setOf(5L), CalendarStyles.onWatch(listOf(calendar(5, "OT รพ.", shared = true)), emptySet(), emptyMap(), Profile(shiftWords = listOf("OT"))))

    @Test fun tasksAreOnUntilSwitchedOff() {
        assertTrue(CalendarStyles.tasksOnWatch(emptyMap()))
        assertTrue(CalendarStyles.tasksOnWatch(mapOf(CalendarStyles.TASKS to Style(2, ""))))
        assertFalse(CalendarStyles.tasksOnWatch(mapOf(CalendarStyles.TASKS to Style(null, "", watch = false))))
    }

    @Test fun googlesOwnCalendarsAreNobodyElses() {
        assertFalse(CalendarReader.isShared(200, "com.google", "addressbook#contacts@group.v.calendar.google.com"))
        assertTrue(CalendarReader.isShared(200, "com.google", "job@group.calendar.google.com"))
        assertFalse(CalendarReader.isShared(700, "com.google", "me@x"))
        assertFalse(CalendarReader.isShared(200, null, "phone"))
    }
}
