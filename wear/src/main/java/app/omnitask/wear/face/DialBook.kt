package app.omnitask.wear.face

import app.omnitask.model.WatchDial
import app.omnitask.model.WatchFree
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** One thing on the dial. Times are minutes since 1970 on the watch's own clock, so days join up without a gap. */
data class Event(val title: String, val start: Long, val end: Long, val color: Int, val task: Boolean = false, val place: String = "") {
    /** [color] as it is drawn: dark enough for white words on it. */
    val tone: Int by lazy { WatchDial.tone(color) }

    /** Too short for a slice: drawn as a line at its time. */
    val isLine: Boolean get() = end - start < SHORT

    companion object {
        const val SHORT = 16L
    }
}

/** Time from minute [from] to minute [to] since 1970. */
data class Stretch(val from: Long, val to: Long)

/** An all-day event, from its [first] day to its [last], both included, as days since 1970. */
data class WholeDay(val title: String, val first: Long, val last: Long, val color: Int) {
    val tone: Int by lazy { WatchDial.tone(color) }
}

/**
 * The schedule the phone sent, on this watch's clock. Known from minute [from] up to [until]; past that the dial must not
 * say that the time is free.
 */
class DialBook(
    val from: Long, val until: Long, events: List<Event>, val wholeDays: List<WholeDay>,
    /** When the owner is free, and of that when the partner is too, may be, and is not. */
    val free: List<Stretch> = emptyList(), val both: List<Stretch> = emptyList(), val maybe: List<Stretch> = emptyList(), val busy: List<Stretch> = emptyList(),
) {
    /** Events and reminders in the order they start. */
    val events: List<Event> = events.sortedWith(ORDER)

    fun knows(minute: Long) = minute in from until until

    /** Everything that touches the time between [from] and [to]. */
    fun between(from: Long, to: Long): List<Event> = events.filter { it.start < to && (it.end > from || it.start >= from) }

    /** The event [step] places after [event] (before it when negative), or null when there is none. */
    fun beside(event: Event, step: Int): Event? {
        // Itself first: a copy of an event is equal to it, and the step would stay on the pair.
        val at = events.indexOfFirst { it === event }.takeIf { it >= 0 } ?: events.indexOf(event)
        return if (at < 0) null else events.getOrNull(at + step)
    }

    companion object {
        const val DAY = 1440L
        private val ORDER = compareBy<Event>({ it.start }, { it.end }, { it.title })

        fun minuteOf(time: LocalDateTime): Long = time.toLocalDate().toEpochDay() * DAY + time.hour * 60 + time.minute

        /** [open]: [plan]'s own free time with what was answered on this watch. */
        fun of(plan: WatchDial.Plan, zone: ZoneId = ZoneId.systemDefault(), open: List<WatchFree.Day> = plan.open.orEmpty()): DialBook {
            fun minute(ms: Long) = minuteOf(LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone))
            fun stretches(of: (WatchFree.Day) -> List<WatchFree.Stretch>) = open.flatMap(of).map { Stretch(minute(it.start), minute(it.end)) }
            return DialBook(
                plan.from * DAY, plan.until * DAY,
                plan.timed.map { Event(it.title, minute(it.start), minute(it.end), it.color ?: if (it.task) Dial.TASK else WatchDial.UNKNOWN, it.task, it.place) },
                plan.allDay.map { WholeDay(it.title, it.first.toLong(), it.last.toLong(), it.color ?: WatchDial.UNKNOWN) },
                stretches { it.free }, stretches { it.both }, stretches { it.maybe }, stretches { it.busy },
            )
        }
    }
}
