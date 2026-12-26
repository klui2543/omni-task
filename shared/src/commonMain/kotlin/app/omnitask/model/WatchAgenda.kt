package app.omnitask.model

import app.omnitask.data.VaultText
import app.omnitask.notify.CalendarEvent
import app.omnitask.notify.NotifySettings
import app.omnitask.time.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Every open task and the calendar's events with what is written on them, for the watch's widget, list, week view and
 * details (owner, 2026-12-26: "I want to see all task In list not even today too", "sync details that note on the event
 * and task 1:1"). Apart from [WatchDial.Plan], which the face draws from and must stay small. Ticks go the way of
 * [WatchTodo], under the same names.
 */
object WatchAgenda {
    /** Where the phone writes it: [Agenda.render]'s text, gzipped, under [KEY]. */
    const val PATH = "/dial/agenda"
    const val KEY = "gz"

    /** The days sent, from today: a week back, and as far ahead as the week view turns. */
    const val DAYS_BACK = 7
    const val DAYS_AHEAD = 92

    /** The list has the events of today and the seven days after it; the week view has the rest. */
    const val LIST_DAYS = 8

    /** A task's bar on black, where [WatchDial.TASK] would be too dark. */
    const val TASK = 0xFF4FC0F5.toInt()

    private const val TITLE = 200

    /** A part of the details: what it is, or nothing for the description itself. */
    @Serializable
    data class Line(val label: String = "", val text: String)

    /**
     * A task or an event. Days are counted since 1970. An event with a time has [start] and [end] in epoch milliseconds, so
     * it moves with the time zone as on the phone; an all-day one has [first] to [last], both included.
     */
    @Serializable
    data class Item(
        val id: String, val title: String, val task: Boolean = false,
        val start: Long? = null, val end: Long? = null, val first: Int? = null, val last: Int? = null,
        /** A task's due and planned days, and the day it may start. */
        val due: Int? = null, val plan: Int? = null, val from: Int? = null,
        /** The minute of the day it reminds, on day [on]. */
        val on: Int? = null, val at: Int? = null,
        /** Under way or paused on purpose ([Resting]): late by its date, but not what comes next. */
        val resting: Boolean = false,
        /** The day it was ticked from the watch, so it can be taken back that day. */
        val doneOn: Int? = null,
        val color: Int? = null, val lines: List<Line> = emptyList(),
        /** [lines] had to be cut to fit. */
        val cut: Boolean = false,
    ) {
        /** How many days behind on [day], as [DayPlan] counts: 0 when it is that day's, null when it is not due yet. */
        fun lateOn(day: Int): Int? = when {
            due != null && due < day -> day - due
            due == day || plan == day -> 0
            plan != null && plan < day -> day - plan
            else -> null
        }

        /** The day a task is listed under on [today]; null without a date. */
        fun dayOn(today: Int): Int? = if (lateOn(today) != null) today else listOfNotNull(due, plan).minOrNull() ?: from?.takeIf { it > today }
    }

    /** Everything known from day [from] up to but not on day [until]; the tasks are all there whatever their day. */
    @Serializable
    data class Agenda(
        val from: Int, val until: Int, val items: List<Item> = emptyList(), val taskColor: Int? = null,
        /** As in [WatchDial.Plan]. It has its own, as the two arrive one after the other. */
        val heard: Long = 0, val refused: List<String> = emptyList(),
    ) {
        fun render(): String = json.encodeToString(this)

        /** Without the events from day [last] on. [endMillis]: when that day starts. */
        fun upTo(last: Int, endMillis: Long): Agenda =
            copy(until = last, items = items.filter { i -> i.task || (i.start?.let { it < endMillis } ?: ((i.first ?: last) < last)) })

        /** With no more than [most] letters of details on each. */
        fun shorter(most: Int): Agenda = copy(items = items.map { i ->
            if (i.lines.sumOf { it.text.length } <= most) return@map i
            var room = most
            val kept = i.lines.mapNotNull { l ->
                val text = l.text.take(room).let { if (it.lastOrNull()?.isHighSurrogate() == true) it.dropLast(1) else it }
                room -= text.length
                l.copy(text = text).takeIf { text.isNotEmpty() }
            }
            i.copy(lines = kept, cut = true)
        })
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** The agenda in [text], or null when it cannot be read. */
    fun parse(text: String): Agenda? = runCatching { json.decodeFromString<Agenda>(text) }.getOrNull()

    /** [agenda] as small as [fits] asks: first with shorter details, and only then with fewer days. No task is ever left out. */
    fun <T> fit(agenda: Agenda, startOfDay: (Int) -> Long, pack: (Agenda) -> T, fits: (T) -> Boolean): T {
        for (most in listOf(4_000, 1_500, 600, 200)) pack(agenda.shorter(most)).let { if (fits(it)) return it }
        var now = agenda.shorter(200)
        while (now.until - now.from > DAYS_BACK + LIST_DAYS) {
            val last = maxOf(now.until - 7, now.from + DAYS_BACK + LIST_DAYS)
            now = now.upTo(last, startOfDay(last))
            pack(now).let { if (fits(it)) return it }
        }
        return pack(now.shorter(0))
    }

    /** What the calendar says of an event besides its title and time. [reminders] are minutes before it. */
    class About(val color: Int? = null, val place: String = "", val notes: String = "", val reminders: List<Int> = emptyList(), val repeats: Boolean = false, val calendar: String = "")

    /**
     * The [events] and [tasks] (the closed ones too, which are the steps of the open ones). [written] are the ticks from the
     * watch, as [WatchTodo.list] takes them.
     */
    fun of(
        events: List<CalendarEvent>, tasks: List<Task>, written: List<WatchTodo.Written>, today: LocalDate, from: LocalDate, until: LocalDate,
        millis: (LocalDateTime) -> Long, taskColor: Int? = null, heard: Long = 0, refused: List<String> = emptyList(), kinds: List<CustomKind> = emptyList(), about: (CalendarEvent) -> About,
    ): Agenda = Agenda(
        from.toEpochDays(), until.toEpochDays(), events.map { event(it, millis, about(it)) }.distinctBy { it.id } + tasks(tasks, written, today, kinds), taskColor, heard, refused,
    )

    private fun event(e: CalendarEvent, millis: (LocalDateTime) -> Long, about: About): Item {
        val start = millis(e.begin)
        val first = e.begin.date.toEpochDays()
        val last = if (e.end.time == LocalTime(0, 0)) e.end.date.toEpochDays() - 1 else e.end.date.toEpochDays()
        val lines = listOfNotNull(
            line(tr("สถานที่", "Place"), about.place), line(tr("รายละเอียด", "Details"), plain(about.notes)),
            line(tr("เตือน", "Reminder"), about.reminders.joinToString("\n") { m -> if (m <= 0) tr("ตอนเริ่ม", "At the start") else tr("ก่อน ", "") + NotifySettings.leadLabel(m) + tr("", " before") }),
            line(tr("วนซ้ำ", "Repeat"), if (about.repeats) tr("นัดซ้ำ", "Repeating event") else ""), line(tr("ปฏิทิน", "Calendar"), about.calendar),
        )
        // The id alone is the same for every day of a repeating event.
        val base = Item("e${e.id}.$start", e.title.trim().take(TITLE), color = about.color, lines = lines)
        return if (e.allDay) base.copy(first = first, last = maxOf(first, last)) else base.copy(start = start, end = maxOf(start, millis(e.end)))
    }

    private fun tasks(tasks: List<Task>, all: List<WatchTodo.Written>, today: LocalDate, kinds: List<CustomKind>): List<Item> {
        val written = WatchTodo.standing(all, tasks)
        val byKey = tasks.filterNot { it.todayCopy }.associateBy { it.key }
        val steps = byKey.values.filter { it.isSubtask }.groupBy { it.parent!! }
        // A step without a day of its own is read in its task; the phone's list does the same.
        fun listed(t: Task) = !t.isSubtask || listOfNotNull(t.due, t.scheduled).isNotEmpty() || byKey[t.parent]?.isOpen != true
        val open = WatchTodo.named(tasks, written).filterValues { it.isOpen && listed(it) }.map { (id, t) -> item(id, t, today, steps, byKey, tasks, kinds) }
        // As it was before the tick: a repeating task's line has the next round's day by now.
        val done = written.map { w ->
            val block = VaultText.parseFile(w.fileUri, w.filePath, w.before.joinToString("\n"))
            val was = block.firstOrNull()?.let { t -> item(w.id, t, today, block.filter { it.isSubtask }.groupBy { it.parent!! }, block.associateBy { it.key }, tasks, kinds) }
            // Today's round of a repeating task whose earlier one is still open has that one's line, but was due today.
            val stood = was?.takeIf { (it.lateOn(w.day) ?: 0) == w.late } ?: (was ?: Item(w.id, w.title, task = true)).copy(due = w.day - w.late, plan = null, on = was?.on?.let { w.day - w.late })
            // Its details move by as many days as it did.
            val moved = (was?.due ?: was?.plan)?.let { w.day - w.late - it }?.takeIf { stood !== was } ?: 0
            val days = mapOf(tr("ครบกำหนด", "Due") to was?.due, tr("นัดทำ", "Scheduled") to was?.plan)
            stood.copy(lines = stood.lines.map { l -> days[l.label]?.let { l.copy(text = Countdown.day(LocalDate.fromEpochDays(it + moved))) } ?: l }, title = w.title.take(TITLE), doneOn = w.day)
        }
        return open + done
    }

    private fun item(id: String, t: Task, today: LocalDate, steps: Map<String, List<Task>>, byKey: Map<String, Task>, all: List<Task>, kinds: List<CustomKind>): Item {
        val at = t.reminderAt
        return Item(
            id, t.title.trim().take(TITLE), task = true, due = t.due?.toEpochDays(), plan = t.scheduled?.toEpochDays(), from = t.start?.toEpochDays(),
            on = at?.date?.toEpochDays(), at = at?.let { it.hour * 60 + it.minute }, resting = Resting.of(t, today), lines = lines(t, steps, byKey, all, kinds),
        )
    }

    private fun line(label: String, text: String?): Line? = text?.trim()?.takeIf { it.isNotEmpty() }?.let { Line(label, it) }

    private fun lines(t: Task, steps: Map<String, List<Task>>, byKey: Map<String, Task>, all: List<Task>, custom: List<CustomKind>): List<Line> {
        fun under(key: String, deep: Int): List<String> = steps[key].orEmpty().sortedBy { it.lineIndex }
            .flatMap { s -> listOf("  ".repeat(deep) + (when (s.status) { Status.DONE -> "✓ "; Status.CANCELLED -> "✕ "; else -> "○ " }) + s.title.trim() + stepDay(s)) + under(s.key, deep + 1) }
        val folder = Folders.of(t)
        val kinds = TaskKind.kindTags(t)
        val own = CustomKind.of(t, custom)
        val labels = t.tags.filterNot { it == folder || it.startsWith("remind-at-") || it in kinds || own?.tag.equals(it, ignoreCase = true) }
        return listOfNotNull(
            line("", t.description), line(tr("ก้าวถัดไป", "Next step"), t.nextStep), line(tr("ก้าวแรก", "First step"), t.firstStep),
            line(tr("งานย่อย", "Steps"), under(t.key.removeSuffix("@today"), 0).joinToString("\n")), line(tr("อยู่ใต้งาน", "Part of"), t.parent?.let { byKey[it]?.title }), line(tr("ต้องรอ", "Waits on"), Projects.waitingOn(t, all)),
            line(tr("ครบกำหนด", "Due"), t.due?.let(Countdown::day)), line(tr("นัดทำ", "Scheduled"), t.scheduled?.let(Countdown::day)), line(tr("เริ่ม", "Starts"), t.start?.let(Countdown::day)),
            line(tr("เตือน", "Reminder"), t.reminderTime?.let { clock(it.hour * 60 + it.minute) }), line(tr("วนซ้ำ", "Repeat"), t.recurrence?.let(Recurrence::describe)),
            line(tr("ความสำคัญ", "Priority"), t.priority.takeIf { it != Priority.NONE }?.label), line(tr("สถานะ", "Status"), if (t.status == Status.IN_PROGRESS) tr("กำลังทำ", "Under way") else null),
            line(tr("ประเภท", "Type"), own?.label ?: TaskKind.of(t).takeIf { it != TaskKind.NORMAL }?.label), line(tr("โฟลเดอร์", "Folder"), folder), line(tr("โปรเจกต์", "Project"), Projects.projectOf(t)), line(tr("ป้าย", "Labels"), labels.joinToString(" ") { "#$it" }),
            line(tr("ทำไมยังค้าง", "Why still open"), StuckLog.entries(t).joinToString("\n") { Countdown.day(it.day) + " " + it.reason.ifEmpty { tr("(ไม่ได้เขียนเหตุผล)", "(no reason written)") } }),
            line(tr("โน้ตที่เกี่ยวข้อง", "Linked notes"), t.links.joinToString("\n") { it.substringAfterLast('/') }),
            line(tr("รูปแนบ", "Images"), t.attachments.size.takeIf { it > 0 }?.let { tr("$it รูป ดูบนมือถือ", if (it == 1) "1, on the phone" else "$it, on the phone") }),
            line(tr("วันที่สร้าง", "Created"), t.created?.let(Countdown::day)),
        )
    }

    private fun stepDay(s: Task): String = listOfNotNull((s.due ?: s.scheduled)?.let(Countdown::day), s.reminderTime?.let { clock(it.hour * 60 + it.minute) }).joinToString(" ").let { if (it.isEmpty()) "" else " ($it)" }

    private val BREAK = Regex("""<\s*(br|/p|/div|/ul|/ol|/h\d|/tr)\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val BULLET = Regex("""<\s*li\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val TAG = Regex("""</?\s*[a-zA-Z][^<>]*>""")
    private val ENTITY = Regex("""&(#\d{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z]{2,6});""")

    /** An event's description without the HTML Google Calendar keeps it in. One in plain words, line breaks and all, stays as it is. */
    fun plain(notes: String): String {
        val html = TAG.containsMatchIn(notes)
        val text = if (!html) notes else notes.replace(BREAK, "\n").replace(BULLET, "\n- ").replace(TAG, "")
        return ENTITY.replace(text) { m ->
            val name = m.groupValues[1]
            when (name.lowercase()) {
                "amp" -> "&"; "lt" -> "<"; "gt" -> ">"; "quot" -> "\""; "apos" -> "'"; "nbsp" -> " "
                else -> {
                    val code = if (name.startsWith("#x", ignoreCase = true)) name.drop(2).toIntOrNull(16) else if (name.startsWith("#")) name.drop(1).toIntOrNull() else null
                    if (code != null && code in 32..0xFFFF && code !in 0xD800..0xDFFF) code.toChar().toString() else m.value
                }
            }
        }.replace("\r\n", "\n").replace(Regex("""\n{3,}"""), "\n\n").trim()
    }

    // What the watch shows.

    /** A moment on the watch's clock. */
    data class Spot(val day: Int, val minute: Int)

    enum class Group(private val th: String, private val en: String) {
        LATE("เลยกำหนด", "Overdue"), TODAY("วันนี้", "Today"), TOMORROW("พรุ่งนี้", "Tomorrow"), NEXT("ถัดไป", "Next"), NONE("ไม่มีวันที่", "No date");

        val label get() = tr(th, en)
    }

    /**
     * A row on [day], or without a date. [minute] is when it starts there, or null for one without a time. [late] is how far
     * behind a task is. [waiting] and [refused] are as in [WatchTodo.Row].
     */
    data class Row(val item: Item, val group: Group, val day: Int?, val minute: Int?, val late: Int = 0, val done: Boolean = false, val waiting: Boolean = false, val refused: Boolean = false) {
        /** What a tick is made from. */
        val todo get() = WatchTodo.Row(item.id, item.title, late, done, waiting, refused)
        internal val order get() = when { minute != null -> 1; item.task -> 2; else -> 0 }
    }

    /** The agenda on the watch at [now]: with the [ticks] made here, and [at] telling the watch's day and minute of a moment. */
    class View(private val agenda: Agenda, ticks: List<WatchTodo.Tick>, private val now: Long, private val at: (Long) -> Spot) {
        val today = at(now).day
        private val news = ticks.filter { it.at > agenda.heard }.associateBy { it.id }
        private val order = compareBy<Row>({ it.group }, { if (it.group == Group.LATE) -it.late else it.day ?: 0 }, { it.order }, { it.minute ?: 0 }, { it.item.title }, { it.item.id })

        /** The days the week view turns through, both included. */
        val days: IntRange = agenda.from..maxOf(agenda.from, agenda.until - 1)

        private fun row(item: Item, group: Group, day: Int?, minute: Int?, late: Int = 0): Row {
            val tick = news[item.id]
            return Row(item, group, day, minute, late, tick?.done ?: (item.doneOn != null), waiting = tick != null, refused = tick == null && item.id in agenda.refused)
        }

        private fun group(day: Int?) = when { day == null -> Group.NONE; day <= today -> Group.TODAY; day == today + 1 -> Group.TOMORROW; else -> Group.NEXT }

        private fun listed(i: Item): Row? {
            if (i.task) {
                if (i.doneOn != null && i.doneOn != today && news[i.id] == null) return null
                val late = i.lateOn(today) ?: 0
                val day = i.dayOn(today)
                return row(i, if (late > 0) Group.LATE else group(day), day, i.at?.takeIf { i.on == day }, late)
            }
            val (day, minute) = if (i.start != null) {
                if ((i.end ?: i.start) <= now) return null
                at(i.start).let { if (it.day < today) today to 0 else it.day to it.minute }
            } else {
                if ((i.last ?: today) < today) return null
                maxOf(i.first ?: today, today) to null
            }
            return if (day < today + LIST_DAYS) row(i, group(day), day, minute) else null
        }

        /** The list: every open task, those ticked today, and the events of the coming days that are not over. No tick moves a row. */
        val rows: List<Row> = run {
            val sent = agenda.items.mapNotNull(::listed)
            val known = agenda.items.mapTo(HashSet()) { it.id }
            // Ticked here, but its line was changed on the phone before it heard.
            val rest = news.values.filter { it.done && it.day == today && it.id !in known }
                .map { Row(Item(it.id, it.title, task = true, due = today - it.late), if (it.late > 0) Group.LATE else Group.TODAY, today, null, it.late, done = true, waiting = true) }
            (sent + rest).sortedWith(order)
        }

        val left get() = rows.count { !it.done }

        /** A tick the phone could not write, for a task that is not here any more. */
        val lost get() = agenda.refused.any { id -> agenda.items.none { it.id == id } }

        val waiting get() = rows.any { it.waiting }

        /** For the widget: what is on next today by the clock (what already runs after what is still to begin), and what is late, in turn, so that neither hides the other; then the rest. */
        val next: List<Row> = run {
            val open = rows.filter { !it.done }
            val late = open.filter { it.group == Group.LATE && !it.item.resting }
            val day = open.filter { it.group == Group.TODAY }.sortedBy { if (it.minute == null) (if (it.item.task) 2 else 3) else if ((it.item.start ?: now + 1) > now) 0 else 1 }
            val turns = (0 until maxOf(late.size, day.size)).flatMap { listOfNotNull(day.getOrNull(it), late.getOrNull(it)) }
            turns + open.filter { it.group > Group.TODAY } + open.filter { it.group == Group.LATE && it.item.resting }
        }

        /** What is on [day], past or to come, as the calendar on the phone has it: an event with a time on the day it starts, a task on its own days. */
        fun on(day: Int): List<Row> = agenda.items.mapNotNull { i ->
            when {
                i.task -> if (day == i.due || day == i.plan) row(i, Group.TODAY, day, i.at?.takeIf { i.on == day }, i.lateOn(today) ?: 0) else null
                i.start != null -> at(i.start).takeIf { it.day == day }?.let { row(i, Group.TODAY, day, it.minute) }
                else -> if (day in (i.first ?: day)..(i.last ?: day)) row(i, Group.TODAY, day, null) else null
            }
        }.filter { !it.done || it.item.doneOn == null || it.item.doneOn == today || it.waiting }.sortedWith(order)

        /** The colours of what is still open on [day], for the dots under it. */
        fun dots(day: Int): List<Int> = on(day).filter { !it.done }.map(::color).distinct().take(3)

        fun color(row: Row): Int = if (row.item.task) agenda.taskColor ?: TASK else row.item.color ?: WatchDial.UNKNOWN

        fun find(id: String): Row? = rows.firstOrNull { it.item.id == id } ?: agenda.items.firstOrNull { it.id == id }?.let(::anyDay)

        /** The one the dial has under [title] at [minute] since 1970 on the watch's clock. */
        fun match(title: String, minute: Long, task: Boolean): Row? = agenda.items.firstOrNull { i ->
            i.task == task && i.title == title.take(TITLE) &&
                minute == if (task) i.on?.let { it * 1440L + (i.at ?: 0) } else i.start?.let(at)?.let { it.day * 1440L + it.minute }
        }?.let { find(it.id) }

        /** One that is not in the list: over, or further ahead. */
        private fun anyDay(i: Item): Row {
            val start = i.start?.let(at)
            val day = start?.day ?: i.first ?: i.dayOn(today)
            return row(i, group(day), day, start?.minute, i.lateOn(today) ?: 0)
        }

        /** The small line under a row's title. [inDay]: the day is said above it already. */
        fun small(row: Row, inDay: Boolean = false): String {
            if (row.late > 0) return tr("เลย ${row.late} วัน", if (row.late == 1) "1 day late" else "${row.late} days late")
            val time = time(row)
            if (inDay) return time
            return when (row.group) {
                Group.TODAY -> time.ifEmpty { Group.TODAY.label }
                Group.NONE -> ""
                Group.TOMORROW -> listOf(Group.TOMORROW.label, time).filter { it.isNotEmpty() }.joinToString(" ")
                else -> listOf(row.day?.let { Countdown.day(LocalDate.fromEpochDays(it)) }.orEmpty(), time).filter { it.isNotEmpty() }.joinToString(" ")
            }
        }

        /** The line under the title in the details: its day and time, and how late it is. */
        fun full(row: Row): String {
            val day = if (row.item.task && row.late > 0) row.item.due?.takeIf { it < today } ?: row.item.plan else row.item.start?.let { at(it).day } ?: row.item.first ?: row.day
            if (day == null) return Group.NONE.label
            val time = if (row.item.task) row.item.at?.takeIf { row.item.on == day }?.let(::clock).orEmpty() else time(row)
            val date = listOf(Countdown.day(LocalDate.fromEpochDays(day)), time).filter { it.isNotEmpty() }.joinToString(" ")
            return if (row.late > 0) small(row) + "\n" + date else date
        }

        private fun time(row: Row): String {
            val i = row.item
            if (i.task) return row.minute?.let(::clock).orEmpty()
            if (i.start == null) {
                val first = i.first ?: return tr("ทั้งวัน", "All day")
                val many = (i.last ?: first) - first + 1
                return tr("ทั้งวัน", "All day") + if (many < 2) "" else tr(" $many วัน ถึง ", ", $many days to ") + Countdown.day(LocalDate.fromEpochDays(first + many - 1))
            }
            val from = at(i.start)
            val to = at(i.end ?: i.start)
            if (i.end == null || i.end == i.start) return clock(from.minute)
            val end = if (to.minute == 0 && to.day == from.day + 1) clock(24 * 60) else (if (to.day > from.day) Countdown.day(LocalDate.fromEpochDays(to.day)) + " " else "") + clock(to.minute)
            return clock(from.minute) + tr(" ถึง ", " to ") + end
        }

        /** How long from now until something here changes by itself: an event of today starts or ends, or the day does. */
        fun changesIn(midnight: Long): Long =
            (rows.filter { it.group == Group.TODAY }.flatMap { listOfNotNull(it.item.start, it.item.end) } + midnight).filter { it > now }.minOf { it } - now
    }

    fun clock(minute: Int): String = (minute / 60).toString().padStart(2, '0') + ":" + (minute % 60).toString().padStart(2, '0')
}
