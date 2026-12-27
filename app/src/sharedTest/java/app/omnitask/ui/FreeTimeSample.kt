package app.omnitask.ui

import app.omnitask.data.FreeTimeSource
import app.omnitask.data.RunAdvice
import app.omnitask.model.DayFill
import app.omnitask.model.FreeTime
import app.omnitask.model.Profile
import app.omnitask.model.RealDay
import app.omnitask.model.RunLog
import app.omnitask.model.RunPlan
import app.omnitask.model.RunSuggest
import app.omnitask.model.SleepSession
import app.omnitask.notify.CalendarEvent
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

/** The free time of the mock the owner picked: 22 December 2026 at 17:00, with the shifts of then to January. */
object FreeTimeSample {
    val now = LocalDateTime.parse("2026-12-22T17:00")

    private const val PARTNER_ID = 100L

    private fun input(): DayFill.Input {
        var id = 1L
        fun shift(day: String, from: String, to: String, name: String) = CalendarEvent(id++, name, LocalDateTime.parse("${day}T$from"), LocalDateTime.parse("${day}T$to"), calendarId = 7)
        val shifts = listOf("2026-12-22", "2026-12-24", "2026-12-26", "2026-12-27", "2026-12-28", "2026-12-30", "2027-01-05", "2027-01-07", "2027-01-09", "2027-01-10", "2027-01-21")
            .map { shift(it, "02:30", "08:30", "O11 รอบ 3") } +
            listOf("2026-12-23", "2026-12-28", "2027-01-03").map { shift(it, "16:30", "21:30", "O11 รอบ 1") } + shift("2027-01-16", "08:30", "16:30", "I-8 รอบกลางวัน")
        val dentist = CalendarEvent(id, "หมอฟัน", LocalDateTime.parse("2026-12-31T11:00"), LocalDateTime.parse("2026-12-31T12:00"), calendarId = 3)
        val facts = RealDay.Facts(
            job = RealDay.Job.WEEKDAYS, daysOff = mapOf(LocalDate.parse("2026-12-31") to "วันสิ้นปี", LocalDate.parse("2027-01-01") to "วันขึ้นปีใหม่"), shiftCalendars = setOf(7L),
        )
        return DayFill.Input(
            emptyList(), shifts + dentist, Profile(wake = LocalTime(7, 0), sleep = LocalTime(22, 30)), facts, now,
            // As the watch would have it once Saturday's catch-up sleep is over, so the day view has one to draw.
            sleeps = listOf(SleepSession(LocalDateTime.parse("2026-12-26T09:30"), LocalDateTime.parse("2026-12-26T13:30"))),
        )
    }

    fun read(): FreeTimeSource.Read.Ok {
        val input = input()
        // The partner's calendar, made up: busy into tonight and Saturday, away for two days.
        fun theirs(title: String, from: String, to: String, allDay: Boolean = false) = CalendarEvent(PARTNER_ID + from.hashCode(), title, LocalDateTime.parse(from), LocalDateTime.parse(to), allDay, calendarId = 5)
        val partner = listOf(
            theirs("ประชุม", "2026-12-22T19:00", "2026-12-22T20:00"), theirs("เรียนพิเศษ", "2026-12-26T15:00", "2026-12-26T17:00"),
            theirs("ไปต่างจังหวัด", "2027-01-02T00:00", "2027-01-04T00:00", allDay = true),
        )
        val days = FreeTime.withPartner(FreeTime.days(input, now.date, LocalDate.parse("2027-01-31")), partner)
        return FreeTimeSource.Read.Ok(days, noHolidays = false, FreeTimeSource.Partner.READ)
    }

    /** The next training session from the same shifts and the plan's numbers as they are in the vault, at [now]. */
    fun run(runs: List<RunLog.Run>? = listOf(RunLog.Run(LocalDateTime.parse("2026-12-20T06:00"), 4800, 10.0, 132, 430)), now: LocalDateTime = this.now): RunAdvice.Read.Ok {
        val input = input()
        val span = RunSuggest.span(now.date)
        val plan = RunSuggest.parse(NUMBERS, LONG_RUNS, now.date)!!
        return RunAdvice.Read.Ok(RunSuggest.advise(FreeTime.days(input, span.start, span.endInclusive), now, plan, { RunPlan.nights(input.events, input.profile, input.facts, it) }, runs))
    }

    private const val NUMBERS = """
| Setting | Value |
|---|---|
| Long run starts | 05:30 |
| Easy run starts | 06:00 |
| Evening starts | 17:00 |
| Speed day starts | 16:00 |
| Minutes per km | 8 |
| Strength minutes | 60 |
| Speed minutes | 60 |

| From | To | Easy | Speed | Strength | By nights |
|---|---|---|---|---|---|
| 2026-12-06 | 2027-01-30 | 3 | 1 | 2 | yes |

| Nights from | Easy | Speed | Strength | Long run | Easy minutes |
|---|---|---|---|---|---|
| 2 | 2 | 0 | 1 | yes | |
| 4 | 2 | 0 | 0 | 7h | 20-30 |
"""
    private const val LONG_RUNS = """
| Wk | Start | Long km | Week km | Note |
|---|---|---|---|---|
| 4 | 20 Dec | 8 | 18 | down week |
| 5 | 27 Dec | 11 | 24 | |
| 6 | 3 Jan | 12 | 26 | |
| 7 | 10 Jan | 13 | 28 | |
| 8 | 17 Jan | 9 | 20 | |
"""
}
