package app.omnitask.model

import app.omnitask.notify.CalendarEvent
import app.omnitask.time.*
import kotlinx.datetime.LocalDate

/** One row of the list view: a task, or a calendar event or a saved link shown among the tasks of its day. */
sealed interface AgendaItem {
    /** The day the row belongs to, for the small day heads in the far groups; null for a task with no date. */
    val day: LocalDate?

    data class Of(val task: Task, override val day: LocalDate?) : AgendaItem
    data class At(val event: CalendarEvent, override val day: LocalDate) : AgendaItem
    /** A saved link with a day to look at it. */
    data class See(val link: Bookmarks.Link, override val day: LocalDate) : AgendaItem
}

/**
 * A group of the list view. [label] is what the head says and, with the grouping's name, what remembers a fold.
 * [foldedByDefault] is for "Later", which stays shut until the owner opens it (owner, 2026-12-21: "ข1").
 * [dayHeads] turns on a small head for each day inside the group (this week, next week and later; inside a day the chosen sort still applies).
 */
data class AgendaGroup(
    val label: String,
    val tone: Tone,
    val items: List<AgendaItem>,
    val foldedByDefault: Boolean = false,
    val dayHeads: Boolean = false,
) {
    val tasks get() = items.count { it is AgendaItem.Of }
    val events get() = items.count { it is AgendaItem.At }
    val links get() = items.count { it is AgendaItem.See }

    /** The count on the head: "2 งาน 4 นัด 1 ลิงก์", leaving out a part that is none. */
    val countText: String
        get() = listOfNotNull(
            tasks.takeIf { it > 0 }?.let { tr("$it งาน", "$it tasks") },
            events.takeIf { it > 0 }?.let { tr("$it นัด", "$it events") },
            links.takeIf { it > 0 }?.let { tr("$it ลิงก์", "$it links") },
        ).joinToString(" ")
}

/**
 * The list view laid out like the home widget (owner, 2026-12-21: "Should list view become like gadget view?", then
 * "ข1"): the groups of the date grouping with a Tomorrow group added, the calendar events of each day mixed in with
 * the tasks of that day, the Overdue group kept on top without events, and Later folded.
 * A saved link with a day ([Bookmarks.toSee]) comes after the tasks of that day (owner, 2026-12-22), and one whose day
 * went by unseen ([Bookmarks.overdue]) after the overdue tasks (owner, 2027-01-02).
 * Other groupings, and a list narrowed by a filter or a search, stay as they were: tasks only.
 */
object AgendaGroups {
    /** How far ahead events are laid out; the app reads about five weeks, so this stays inside what it has. */
    const val HORIZON_DAYS = 35

    /** Whether events belong in the list: only for the date grouping, and only while nothing narrows the tasks. */
    fun showsEvents(q: TaskQuery) = q.groupBy == GroupBy.DATE && q.activeFilters == 0 && q.text.isBlank()

    fun of(groups: List<TaskGroup>, events: List<CalendarEvent>, today: LocalDate, withEvents: Boolean, links: List<Bookmarks.Link> = emptyList()): List<AgendaGroup> {
        if (!withEvents) return groups.map { g -> AgendaGroup(g.label, g.tone, g.tasks.map { AgendaItem.Of(it, null) }) }
        val tones = groups.associate { it.label to it.tone }
        val tasks = groups.flatMap { it.tasks }.withIndex()
        val tomorrow = today.plusDays(1)
        val weekEnd = endOfWeek(today)

        fun place(day: LocalDate): DateBucket = when {
            day == today -> DateBucket.TODAY
            day <= weekEnd -> DateBucket.THIS_WEEK
            day <= weekEnd.plusDays(7) -> DateBucket.NEXT_WEEK
            else -> DateBucket.FUTURE
        }
        /** The group a task goes to: Tomorrow splits off the rest of this week (or next week's Monday on a Sunday). */
        fun slot(t: Task): Pair<String, DateBucket> {
            val b = t.bucket(today)
            if (b == DateBucket.OVERDUE || b == DateBucket.NO_DATE || b == DateBucket.TODAY) return b.label to b
            val d = t.due ?: t.scheduled ?: t.start ?: return b.label to b
            return if (d == tomorrow) TOMORROW() to DateBucket.THIS_WEEK else b.label to b
        }

        data class Row(val group: String, val bucket: DateBucket, val item: AgendaItem, val order: Int)
        val rows = ArrayList<Row>()
        tasks.forEach { (i, t) ->
            val (label, b) = slot(t)
            val day = when (b) {
                DateBucket.OVERDUE, DateBucket.NO_DATE -> null
                DateBucket.TODAY -> today
                else -> t.due ?: t.scheduled ?: t.start
            }
            // A task comes after the events of its day: the order key is 1, an event's is 0, then the list's own order.
            rows += Row(label, b, AgendaItem.Of(t, day), i)
        }
        CalendarEvent.distinct(events).forEach { e ->
            (0..HORIZON_DAYS).map { today.plusDays(it.toLong()) }.filter { e.onDay(it) }.forEach { d ->
                val label = if (d == tomorrow) TOMORROW() else place(d).label
                rows += Row(label, if (d == tomorrow) DateBucket.THIS_WEEK else place(d), AgendaItem.At(e, d), -1)
            }
        }
        links.mapNotNull { it.due }.distinct().filter { it >= today }.forEach { d ->
            val label = if (d == tomorrow) TOMORROW() else place(d).label
            Bookmarks.toSee(links, d, today).forEach { l ->
                rows += Row(label, if (d == tomorrow) DateBucket.THIS_WEEK else place(d), AgendaItem.See(l, d), Int.MAX_VALUE)
            }
        }
        Bookmarks.overdue(links, today).forEach { l -> rows += Row(DateBucket.OVERDUE.label, DateBucket.OVERDUE, AgendaItem.See(l, l.due!!), Int.MAX_VALUE) }
        val order = listOf(DateBucket.OVERDUE.label, DateBucket.TODAY.label, TOMORROW(), DateBucket.THIS_WEEK.label, DateBucket.NEXT_WEEK.label, DateBucket.FUTURE.label, DateBucket.NO_DATE.label)
        return order.mapNotNull { label ->
            val mine = rows.filter { it.group == label }
            if (mine.isEmpty()) return@mapNotNull null
            val bucket = mine.first().bucket
            val sorted = mine.sortedWith(
                compareBy<Row> { it.item.day?.toString() ?: "" }
                    .thenBy { when (it.item) { is AgendaItem.At -> 0; is AgendaItem.Of -> 1; is AgendaItem.See -> 2 } }
                    .thenBy { (it.item as? AgendaItem.At)?.let { a -> if (a.event.allDay) "" else a.event.begin.time.toString() } ?: "" }
                    .thenBy { it.order },
            )
            // Day heads from this week on, so two events with the same time say which day each is on.
            val far = label != TOMORROW() && bucket == DateBucket.THIS_WEEK || bucket == DateBucket.NEXT_WEEK || bucket == DateBucket.FUTURE
            val shown = if (label == TOMORROW()) label else if (bucket == DateBucket.FUTURE) LATER() else label
            AgendaGroup(
                label = shown,
                tone = tones[label] ?: when (bucket) { DateBucket.NO_DATE -> Tone.MUTED; DateBucket.OVERDUE -> Tone.ALERT; else -> Tone.PLAIN },
                items = sorted.map { it.item },
                foldedByDefault = bucket == DateBucket.FUTURE,
                dayHeads = far,
            )
        }
    }

    private fun TOMORROW() = tr("พรุ่งนี้", "Tomorrow")
    private fun LATER() = tr("หลังจากนั้น", "Later")
}
