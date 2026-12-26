package app.omnitask.wear.face

import app.omnitask.model.WatchDial
import app.omnitask.model.WatchTodo
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap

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
    /** The count of tasks on the rim: how many are left on a day since 1970, and its colour. */
    private val count: (Long) -> Int = { 0 }, val todoTone: Int = Dial.TODO,
) {
    /** Events and reminders in the order they start. */
    val events: List<Event> = events.sortedWith(ORDER)

    /** How many tasks are left on the day of [minute]. */
    fun left(minute: Long): Int = counted.getOrPut(Math.floorDiv(minute, DAY)) { count(Math.floorDiv(minute, DAY)) }

    // Asked for with every drawing, on the screen's thread and on the pictures'.
    private val counted = ConcurrentHashMap<Long, Int>()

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

        /** [ticks]: made on this watch, some maybe not heard by the phone yet. */
        fun of(plan: WatchDial.Plan, zone: ZoneId = ZoneId.systemDefault(), ticks: List<WatchTodo.Tick> = emptyList()): DialBook {
            fun minute(ms: Long) = minuteOf(LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone))
            return DialBook(
                plan.from * DAY, plan.until * DAY,
                plan.timed.map { Event(it.title, minute(it.start), minute(it.end), it.color ?: if (it.task) Dial.TASK else WatchDial.UNKNOWN, it.task, it.place) },
                plan.allDay.map { WholeDay(it.title, it.first.toLong(), it.last.toLong(), it.color ?: WatchDial.UNKNOWN) },
                count = { day -> WatchTodo.rows(plan, ticks, day.toInt()).count { !it.done } },
                todoTone = plan.taskColor?.let(WatchDial::tone) ?: Dial.TODO,
            )
        }
    }
}
