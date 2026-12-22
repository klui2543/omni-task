package app.omnitask.model

import app.omnitask.notify.NotifySettings
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.datetime.LocalDateTime

/** The notification card's next punch ([PunchClock.next]): December 2026, the 21st a Monday, the day job 08:30 to 16:30, lead 60. */
class PunchNextTest {
    private val on = NotifySettings(punchOn = true)
    private val facts = RealDay.Facts(job = RealDay.Job.WEEKDAYS)
    private val profile = Profile(exists = true)

    @BeforeTest
    fun thai() {
        Lang.english = false
    }

    private fun t(s: String) = LocalDateTime.parse(s)
    private fun next(now: String, state: PunchClock.State = PunchClock.State(), settings: NotifySettings = on) =
        PunchClock.next(settings, emptyList(), profile, facts, state, t(now))

    private fun line(n: PunchClock.Next, now: String, state: PunchClock.State = PunchClock.State()) =
        PunchClock.after(n, on, emptyList(), profile, facts, state, t(now), 4)?.let { PunchClock.nextAfter(it, t(now)) }

    @Test
    fun fridayEveningNamesMonday() {
        val inId = next("2026-12-25T06:00")!!.id
        val claimed = PunchClock.State().punched(inId, t("2026-12-25T07:31"))
        assertEquals(PunchClock.Kind.OUT, next("2026-12-25T07:32", claimed)!!.kind, "said to be logged: the card goes on")
        assertEquals(PunchClock.Kind.IN, next("2026-12-25T08:00", claimed)!!.kind, "and comes back while it is asked about")
        val state = PunchClock.State().logged(inId)
        val out = next("2026-12-25T15:00", state)!!
        assertEquals("ต่อไป: เข้า จันทร์ 08:30", line(out, "2026-12-25T15:00", state))
    }

    @Test
    fun aPickedEndStillShowsThePunchOut() {
        val day = t("2026-12-26T00:00")
        val shift = app.omnitask.notify.CalendarEvent(1, "เวร ER", day, t("2026-12-27T00:00"), allDay = true)
        val words = Profile(shiftWords = listOf("เวร"))
        val now = t("2026-12-26T06:00")
        fun after(state: PunchClock.State): String? {
            val n = PunchClock.next(on, listOf(shift), words, facts, state, now)!!
            return PunchClock.after(n, on, listOf(shift), words, facts, state, now, 4)?.let { PunchClock.nextAfter(it, now) }
        }
        assertNull(after(PunchClock.State()))
        val picked = PunchClock.State(ends = mapOf(day.date to kotlinx.datetime.LocalTime(20, 30)))
        assertEquals("ต่อไป: ออก 20:30", after(picked))
    }

    @Test
    fun beforeWorkTheCardCountsDownToPunchIn() {
        val n = next("2026-12-21T06:00")!!
        assertEquals(PunchClock.Kind.IN, n.kind)
        assertEquals(t("2026-12-21T08:30"), n.target)
        assertEquals(t("2026-12-21T07:30"), n.ringAt)
        assertEquals("ทาบบัตรเข้างาน 08:30", PunchClock.nextTitle(n))
        assertEquals("ต่อไป: ออก 16:30", line(n, "2026-12-21T06:00"))
    }

    @Test
    fun punchedInEarlyMovesTheCardToPunchOut() {
        val inId = next("2026-12-21T06:00")!!.id
        val n = next("2026-12-21T06:05", PunchClock.State().logged(inId))!!
        assertEquals(PunchClock.Kind.OUT, n.kind)
        assertEquals(t("2026-12-21T16:30"), n.target)
        assertEquals("ต่อไป: เข้า พรุ่งนี้ 08:30", line(n, "2026-12-21T06:05", PunchClock.State().logged(inId)))
    }

    @Test
    fun notPunchedInAfterTheStartStaysOnPunchIn() {
        val n = next("2026-12-21T09:00")!!
        assertEquals(PunchClock.Kind.IN, n.kind)
        assertEquals("ต่อไป: ออก 16:30", line(n, "2026-12-21T09:00"))
    }

    @Test
    fun aSnoozeIsTheRingTime() {
        val id = next("2026-12-21T07:40")!!.id
        val n = next("2026-12-21T07:40", PunchClock.State().snooze(id, t("2026-12-21T07:50")))!!
        assertEquals(t("2026-12-21T07:50"), n.ringAt)
    }

    @Test
    fun switchOffOrAllLoggedHasNoCard() {
        assertNull(next("2026-12-21T06:00", settings = NotifySettings(punchOn = false)))
        // The weekend has no round: the card waits for Monday.
        assertEquals(t("2026-12-28T08:30"), next("2026-12-26T06:00")!!.target)
    }

    @Test
    fun aNextDayCardAfterTheDayIsDone() {
        val s = PunchClock.State().logged("punch-in-2026-12-21T08:30").logged("punch-out-2026-12-21T08:30")
        val n = next("2026-12-21T17:00", s)!!
        assertEquals(t("2026-12-22T08:30"), n.target)
    }
}
