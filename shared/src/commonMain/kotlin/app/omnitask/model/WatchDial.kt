package app.omnitask.model

import app.omnitask.notify.CalendarEvent
import app.omnitask.time.*
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * What the calendar watch face shows (owner, 2026-12-26, "do the real watch face"): the phone sends the days it knows as
 * one [Plan], the watch keeps the latest and draws from it, so the face also works with the phone out of reach.
 */
object WatchDial {

    /** Where the phone writes the plan: [Plan.render]'s text, gzipped, under [KEY]. */
    const val PATH = "/dial/plan"
    const val KEY = "gz"

    /** The days sent, counted from today: enough to turn the dial a week back and a month ahead. */
    const val DAYS_BACK = 7
    const val DAYS_AHEAD = 31

    /** An Omni task's blue until another colour is picked, and an event whose colour is not known. */
    const val TASK = 0xFF1EA7EE.toInt()
    const val UNKNOWN = 0xFF12A59A.toInt()

    /**
     * [color] as a slice has it: itself where white words show on it, or the same hue just dark enough. Google's yellow
     * is the usual one that is not. Here so that the phone's small dial has the watch's colours.
     */
    fun tone(color: Int): Int {
        val rgb = List(3) { (color shr (16 - 8 * it) and 0xFF) / 255.0 }
        val top = rgb.max()
        val low = rgb.min()
        val light = (top + low) / 2
        val spread = top - low
        val sat = if (spread == 0.0) 0.0 else spread / (1 - abs(2 * light - 1))
        // Where each channel sits between the darkest (0) and the brightest (1): the hue, which stays.
        val place = rgb.map { if (spread == 0.0) 0.0 else (it - low) / spread }
        var l = light
        var out = rgb
        while (1.05 / (luminance(out) + .05) < 2.9 && l > .05) {
            l -= .01
            val c = (1 - abs(2 * l - 1)) * sat
            out = place.map { l - c / 2 + it * c }
        }
        return out.fold(0xFF) { all, v -> (all shl 8) or (v * 255).roundToInt().coerceIn(0, 255) }
    }

    private fun luminance(rgb: List<Double>): Double =
        rgb.map { if (it < .04045) it / 12.92 else ((it + .055) / 1.055).pow(2.4) }.let { (r, g, b) -> .2126 * r + .7152 * g + .0722 * b }

    /** Longer than one line on the watch; an address pasted whole would only fill the message. */
    private const val PLACE = 60

    /**
     * Something with a time, as epoch milliseconds, so a change of time zone moves it on the watch as on the phone.
     * [end] equals [start] for a [task], which has a time but no length. [place] shows with the countdown. [color] is ARGB, or null when unknown, and for a task when none was picked.
     */
    @Serializable
    data class Timed(val title: String, val start: Long, val end: Long, val color: Int? = null, val task: Boolean = false, val place: String = "")

    /** An all-day event from its [first] day to its [last], both included, as days since 1970. */
    @Serializable
    data class AllDay(val title: String, val first: Int, val last: Int, val color: Int? = null)

    /** Everything known from day [from] up to but not on day [until] (days since 1970). Outside it nothing is known, which is not the same as free. */
    @Serializable
    data class Plan(
        val from: Int, val until: Int, val timed: List<Timed> = emptyList(), val allDay: List<AllDay> = emptyList(),
        /** Today's tasks without a time ([WatchTodo]), which a watch app before 0.2.715 counts on its rim, and the colour picked for tasks. */
        val todos: List<WatchTodo.Todo> = emptyList(), val taskColor: Int? = null,
        /** The time of the last tick from the watch that this plan knows of, and the ticks that could not be written. */
        val heard: Long = 0, val refused: List<String> = emptyList(),
        /** The free time, or null when the phone could not tell it; and the time of the last answer about the partner it heard. */
        val open: List<WatchFree.Day>? = null, val answered: Long = 0,
    ) {
        fun render(): String = json.encodeToString(this)

        /** The same plan with fewer days ahead, for when it is too large to send whole. [endMillis]: when day [last] starts. */
        fun upTo(last: Int, endMillis: Long): Plan =
            copy(until = last, timed = timed.filter { it.start < endMillis }, allDay = allDay.filter { it.first < last }, todos = todos.filter { t -> t.runs.any { it.first < last } }, open = open?.filter { it.day < last })
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** The plan in [text], or null when it cannot be read. */
    fun parse(text: String): Plan? = runCatching { json.decodeFromString<Plan>(text) }.getOrNull()

    /**
     * The [events] and the open [tasks] with a time, from day [from] up to but not on [until]. A task without a time is not
     * on the dial but in [WatchTodo]'s list. [taskColor] is the colour picked for tasks. [millis] turns the phone's clock time into epoch milliseconds.
     */
    fun plan(events: List<CalendarEvent>, tasks: List<Task>, from: LocalDate, until: LocalDate, millis: (LocalDateTime) -> Long, place: (CalendarEvent) -> String = { "" }, taskColor: Int? = null, color: (CalendarEvent) -> Int?): Plan {
        val (whole, timed) = events.partition { it.allDay }
        val reminders = tasks.filter { it.isOpen }.mapNotNull { t -> t.reminderAt?.takeIf { it.date >= from && it.date < until }?.let { t.title to it } }.distinct()
        return Plan(
            from.toEpochDays(), until.toEpochDays(),
            (timed.map { Timed(it.title.trim(), millis(it.begin), maxOf(millis(it.begin), millis(it.end)), color(it), place = place(it).take(PLACE)) } +
                reminders.map { (title, at) -> Timed(title.trim(), millis(at), millis(at), taskColor, task = true) })
                .sortedWith(compareBy({ it.start }, { it.end }, { it.title })),
            whole.map {
                val last = if (it.end.time == LocalTime(0, 0)) it.end.date.toEpochDays() - 1 else it.end.date.toEpochDays()
                val first = it.begin.date.toEpochDays()
                AllDay(it.title.trim(), first, maxOf(first, last), color(it))
            }.sortedWith(compareBy({ it.first }, { it.last }, { it.title })),
        )
    }
}
