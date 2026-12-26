package app.omnitask.model

import app.omnitask.notify.CalendarEvent
import app.omnitask.time.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * The owner's free time on the watch's dial, and the partner's in it (owner, 2026-12-26: "show the bar my free time and
 * free together"), as [FreeTime] has them, with the partner's events of the day behind the lines ("at pink line I still
 * need to be able to see her events"). What the phone does not know about the partner is asked on the watch too; the
 * [Answer]s go back to the phone, which keeps them with its own.
 */
object WatchFree {
    /** Where the watch writes the answers the phone has not heard yet: [render]'s text under [KEY]. */
    const val TO_PHONE = "/dial/answers"
    const val KEY = "answers"

    private const val TITLE = 80
    private const val PLACE = 60

    /** From [start] to [end] in epoch milliseconds. */
    @Serializable
    data class Stretch(val start: Long, val end: Long)

    /**
     * An event of the partner's, from [start] to [end] in epoch milliseconds; both are 0 for an all-day one. [takes]:
     * whether an all-day one takes the day, null when that is not known, and [ask] when the owner is asked. A
     * [shift] takes the hours of a day at work only.
     */
    @Serializable
    data class Entry(val title: String, val start: Long = 0, val end: Long = 0, val place: String = "", val takes: Boolean? = null, val ask: Boolean = false, val shift: Boolean = false) {
        val allDay: Boolean get() = end == 0L
    }

    /**
     * What the owner has free on [day] (days since 1970), and of that what the partner has free too ([both]), may have free
     * ([maybe], until the owner answers), and is [busy] in. All three are empty when the partner's calendar is not known.
     */
    @Serializable
    data class Day(
        val day: Int, val free: List<Stretch> = emptyList(), val both: List<Stretch> = emptyList(), val maybe: List<Stretch> = emptyList(), val busy: List<Stretch> = emptyList(),
        val entries: List<Entry> = emptyList(),
    ) {
        /** The phone could read the partner's calendar: any free time is then theirs too, perhaps theirs, or taken. */
        val partnerKnown: Boolean get() = entries.isNotEmpty() || both.isNotEmpty() || maybe.isNotEmpty() || busy.isNotEmpty()
    }

    /** What was said on the watch at [at]: [busy] is true when [title] takes the partner's day. */
    @Serializable
    data class Answer(val title: String, val busy: Boolean, val at: Long)

    private val json = Json { ignoreUnknownKeys = true }

    fun render(answers: List<Answer>): String = json.encodeToString(answers)
    fun parse(text: String?): List<Answer> = text?.let { runCatching { json.decodeFromString<List<Answer>>(it) }.getOrNull() }.orEmpty()

    /**
     * What of [days] goes to the watch, up to but not on [until]. A day whose shifts are not posted is left out: it may
     * still fill up, and the dial has no room to say so. [theirs] are the partner's events, null when they were not read.
     */
    fun days(days: List<FreeTime.Day>, theirs: List<CalendarEvent>?, today: LocalDate, until: LocalDate, place: (CalendarEvent) -> String = { "" }, millis: (LocalDateTime) -> Long): List<Day> =
        days.filter { it.posted && it.date >= today && it.date < until && it.free.isNotEmpty() }.map { d ->
            fun at(minute: Int) = millis(if (minute >= 24 * 60) d.date.plusDays(1).atStartOfDay() else d.date.atStartOfDay().plusMinutes(minute.toLong()))
            fun stretches(spans: List<FreeTime.Span>) = spans.map { Stretch(at(it.from), at(it.to)) }
            val day = Day(d.date.toEpochDays(), stretches(d.free))
            if (theirs == null) return@map day
            // As it would be if every entry still to be asked about took nothing.
            val maybe = if (d.unsure) FreeTime.withPartner(listOf(d), theirs, d.theirs.filter { it.asked }.associate { FreeTime.askKey(it.title) to (it.takes ?: false) }).single().both else emptyList()
            val on = theirs.filter { it.begin < d.date.plusDays(1).atStartOfDay() && it.end > d.date.atStartOfDay() }
            // Only what an event of theirs takes: a gap too short to be time together is not theirs either.
            val busy = if (d.theirs.any { it.takes == true && !it.shift }) d.free else FreeTime.taken(d.date, on, d.theirs).flatMap { t ->
                d.free.map { FreeTime.Span(maxOf(it.from, t.from), minOf(it.to, t.to)) }.filter { it.to > it.from }
            }
            val whole = on.filter { it.allDay }.distinctBy { it.title.trim() }.map { e ->
                val known = d.theirs.firstOrNull { it.title == e.title.trim() }
                // The whole name, as the answer comes back under it.
                Entry(e.title.trim(), place = place(e).take(PLACE), takes = known?.takes, ask = d.unsure && known?.asked == true && known.takes == null, shift = known?.shift == true)
            }
            val timed = on.filter { !it.allDay }.sortedBy { it.begin }.map { Entry(it.title.trim().take(TITLE), millis(it.begin), maxOf(millis(it.begin), millis(it.end)), place(it).take(PLACE)) }
            day.copy(both = stretches(d.both), maybe = stretches(maybe), busy = stretches(busy), entries = whole + timed)
        }

    /** The days of [plan] with what was said here and the phone has yet to hear. */
    fun settled(plan: WatchDial.Plan, answers: List<Answer>): List<Day> {
        val said = answers.filter { it.at > plan.answered }.associate { FreeTime.askKey(it.title) to it.busy }
        return plan.open.orEmpty().map { d ->
            val entries = d.entries.map { e -> said[FreeTime.askKey(e.title)]?.takeIf { e.ask }?.let { e.copy(takes = it, ask = false) } ?: e }
            when {
                entries == d.entries -> d
                // One that takes the day settles it, whatever else is not known.
                entries.any { e -> e.takes == true && e !in d.entries } -> d.copy(both = emptyList(), maybe = emptyList(), busy = d.free, entries = entries.map { it.copy(ask = false) })
                entries.any { it.ask } -> d.copy(entries = entries)
                else -> d.copy(both = d.maybe, maybe = emptyList(), entries = entries)
            }
        }
    }

    /** [answers] with one more, later than all the phone heard whatever the clock did. */
    fun answered(plan: WatchDial.Plan, answers: List<Answer>, title: String, busy: Boolean, now: Long): List<Answer> {
        val at = maxOf(now, plan.answered + 1, (answers.maxOfOrNull { it.at } ?: 0) + 1)
        return answers.filter { it.at > plan.answered && FreeTime.askKey(it.title) != FreeTime.askKey(title) } + Answer(title, busy, at)
    }

    /** When [entry] is on [day], a day that starts at minute 0 of [at]'s clock; one that runs over from or into another day says only the end it has here. */
    fun time(entry: Entry, day: Int, at: (Long) -> WatchAgenda.Spot): String {
        if (entry.allDay) return tr("ทั้งวัน", "All day")
        val from = at(entry.start).takeIf { it.day == day }?.let { WatchAgenda.clock(it.minute) }
        val to = at(entry.end).let { if (it.day == day) WatchAgenda.clock(it.minute) else if (it.day == day + 1 && it.minute == 0) WatchAgenda.clock(24 * 60) else null }
        return when {
            from != null && entry.end == entry.start -> from
            from != null && to != null -> from + tr(" ถึง ", " to ") + to
            from != null -> tr("ตั้งแต่ $from", "From $from")
            to != null -> tr("ถึง $to", "Until $to")
            else -> tr("ทั้งวัน", "All day")
        }
    }
}
