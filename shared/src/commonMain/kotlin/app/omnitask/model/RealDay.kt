package app.omnitask.model

import app.omnitask.notify.CalendarEvent
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import app.omnitask.time.*

/**
 * The owner's real day, read from the calendars with nothing to fill in (owner, 2026-10-29: the schedule changes
 * every day and forms are too much): the regular job on weekdays, which is in no calendar; which events are shifts
 * (every event of a shift calendar such as "SiRxShift", whose titles read "O11 รอบ 3" with no shift word); which
 * shifts are night ones, by their hours; and the days the job is off (public holidays, a day off the owner wrote in,
 * leave or a trip).
 */
object RealDay {

    /** The regular job: [days] from [from] to [to]. */
    data class Job(val days: Set<DayOfWeek>, val from: LocalTime, val to: LocalTime) {
        companion object {
            /** The owner's day job, Monday to Friday 08:30 to 16:30 (owner, 2026-10-29). */
            val WEEKDAYS = Job(
                setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
                LocalTime.of(8, 30), LocalTime.of(16, 30),
            )
        }
    }

    /**
     * What the planner knows on top of the events. Only Android passes it; without it (the web) the planner runs
     * exactly as before.
     */
    data class Facts(
        val job: Job? = null,
        /** Days the job is off from the phone's holiday calendars, with the holiday's name. */
        val daysOff: Map<LocalDate, String> = emptyMap(),
        /** Phone calendars whose every event is a shift. */
        val shiftCalendars: Set<Long> = emptySet(),
        /** Holiday calendars: their days off come through [daysOff] only, so their events are never a day away. */
        val holidayCalendars: Set<Long> = emptySet(),
        /** Calendars the owner labelled as someone else's: their events take none of the owner's time. */
        val othersCalendars: Set<Long> = emptySet(),
        /** Phone calendars' names, to say where a block comes from ("จากปฏิทินเวร SiRxShift"). */
        val calendarNames: Map<Long, String> = emptyMap(),
    ) {
        fun isOthers(e: CalendarEvent) = e.calendarId != 0L && e.calendarId in othersCalendars

        /** With the days the owner held "วันนี้หยุด" on the punch reminder: the job is off, shifts are not. */
        fun withOff(days: Set<LocalDate>): Facts =
            if (days.isEmpty()) this else copy(daysOff = daysOff + days.associateWith { tr("วันนี้หยุด", "Day off") })
    }

    /** Night hours: a shift running through any of them is a night shift. */
    val NIGHT_END: LocalTime = LocalTime.of(6, 0)

    /**
     * Bedtime the evening before a shift that starts after midnight: before a night shift the owner sleeps at 21:00 to
     * 22:00 and gets up about 01:45 (the owner's interview of 2026-10-22, kept in the project's notes, not in this repository).
     */
    val BED_BEFORE_NIGHT: LocalTime = LocalTime.of(21, 0)

    val jobTitle: String get() = tr("งานประจำ", "Day job")

    /** A calendar whose every event is a shift: its name has a shift word ("เวรรพ. Rx") or says shift ("SiRxShift"). */
    fun isShiftCalendar(name: String, profile: Profile): Boolean =
        profile.shiftWords.any { name.contains(it, ignoreCase = true) } || name.contains("shift", ignoreCase = true)

    fun isShift(e: CalendarEvent, profile: Profile, facts: Facts): Boolean =
        (e.calendarId != 0L && e.calendarId in facts.shiftCalendars) || profile.shiftWords.any { e.title.contains(it, ignoreCase = true) }

    /** A night shift: named so, or a timed shift that runs through any part of midnight to 06:00 ("O11 รอบ 3" is 02:30 to 08:30). */
    fun isNight(e: CalendarEvent, profile: Profile, facts: Facts): Boolean =
        isShift(e, profile, facts) && (profile.nightWords.any { e.title.contains(it, ignoreCase = true) } || (!e.allDay && throughNight(e)))

    private fun throughNight(e: CalendarEvent): Boolean {
        var d = e.begin.date
        while (d <= e.end.date) {
            if (maxOf(e.begin, d.atStartOfDay()) < minOf(e.end, d.atTime(NIGHT_END))) return true
            d = d.plusDays(1)
        }
        return false
    }

    /** A timed shift that starts on [day] after midnight and before 06:00: the evening before it is short. */
    fun nightStart(day: LocalDate, events: List<CalendarEvent>, profile: Profile, facts: Facts): CalendarEvent? =
        events.filter { !it.allDay && it.begin.date == day && it.begin.time < NIGHT_END && isShift(it, profile, facts) }.minByOrNull { it.begin }

    /** A shift's name with the word for it, when its own title does not say so ("เวร O11 รอบ 3"); any other event's title. */
    fun nameOf(e: CalendarEvent, profile: Profile, facts: Facts): String =
        if (isShift(e, profile, facts) && "เวร" !in e.title) tr("เวร ", "Shift ") + e.title else e.title

    /**
     * How far the shifts are posted: they come a month at a time, so a day is known when the calendar has a shift on or
     * after it ([last]), or one in its month (a month posted to its end with no shift in its last week is still posted).
     */
    class Posted(val last: LocalDate?, private val months: Set<Int>) {
        /** True for every day when there is no shift at all: an owner without shifts has nothing to wait for. */
        fun covers(day: LocalDate) = last == null || day <= last || monthOf(day) in months
    }

    private fun monthOf(d: LocalDate) = d.year * 12 + d.monthNumber

    fun posted(events: List<CalendarEvent>, profile: Profile, facts: Facts): Posted {
        val days = events.filter { !facts.isOthers(it) && isShift(it, profile, facts) }.map { it.begin.date }
        return Posted(days.maxOrNull(), days.map(::monthOf).toSet())
    }

    private val AWAY_WORDS = listOf(
        "ลางาน", "ลาพัก", "ลาป่วย", "ลากิจ", "วันลา", "วันหยุด", "หยุดงาน", "หยุดชดเชย", "พักร้อน", "เที่ยว",
        "leave", "vacation", "day off", "holiday", "trip",
    )

    /** Whole titles only: inside a longer one these are other words ("ตลาด", "เวลา", "หยุดยา"). */
    private val AWAY_TITLES = listOf("ลา", "หยุด")

    /**
     * An all-day event of the owner's that takes the whole day away from the job: a day off the owner wrote in (the
     * cabinet's special holidays are missing from Google's holiday calendar, so the owner adds them, such as "วันหยุด
     * ประชุม World bank"), leave, or a trip ("ไปนครปฐม", owner, 2026-10-29). A trip starts with "ไป" and is no errand
     * or exercise ("ไปธนาคาร", "ไปรษณีย์", "ไปวิ่ง" are not), unless it spans days. Reminders such as "ล้าง CPAP" are not.
     */
    fun isDayAway(e: CalendarEvent, facts: Facts): Boolean {
        if (!e.allDay || e.calendarId in facts.shiftCalendars || e.calendarId in facts.holidayCalendars || facts.isOthers(e)) return false
        val title = e.title.trim()
        if (title in AWAY_TITLES || AWAY_WORDS.any { title.contains(it, ignoreCase = true) }) return true
        if (!title.startsWith("ไป")) return false
        val days = e.end.date.toEpochDays() - e.begin.date.toEpochDays()
        return days >= 2 || Planner.kindOf(title) == Planner.Kind.GENERAL
    }

    private fun covers(e: CalendarEvent, day: LocalDate): Boolean {
        val last = if (e.allDay) maxOf(e.begin.date, e.end.minusNanos(1).date) else e.end.date
        return e.begin.date <= day && day <= last
    }

    /** Whether the job runs on [day]: a job day, not a holiday, and no day away. */
    fun jobOn(day: LocalDate, events: List<CalendarEvent>, facts: Facts): Boolean {
        val job = facts.job ?: return false
        if (day.dayOfWeek !in job.days || day in facts.daysOff) return false
        return events.none { isDayAway(it, facts) && covers(it, day) }
    }

    /** Ids for the job's blocks, far below the planner's own placed tasks (-1, -2, ...). */
    private const val JOB_ID = -1_000_000_000L

    /** The job as one busy block on each of [days] it runs, so the planner keeps it clear like any event. */
    fun jobBlocks(days: List<LocalDate>, events: List<CalendarEvent>, facts: Facts): List<CalendarEvent> {
        val job = facts.job ?: return emptyList()
        return days.distinct().filter { jobOn(it, events, facts) }.map { d ->
            CalendarEvent(JOB_ID - d.toEpochDays(), jobTitle, d.atTime(job.from), d.atTime(job.to))
        }
    }

    /**
     * Observances in a holiday calendar (Christmas Eve, Valentine's Day) are not days off. Google marks them in the
     * description: "วันสำคัญ" or "Observance"; a public holiday says "วันหยุดนักขัตฤกษ์" or "Public holiday".
     * A holiday with no description counts as a day off.
     */
    fun isDayOff(description: String?): Boolean {
        val d = description?.trim().orEmpty()
        return !(d.startsWith("วันสำคัญ") || d.startsWith("Observance", ignoreCase = true))
    }

    /** Only [LocalDateTime] helpers this file needs. */
    private fun maxOf(a: LocalDateTime, b: LocalDateTime) = if (a >= b) a else b
    private fun minOf(a: LocalDateTime, b: LocalDateTime) = if (a <= b) a else b
}
