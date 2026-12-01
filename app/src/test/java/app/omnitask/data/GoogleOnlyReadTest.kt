package app.omnitask.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.omnitask.model.GoogleOnly
import app.omnitask.model.tr
import kotlinx.datetime.LocalDateTime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId

/**
 * Google's answer for a calendar the phone lacks, turned into the events Omni shows: all-day and timed events, one
 * without a title, and one whose times can't be read (left out of the views).
 */
@RunWith(AndroidJUnit4::class)
class GoogleOnlyReadTest {

    private val bangkok = ZoneId.of("Asia/Bangkok")

    private fun live(json: String): GoogleOnly.Live? = GoogleCalendarCheck.read(JSONObject(json), bangkok)?.let {
        GoogleOnly.Live(it.id, it.title, it.begin, it.end, it.allDay, it.plain)
    }

    @Test
    fun googlesEventsBecomeEventsInThePhonesZone() {
        val timed = live("""{"id":"t1","summary":"Shift","start":{"dateTime":"2026-12-01T01:00:00Z"},"end":{"dateTime":"2026-12-01T09:00:00Z"}}""")!!
        assertEquals(LocalDateTime(2026, 12, 1, 8, 0), timed.begin)
        assertEquals(LocalDateTime(2026, 12, 1, 16, 0), timed.end)
        assertEquals(false, timed.allDay)

        val allDay = live("""{"id":"d1","summary":"Off","start":{"date":"2026-12-02"},"end":{"date":"2026-12-03"},"eventType":"default"}""")!!
        assertEquals(LocalDateTime(2026, 12, 2, 0, 0), allDay.begin)
        assertEquals(LocalDateTime(2026, 12, 3, 0, 0), allDay.end)
        assertEquals(true, allDay.allDay)

        val untitled = live("""{"id":"n1","start":{"dateTime":"2026-12-04T09:00:00+07:00"},"end":{"dateTime":"2026-12-04T10:00:00+07:00"}}""")!!
        assertEquals(tr("(ไม่มีชื่อ)", "(No title)"), untitled.title)

        val unreadable = live("""{"id":"x1","summary":"Broken","start":{"dateTime":"soon"},"end":{}}""")!!
        assertNull(unreadable.begin)

        val birthday = live("""{"id":"b1","summary":"Birthday","start":{"date":"2026-12-05"},"end":{"date":"2026-12-06"},"eventType":"birthday"}""")!!
        assertNull(live("""{"summary":"No id"}"""))

        val cal = GoogleOnly.Cal(GoogleOnly.appId("job@group.calendar.google.com"), "job@group.calendar.google.com", "Job")
        val events = GoogleOnly.events(cal, listOf(timed, allDay, untitled, unreadable, birthday))
        assertEquals(listOf("t1", "d1", "n1").map { GoogleOnly.eventId(cal.googleId, it) }, events.map { it.id })
        // Ids below zero: tapping opens the calendar app at that time, and the phone's store is never asked for them.
        assertTrue(events.all { it.id < 0 && it.calendarId == cal.appId })
    }
}
