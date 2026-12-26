package app.omnitask.model

import app.omnitask.time.*
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Today's tasks without a time and the overdue ones on the watch (owner's pick ก, 2026-12-26: a count on the face's rim, a
 * list behind it, held for a second to tick). The phone sends them inside [WatchDial.Plan]; the watch sends back [Tick]s,
 * which the phone writes into the note. The watch shows its own ticks at once and drops each when the phone's plan says it
 * was [WatchDial.Plan.heard].
 */
object WatchTodo {
    /** Where the watch writes the ticks the phone has not answered yet: [render]'s text under [KEY]. */
    const val TO_PHONE = "/dial/ticks"
    const val KEY = "ticks"

    /** How long a row is held before it counts. */
    const val HOLD_MS = 1_000L

    private const val TITLE = 120

    /** Shown from day [first] to day [last] (days since 1970), [late] days behind on the first of them and one more each day. */
    @Serializable
    data class Run(val first: Int, val last: Int, val late: Int) {
        fun lateOn(day: Int): Int? = if (day in first..last) late + day - first else null
    }

    @Serializable
    data class Todo(val id: String, val title: String, val runs: List<Run>, val done: Boolean = false) {
        fun lateOn(day: Int): Int? = runs.firstNotNullOfOrNull { it.lateOn(day) }
    }

    /** A row held on the watch ([done]) or taken back, at [at] on the watch's clock. [day] and [late] are as the row stood, to show it until the phone answers. */
    @Serializable
    data class Tick(val id: String, val done: Boolean, val at: Long, val title: String, val day: Int, val late: Int)

    /** A row of the list. [waiting]: the phone has not answered yet. [refused]: it could not write the last tick. */
    data class Row(val id: String, val title: String, val late: Int, val done: Boolean, val waiting: Boolean = false, val refused: Boolean = false)

    /** A tick the phone wrote, with the lines before and after, so it can be taken back that day. */
    @Serializable
    data class Written(
        val id: String, val title: String, val day: Int, val late: Int,
        val fileUri: String, val filePath: String, val index: Int, val before: List<String>, val after: List<String>,
        val recurring: Boolean = false, val event: String? = null,
        /** The day it was written, later than [day] when the tick came late. */
        val writtenOn: Int = day,
        /** Whether it was among those [list] has. One without a day, or for another, can be ticked too, and is not counted when taken back. */
        val listed: Boolean = true,
    )

    /** What the phone keeps: the last tick it [heard], what it wrote lately, and the ticks of the last batch it could not write, which are news only on the day [refusedOn]. */
    @Serializable
    data class Kept(val heard: Long = 0, val written: List<Written> = emptyList(), val refused: List<String> = emptyList(), val refusedOn: Int = 0) {
        fun render(): String = json.encodeToString(this)

        /** Without what was written before the day before [today]; a tick taken back late in the evening may come after midnight. */
        fun since(today: Int): Kept = copy(written = written.filter { it.writtenOn >= today - 1 }, refused = if (refusedOn == today) refused else emptyList())
    }

    private val json = Json { ignoreUnknownKeys = true }

    fun parseKept(text: String?): Kept = text?.let { runCatching { json.decodeFromString<Kept>(it) }.getOrNull() } ?: Kept()

    fun render(ticks: List<Tick>): String = json.encodeToString(ticks)
    fun parse(text: String?): List<Tick> = text?.let { runCatching { json.decodeFromString<List<Tick>>(it) }.getOrNull() }.orEmpty()

    /**
     * Each of [tasks] by a name that lasts while its line does. The line itself is what a tick must find again, so a line
     * edited since has another name. One of several alike, those [written] counted, goes by its place in the note and by where
     * all of them are: once any has moved or was ticked on the phone, a tick must find none rather than the wrong one.
     */
    fun named(tasks: List<Task>, written: List<Written>): Map<String, Task> {
        val names = tasks.map { hash("${it.filePath}\n${it.raw}\n${it.todayCopy}") }
        val alike = (names.zip(tasks.map { it.lineIndex }) + written.map { it.id.substringBefore('@') to it.index }).groupBy({ it.first }, { it.second })
        return names.zip(tasks).associate { (name, t) ->
            val places = alike.getValue(name)
            (if (places.size > 1) "$name@${t.lineIndex}." + hash(places.sorted().joinToString(",")) else name) to t
        }
    }

    /** Those of [written] whose line is still as it was left. One opened again or put away on the phone since is no longer ours to take back. */
    internal fun standing(written: List<Written>, tasks: List<Task>): List<Written> {
        val lines = tasks.mapTo(HashSet()) { it.filePath to it.raw }
        return written.filter { (it.filePath to it.after.firstOrNull()) in lines }
    }

    private fun hash(text: String): String {
        var h = -3750763034362895579L
        text.encodeToByteArray().forEach { h = (h xor (it.toLong() and 0xFF)) * 1099511628211L }
        return h.toULong().toString(36)
    }

    /**
     * The tasks to list on each day from [today] up to but not on [until]: what [DayPlan.leftToday] has for that day without
     * a time, so the watch counts as the phone does also while the phone is out of reach. What the watch ticked ([all]) comes
     * along as done. [tasks] are the closed ones too, which tell whether it still is.
     */
    fun list(tasks: List<Task>, all: List<Written>, today: LocalDate, until: LocalDate): List<Todo> {
        val written = standing(all, tasks)
        val names = named(tasks, written)
        // By name, not by task: the same line twice is two tasks.
        val dated = names.filterValues { t -> t.isOpen && listOfNotNull(t.due, t.scheduled).any { it < until } }
        val runs = HashMap<String, MutableList<Run>>()
        val byKey = dated.entries.associate { (id, t) -> t.key to id }
        generateSequence(today) { it.plusDays(1) }.takeWhile { it < until }.forEach { d ->
            val day = d.toEpochDays()
            DayPlan.leftToday(DayPlan.build(dated.values.toList(), emptyList(), d), d).filter { it.time == null }.forEach { left ->
                val mine = runs.getOrPut(byKey.getValue(left.task.key)) { ArrayList() }
                val last = mine.lastOrNull()
                if (last != null && last.last == day - 1 && last.lateOn(last.last)!! + 1 == left.days) mine[mine.lastIndex] = last.copy(last = day)
                else mine += Run(day, day, left.days)
            }
        }
        return written.filter { it.listed }.map { Todo(it.id, it.title.take(TITLE), listOf(Run(it.day, it.day, it.late)), done = true) } +
            dated.mapNotNull { (id, t) -> runs[id]?.let { Todo(id, t.title.trim().take(TITLE), it) } }
    }

    /** Whether [task] is one of those [list] has on [day]. */
    fun isListed(task: Task, day: LocalDate): Boolean = DayPlan.leftToday(DayPlan.build(listOf(task), emptyList(), day), day).any { it.time == null }

    /** The list on [day]: what the phone sent in [plan], with the [ticks] it has not heard of; the latest first, and in an order that no tick changes. */
    fun rows(plan: WatchDial.Plan, ticks: List<Tick>, day: Int): List<Row> {
        val news = unheard(plan, ticks).associateBy { it.id }
        val sent = plan.todos.mapNotNull { t ->
            val late = t.lateOn(day) ?: return@mapNotNull null
            val tick = news[t.id]
            Row(t.id, t.title, late, tick?.done ?: t.done, waiting = tick != null, refused = tick == null && t.id in plan.refused)
        }
        val known = plan.todos.mapTo(HashSet()) { it.id }
        val rest = news.values.filter { it.done && it.day == day && it.id !in known }.map { Row(it.id, it.title, it.late, done = true, waiting = true) }
        return (sent + rest).sortedWith(compareBy({ -it.late }, { it.title }, { it.id }))
    }

    fun unheard(plan: WatchDial.Plan, ticks: List<Tick>): List<Tick> = ticks.filter { it.at > plan.heard }

    /** [ticks] with [row] ticked or taken back at [now]: one word for each row, and always later than the last one, whatever the clock did. */
    fun ticked(plan: WatchDial.Plan, ticks: List<Tick>, row: Row, done: Boolean, day: Int, now: Long): List<Tick> = ticked(listOf(plan.heard), ticks, row, done, day, now)

    /** The same with what each of the phone's two messages ([WatchDial.Plan], [WatchAgenda.Agenda]) has [heard]: a tick stays until both know of it. */
    fun ticked(heard: List<Long>, ticks: List<Tick>, row: Row, done: Boolean, day: Int, now: Long): List<Tick> {
        val at = maxOf(now, heard.max() + 1, (ticks.maxOfOrNull { it.at } ?: 0) + 1)
        return ticks.filter { it.at > heard.min() && it.id != row.id } + Tick(row.id, done, at, row.title, day, row.late)
    }

    /**
     * Does the [ticks] not heard of yet, oldest first, and hands what is kept to [keep] after each, so that none is done
     * twice. [write] ticks a task in its note and [takeBack] undoes that; both give null when they could not. The names are
     * made anew from [read] each time, as each tick changes a note. [read] throws when the notes cannot be read, and what is
     * left then waits.
     */
    fun hear(kept: Kept, ticks: List<Tick>, today: Int, read: () -> List<Task>, write: (Task, Tick) -> Written?, takeBack: (Written) -> Boolean, keep: (Kept) -> Unit): Kept {
        var now = kept
        val news = ticks.filter { it.at > kept.heard }.sortedBy { it.at }
        if (news.isNotEmpty()) now = now.copy(refused = emptyList(), refusedOn = today)
        news.forEach { tick ->
            val tasks = read()
            val once = now.written.firstOrNull { it.id == tick.id }
            now = now.copy(written = standing(now.written, tasks))
            val before = now.written.firstOrNull { it.id == tick.id }
            now = when {
                // Its line was changed on the phone since, and not to open it again.
                !tick.done && before == null && once != null && tasks.none { it.isOpen && it.filePath == once.filePath && it.raw == once.before.firstOrNull() } ->
                    now.copy(refused = now.refused + tick.id)
                // Already as asked.
                tick.done == (before != null) -> now
                before != null -> if (takeBack(before)) now.copy(written = now.written - before) else now.copy(refused = now.refused + tick.id)
                else -> {
                    val task = named(tasks, now.written)[tick.id]
                    val done = task?.takeIf { it.isOpen }?.let { write(it, tick) }
                    if (done == null) now.copy(refused = now.refused + tick.id) else now.copy(written = now.written + done)
                }
            }.copy(heard = tick.at)
            keep(now)
        }
        return now
    }
}
