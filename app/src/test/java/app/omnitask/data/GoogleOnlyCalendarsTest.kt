package app.omnitask.data

import android.Manifest
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.omnitask.model.GoogleOnly
import app.omnitask.notify.AlarmPlan
import app.omnitask.notify.CalendarEvent
import app.omnitask.notify.NotifySettings
import app.omnitask.notify.Scheduler
import app.omnitask.time.*
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows
import java.io.File
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread

/**
 * The calendars read from Google directly, on the phone's side: their events reach the views but never Omni's
 * reminders (the Google Calendar app rings them), a holiday calendar among them is known as one, and the kept copy
 * is written one round at a time.
 */
@RunWith(AndroidJUnit4::class)
class GoogleOnlyCalendarsTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private val job = GoogleOnly.Cal(GoogleOnly.appId("job@group.calendar.google.com"), "job@group.calendar.google.com", "Job")
    private val now = LocalDateTime(2026, 12, 1, 8, 0)
    private val shift = CalendarEvent(
        GoogleOnly.eventId(job.googleId, "s1"), "Shift", LocalDateTime(2026, 12, 1, 9, 0), LocalDateTime(2026, 12, 1, 10, 0), false, job.appId,
    )

    @Before fun allow() {
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
        GoogleReadMode.set(app, true)
    }

    @After fun clear() {
        GoogleOnlyCalendars.keep(app, GoogleOnly.Copy.EMPTY)
        GoogleReadMode.set(app, false)
    }

    @Test
    fun switchedOffNothingReadFromGoogleReachesTheViews() {
        app.getSharedPreferences("omni-google-read", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        assertFalse(GoogleReadMode.isOn(app))
        GoogleReadMode.set(app, true)
        GoogleOnlyCalendars.keep(app, GoogleOnly.Copy(listOf(job), listOf(shift)))
        GoogleReadMode.set(app, false)
        // The switch starts off, and off, no screen, widget or reminder sees the calendars read from Google.
        assertEquals(emptyList<CalendarEvent>(), CalendarReader.events(app, now, now.plusHours(1)))
        assertTrue(CalendarReader.calendars(app).none { it.direct })
        assertEquals(emptySet<Long>(), GoogleOnlyCalendars.ids(app))
        GoogleReadMode.set(app, true)
        assertEquals(listOf(shift), CalendarReader.events(app, now, now.plusHours(1)))
    }

    @Test
    fun theReminderPathLeavesOutTheEventsReadFromGoogle() {
        assertTrue(GoogleOnlyCalendars.keep(app, GoogleOnly.Copy(listOf(job), listOf(shift))))
        val settings = NotifySettings()
        // The views read it (the copy is in place; the phone's store has nothing here)...
        assertEquals(listOf(shift), CalendarReader.events(app, now, now.plusHours(AlarmPlan.eventReadHours(settings))))
        // ...and the reminders, read the way Scheduler reads them, do not.
        assertEquals(emptyList<CalendarEvent>(), Scheduler.readCalendar(app, now, settings))
    }

    @Test
    fun aHolidayCalendarReadFromGoogleIsKnownAsOne() {
        val holidays = GoogleOnly.Cal(
            GoogleOnly.appId("en.th#holiday@group.v.calendar.google.com"), "en.th#holiday@group.v.calendar.google.com", "Thai public days",
        )
        val named = GoogleOnly.Cal(GoogleOnly.appId("x@group.calendar.google.com"), "x@group.calendar.google.com", "วันหยุดราชการ")
        GoogleOnlyCalendars.keep(app, GoogleOnly.Copy(listOf(job, holidays, named), emptyList()))
        val cals = CalendarReader.calendars(app).filter { it.direct }.associateBy { it.id }
        assertTrue(cals.getValue(holidays.appId).holiday)
        assertTrue(cals.getValue(named.appId).holiday)
        assertFalse(cals.getValue(job.appId).holiday)
        // View only, never a calendar to add an event to.
        assertTrue(cals.values.none { it.writable })
    }

    @Test
    fun roundsKeepingTheCopyAtOnceLeaveAWholeFile() {
        val copies = (1..8).map { n -> GoogleOnly.Copy(listOf(job), List(200) { i -> shift.copy(id = GoogleOnly.eventId(job.googleId, "$n-$i"), title = "Shift $n $i") }) }
        val go = CountDownLatch(1)
        val results = BooleanArray(copies.size)
        copies.mapIndexed { i, c -> thread { go.await(); results[i] = GoogleOnlyCalendars.keep(app, c) } }.also { go.countDown() }.forEach { it.join() }
        assertTrue(results.all { it })
        val kept = GoogleOnly.decode(File(app.filesDir, "google-only-calendars.json").readText())
        assertTrue(kept in copies)
        // No half-written copy left beside it.
        assertEquals(emptyList<String>(), app.filesDir.list().orEmpty().filter { it.endsWith(".tmp") })
    }
}
