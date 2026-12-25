package app.omnitask.model

import app.omnitask.notify.CalendarEvent
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Calendars Google has that the phone lacks (the owner's "Job"), read straight from Google. */
class GoogleOnlyTest {

    private fun at(text: String) = LocalDateTime.parse(text)

    @Test
    fun calendarsGoogleShowsAndThePhoneDoesNotAreKept() {
        val listed = listOf(
            GoogleOnly.Listed("me@gmail.com", "me@gmail.com"),                                  // the phone shows it
            GoogleOnly.Listed("job123@group.calendar.google.com", "Job"),                      // subscribed, never reached the phone
            GoogleOnly.Listed("hiddenOnPhone@group.calendar.google.com", "Hidden here"),       // on the phone, VISIBLE off there
            GoogleOnly.Listed("notSynced@group.calendar.google.com", "Not synced"),            // on the phone, VISIBLE on and SYNC_EVENTS off: the phone still lists it, so not read from Google
            GoogleOnly.Listed("Case@Group.Calendar.Google.com", "Case"),                       // the phone shows it, in lower case
            GoogleOnly.Listed("unticked@group.calendar.google.com", "Unticked", selected = false), // unticked in Google Calendar
            GoogleOnly.Listed("hiddenInList@group.calendar.google.com", "Hidden in Google", hidden = true),
            GoogleOnly.Listed("gone@group.calendar.google.com", "Gone", deleted = true),
            GoogleOnly.Listed("busy@group.calendar.google.com", "Free/busy only", accessRole = "freeBusyReader"),
            GoogleOnly.Listed("shared@group.calendar.google.com", "Shared", accessRole = "reader"),
        )
        // Google's id of each phone calendar from a Google account, with whether the phone shows it (VISIBLE on; SYNC_EVENTS does not matter).
        val phone = mapOf(
            "me@gmail.com" to true,
            "hiddenonphone@group.calendar.google.com" to false,
            "notsynced@group.calendar.google.com" to true, // VISIBLE=1 with SYNC_EVENTS=0 still shows on the phone
            "case@group.calendar.google.com" to true,
        )
        val picked = GoogleOnly.pick(listed, phone)
        assertEquals(
            listOf("job123@group.calendar.google.com", "hiddenOnPhone@group.calendar.google.com", "shared@group.calendar.google.com"),
            picked.map { it.googleId },
        )
        assertEquals("Job", picked.first().name)
    }

    @Test
    fun nothingListedOrEverythingShownOnThePhoneGivesNone() {
        assertEquals(emptyList(), GoogleOnly.pick(emptyList(), mapOf("me@gmail.com" to true)))
        assertEquals(emptyList(), GoogleOnly.pick(listOf(GoogleOnly.Listed("me@gmail.com", "Me")), mapOf("me@gmail.com" to true)))
        // The same calendar hidden on the phone is read from Google, so it is not lost.
        assertEquals(1, GoogleOnly.pick(listOf(GoogleOnly.Listed("me@gmail.com", "Me")), mapOf("me@gmail.com" to false)).size)
    }

    @Test
    fun shownInGoogleReadsTheListAsTheWebAppDoes() {
        // web/src/calendar.ts: selected !== false, and the list asked with minAccessRole=reader.
        assertTrue(GoogleOnly.shownInGoogle(GoogleOnly.Listed("a@x", "A")))                          // selected left out
        assertTrue(GoogleOnly.shownInGoogle(GoogleOnly.Listed("a@x", "A", selected = true)))
        assertFalse(GoogleOnly.shownInGoogle(GoogleOnly.Listed("a@x", "A", selected = false)))
        listOf("reader", "writer", "owner").forEach { assertTrue(GoogleOnly.shownInGoogle(GoogleOnly.Listed("a@x", "A", accessRole = it))) }
        assertFalse(GoogleOnly.shownInGoogle(GoogleOnly.Listed("a@x", "A", accessRole = "freeBusyReader")))
        assertEquals("reader", GoogleOnly.MIN_ACCESS_ROLE)
    }

    @Test
    fun appCalendarIdsAreToldFromThePhonesAndTheEventsStillToSync() {
        assertTrue(GoogleOnly.isAppCalendar(GoogleOnly.appId("job@x")))
        assertFalse(GoogleOnly.isAppCalendar(3))
        assertFalse(GoogleOnly.isAppCalendar(0))
        assertFalse(GoogleOnly.isAppCalendar(Int.MIN_VALUE.toLong()))
    }

    @Test
    fun appIdsStayTheSameAreBelowZeroAndApart() {
        val listed = (1..500).map { GoogleOnly.Listed("cal$it@group.calendar.google.com", "Cal $it") }
        val first = GoogleOnly.pick(listed, emptyMap())
        val again = GoogleOnly.pick(listed.reversed(), emptyMap())
        // The same id for the same calendar on every start, whatever order Google lists them in.
        assertEquals(first.associate { it.googleId to it.appId }, again.associate { it.googleId to it.appId })
        assertEquals(GoogleOnly.appId("cal1@group.calendar.google.com"), first.first { it.googleId == "cal1@group.calendar.google.com" }.appId)
        // Below every phone id (zero and up) and every id of the events still to sync (minus one to minus 2^31).
        assertTrue(first.all { it.appId <= GoogleOnly.TOP && it.appId < Int.MIN_VALUE.toLong() - 1 })
        // No two the same.
        assertEquals(first.size, first.map { it.appId }.toSet().size)
    }

    @Test
    fun idsThatWouldMeetAreToldApart() {
        // Two spellings of one id are one calendar; listed twice, it is kept once.
        val twice = GoogleOnly.pick(listOf(GoogleOnly.Listed("a@x", "A"), GoogleOnly.Listed("A@X", "A again")), emptyMap())
        assertEquals(1, twice.size)
        val events = setOf(GoogleOnly.eventId("a@x", "e1"), GoogleOnly.eventId("a@x", "e2"), GoogleOnly.eventId("b@x", "e1"))
        assertEquals(3, events.size)
        assertTrue(events.all { it <= GoogleOnly.TOP })
        assertNotEquals(GoogleOnly.appId("a@x"), GoogleOnly.appId("b@x"))
    }

    @Test
    fun googlesListIsReadWithItsOwnNamesAndFlags() {
        val body = """
            {"items":[
              {"id":"me@gmail.com","summary":"me@gmail.com","selected":true,"accessRole":"owner"},
              {"id":"job@group.calendar.google.com","summary":"Work shifts","summaryOverride":"Job","accessRole":"reader"},
              {"id":"off@group.calendar.google.com","summary":"Off","selected":false},
              {"id":"x@group.calendar.google.com","summary":"X","hidden":true},
              {"id":"y@group.calendar.google.com","deleted":true},
              {"summary":"no id"}
            ],"nextPageToken":"p2"}
        """.trimIndent()
        val (listed, next) = GoogleOnly.parseList(body)!!
        assertEquals("p2", next)
        assertEquals(
            listOf(
                GoogleOnly.Listed("me@gmail.com", "me@gmail.com", accessRole = "owner"),
                GoogleOnly.Listed("job@group.calendar.google.com", "Job", accessRole = "reader"),
                GoogleOnly.Listed("off@group.calendar.google.com", "Off", selected = false),
                GoogleOnly.Listed("x@group.calendar.google.com", "X", hidden = true),
                GoogleOnly.Listed("y@group.calendar.google.com", "y@group.calendar.google.com", deleted = true),
            ),
            listed,
        )
        // The last page has no token; an answer that is not Google's list is not "no calendars".
        assertNull(GoogleOnly.parseList("""{"items":[]}""")!!.second)
        assertNull(GoogleOnly.parseList("<html>502</html>"))
    }

    @Test
    fun eventsWithoutReadableTimesOrNotPlainAreLeftOut() {
        val cal = GoogleOnly.Cal(GoogleOnly.appId("job@x"), "job@x", "Job")
        val live = listOf(
            GoogleOnly.Live("t1", "Shift", at("2026-12-01T08:00"), at("2026-12-01T16:00"), false, true),
            GoogleOnly.Live("d1", "Off day", at("2026-12-02T00:00"), at("2026-12-03T00:00"), true, true),
            GoogleOnly.Live("n1", "(ไม่มีชื่อ)", at("2026-12-04T09:00"), at("2026-12-04T10:00"), false, true),
            GoogleOnly.Live("bad", "Unreadable", null, null, false, true),
            GoogleOnly.Live("b1", "Birthday", at("2026-12-05T00:00"), at("2026-12-06T00:00"), true, false),
        )
        val events = GoogleOnly.events(cal, live)
        assertEquals(listOf("Shift", "Off day", "(ไม่มีชื่อ)"), events.map { it.title })
        assertTrue(events.all { it.calendarId == cal.appId && it.id < 0 })
        assertEquals(true, events[1].allDay)
        assertEquals(GoogleOnly.eventId("job@x", "t1"), events[0].id)
    }

    private val job = GoogleOnly.appId("job@x")
    private fun ev(title: String, begin: String, end: String, cal: Long = job, allDay: Boolean = false, id: Long = GoogleOnly.eventId("job@x", title)) =
        CalendarEvent(id, title, at(begin), at(end), allDay, cal)

    @Test
    fun switchingTheCalendarOffInOmniHidesItsEventsAndOnBringsThemBack() {
        val copy = listOf(ev("Shift", "2026-12-01T08:00", "2026-12-01T16:00"))
        val from = at("2026-12-01T00:00")
        val to = at("2026-12-02T00:00")
        assertEquals(copy, GoogleOnly.inWindow(emptyList(), copy, from, to, null, hidden = emptySet()))
        assertEquals(emptyList(), GoogleOnly.inWindow(emptyList(), copy, from, to, null, hidden = setOf(job)))
        assertEquals(copy, GoogleOnly.inWindow(emptyList(), copy, from, to, null, hidden = setOf(5L)))
        // Asked for some calendars by id (the holidays): only those, switched off in Omni or not.
        assertEquals(copy, GoogleOnly.inWindow(emptyList(), copy, from, to, listOf(job), hidden = setOf(job)))
        assertEquals(emptyList(), GoogleOnly.inWindow(emptyList(), copy, from, to, listOf(5L), hidden = emptySet()))
    }

    @Test
    fun onlyTheWindowAndNoneThePhoneAlreadyShows() {
        val copy = listOf(
            ev("Before", "2026-11-30T08:00", "2026-11-30T10:00"),
            ev("Ends at the start", "2026-11-30T22:00", "2026-12-01T00:00"),
            ev("Runs into it", "2026-11-30T22:00", "2026-12-01T02:00"),
            ev("Inside", "2026-12-01T08:00", "2026-12-01T16:00"),
            ev("Starts at the end", "2026-12-02T00:00", "2026-12-02T01:00"),
            ev("On the phone too", "2026-12-01T18:00", "2026-12-01T19:00"),
        )
        val phone = listOf(CalendarEvent(42, "On the phone too ", at("2026-12-01T18:00"), at("2026-12-01T19:00"), false, 3))
        val got = GoogleOnly.inWindow(phone, copy, at("2026-12-01T00:00"), at("2026-12-02T00:00"), null, emptySet())
        assertEquals(listOf("Runs into it", "Inside"), got.map { it.title })
        // A title search, as the Tasks tab's search asks.
        assertEquals(listOf("Inside"), GoogleOnly.inWindow(phone, copy, at("2026-12-01T00:00"), at("2026-12-02T00:00"), null, emptySet(), "insi").map { it.title })
    }

    @Test
    fun omnisRemindersLeaveOutTheCalendarsReadFromGoogle() {
        val phoneEvent = CalendarEvent(7, "Dentist", at("2026-12-01T09:00"), at("2026-12-01T10:00"), false, 3)
        val stillToSync = CalendarEvent(-12, "Lunch", at("2026-12-01T12:00"), at("2026-12-01T13:00"), false, 3)
        val jobEvent = ev("Shift", "2026-12-01T08:00", "2026-12-01T16:00")
        assertEquals(listOf(phoneEvent, stillToSync), GoogleOnly.forReminders(listOf(phoneEvent, jobEvent, stillToSync), setOf(job)))
        assertEquals(listOf(phoneEvent, jobEvent), GoogleOnly.forReminders(listOf(phoneEvent, jobEvent), emptySet()))
    }

    @Test
    fun theCopyReadsBackTheSame() {
        val copy = GoogleOnly.Copy(
            listOf(GoogleOnly.Cal(job, "job@x", "Job \"กะ\"\nสอง"), GoogleOnly.Cal(GoogleOnly.appId("b@x"), "b@x", "B", writable = true)),
            listOf(
                ev("Shift", "2026-12-01T08:00", "2026-12-01T16:00"),
                ev("Off day", "2026-12-02T00:00", "2026-12-03T00:00", allDay = true),
                ev("(ไม่มีชื่อ)", "2026-12-04T09:30:15", "2026-12-04T10:00"),
            ),
        )
        assertEquals(copy, GoogleOnly.decode(GoogleOnly.encode(copy)))
        assertEquals(GoogleOnly.Copy.EMPTY, GoogleOnly.decode(GoogleOnly.encode(GoogleOnly.Copy.EMPTY)))
        // Nothing kept yet, or a file cut short: no copy, not an empty one that would read as "no calendars".
        assertNull(GoogleOnly.decode(null))
        assertNull(GoogleOnly.decode(""))
        assertNull(GoogleOnly.decode(GoogleOnly.encode(copy).dropLast(20)))
        assertNull(GoogleOnly.decode("""{"v":2,"calendars":[],"events":[]}"""))
    }
}
