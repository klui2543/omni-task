package app.omnitask.model

import app.omnitask.time.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.math.roundToInt

/** One run the watch recorded, on the phone's clock. What the watch did not send is null. */
data class WatchRun(
    val start: LocalDateTime,
    val end: LocalDateTime,
    /** Moving time: the session less its pauses. */
    val seconds: Int,
    val meters: Double? = null,
    val avgHr: Int? = null,
    val maxHr: Int? = null,
    /** Steps a minute, both feet. */
    val cadence: Int? = null,
    /** Minutes slept in the 24 hours before it began ([RunLog.sleepBefore]). */
    val slept: Int? = null,
)

/** One sleep the watch recorded, a night or a nap. [awake]: minutes awake in between. */
data class WatchSleep(val start: LocalDateTime, val end: LocalDateTime, val awake: Int = 0)

/**
 * The run note Omni writes by itself from the watch (owner's pick, 2026-12-22: one note a month with two tables, only
 * runs, sleep and what helps running). Only the part between [START] and [END] is Omni's; the rest of the note is the
 * owner's and is kept. A row already in the note stays when the phone no longer has it, since Health Connect gives an
 * app only the last 30 days.
 */
object RunLog {
    /** Beside the hand-kept `YYYY-MM.md` of the same folder, which has another writer and is never touched. */
    const val DIR = "📁 Folder/Projects/Run/Log"
    const val START = "<!-- omni-run:start (Omni เขียนเองจากนาฬิกา แก้ในช่วงนี้จะถูกเขียนทับ) -->"
    const val END = "<!-- omni-run:end -->"
    const val NONE = "ไม่มีข้อมูล"
    private const val START_KEY = "<!-- omni-run:start"
    private const val RUNS = "## วิ่ง"
    private const val DAYS = "## การนอนและชีพจรพัก"
    private val RUN_HEAD = listOf("วันที่", "กม.", "เวลา", "pace", "HR เฉลี่ย/สูง", "ก้าว/นาที", "นอน 24 ชม. ก่อนวิ่ง")
    private val DAY_HEAD = listOf("วันที่", "นอน", "ชีพจรพัก", "น้ำหนัก กก.", "ไขมัน %")

    fun month(day: LocalDate) = "${day.year}-${pad2(day.monthValue)}"

    private const val NAME = "นาฬิกา "

    fun path(month: String) = "$DIR/$NAME$month.md"

    /** The month of a note of ours by its file name, null for any other file of the folder. */
    fun monthOf(name: String): String? = Regex("^$NAME(\\d{4}-(0[1-9]|1[0-2]))\\.md$").find(name)?.groupValues?.get(1)

    /**
     * The same run from two apps is one: of runs that overlap the longest stands, or one about as long (four fifths)
     * that tells more. A session with no distance, heart rate or cadence stands only where no other run does, however long.
     */
    fun distinct(runs: List<WatchRun>): List<WatchRun> {
        fun told(r: WatchRun) = listOfNotNull(r.meters, r.avgHr, r.cadence).size
        fun meet(a: WatchRun, b: WatchRun) = a === b || a.start < b.end && b.start < a.end
        val kept = ArrayList<WatchRun>()
        val longestFirst = runs.sortedWith(compareByDescending<WatchRun> { it.seconds }.thenBy { it.start })
        val (telling, bare) = longestFirst.partition { told(it) > 0 }
        val left = telling.toMutableList()
        while (left.isNotEmpty()) {
            val longest = left.first()
            val same = left.filter { meet(it, longest) }
            kept += same.filter { it.seconds * 5 >= longest.seconds * 4 }.maxBy { told(it) }
            left.removeAll(same)
        }
        for (r in bare) if (kept.none { meet(it, r) }) kept += r
        return kept.sortedBy { it.start }
    }

    /** Minutes slept by the day of waking, naps and sleep after a night shift included; the same sleep from two apps counts once. */
    fun sleepByDay(sleeps: List<WatchSleep>): Map<LocalDate, Int> =
        once(sleeps).groupBy { it.end.date }.mapValues { (_, l) -> l.sumOf { maxOf(0, minutes(it.start, it.end) - it.awake) } }

    /**
     * Minutes slept in the 24 hours before [start], naps included; null when the watch recorded none, which is more
     * likely a watch not worn than a night without sleep. A sleep only partly inside counts by its share.
     */
    fun sleepBefore(sleeps: List<WatchSleep>, start: LocalDateTime): Int? {
        val from = start.minusDays(1)
        val inside = once(sleeps).filter { it.start < start && it.end > from }
        if (inside.isEmpty()) return null
        return inside.sumOf {
            val whole = minutes(it.start, it.end)
            val part = minutes(maxOf(it.start, from), minOf(it.end, start))
            maxOf(0, whole - it.awake) * part / maxOf(1, whole)
        }
    }

    /** The same sleep from two apps counts once: the longest stands. */
    private fun once(sleeps: List<WatchSleep>): List<WatchSleep> {
        val kept = ArrayList<WatchSleep>()
        for (s in sleeps.filter { it.end > it.start }.sortedByDescending { minutes(it.start, it.end) }) {
            if (kept.none { it.start < s.end && s.start < it.end }) kept += s
        }
        return kept
    }

    private fun minutes(from: LocalDateTime, to: LocalDateTime) = DayFill.minutesOf(to, from.date) - DayFill.minutesOf(from, from.date)

    /**
     * The month's note with what was read put in; [text] is the note as it is, null or blank when there is none.
     * Returns null when the note's markers are broken: nothing may be written then, since what is the owner's is unknown.
     */
    fun merge(
        text: String?, month: String, runs: List<WatchRun>, sleep: Map<LocalDate, Int>, restingHr: Map<LocalDate, Int>,
        weight: Map<LocalDate, Double> = emptyMap(), fat: Map<LocalDate, Double> = emptyMap(),
    ): String? {
        val old = if (text.isNullOrBlank()) "# วิ่งจากนาฬิกา $month\n" else text
        val (from, to) = markers(old) ?: return null
        val block = if (from < 0) "" else old.substring(from, to)

        val mine = distinct(runs).filter { month(it.start.date) == month }
        val runRows = rows(block, RUNS).filterNot { (key, cells) -> mine.any { it.key != key && overlaps(it, key, cells, month) } }.toMap(LinkedHashMap())
        for (r in mine) runRows[r.key] = over(runRows[r.key], runCells(r))

        val dayRows = LinkedHashMap(rows(block, DAYS))
        for (day in (sleep.keys + restingHr.keys + weight.keys + fat.keys).filter { month(it) == month }) {
            val key = dayKey(day)
            dayRows[key] = over(dayRows[key], listOf(sleep[day]?.takeIf { it > 0 }?.let(::hours) ?: NONE, restingHr[day]?.toString() ?: NONE, weight[day]?.let(::one) ?: NONE, fat[day]?.let(::one) ?: NONE))
        }

        val made = START + "\n" + RUNS + "\n\n" + table(RUN_HEAD, runRows) + "\n" + DAYS + "\n\n" + table(DAY_HEAD, dayRows) + END
        return if (from < 0) old.trimEnd() + "\n\n" + made + "\n" else old.substring(0, from) + made + old.substring(to + END.length)
    }

    /** Where Omni's part begins and its end marker is, both -1 when it has none yet; null when the markers are broken. */
    private fun markers(text: String): Pair<Int, Int>? {
        val from = text.indexOf(START_KEY)
        val to = text.indexOf(END)
        if ((from < 0) != (to < 0) || to < from) return null
        if (from >= 0 && (text.indexOf(START_KEY, from + 1) >= 0 || text.indexOf(END, to + 1) >= 0)) return null
        return from to to
    }

    /** A run as the note tells it. */
    data class Run(val start: LocalDateTime, val seconds: Int, val km: Double?, val avgHr: Int?, val slept: Int?)

    /** A day as the note tells it. */
    data class Day(val date: LocalDate, val slept: Int?, val restingHr: Int?, val weight: Double?, val fat: Double?)

    data class Read(val runs: List<Run>, val days: List<Day>)

    /**
     * What the [month]'s note holds, read back for the results; null when Omni's part is not there or its markers are
     * broken. A cell that is no number reads as not known, a row whose date is none is left out.
     */
    fun read(text: String, month: String): Read? {
        val (from, to) = markers(text) ?: return null
        if (from < 0) return null
        val block = text.substring(from, to)
        val runs = rows(block, RUNS).mapNotNull { (key, c) ->
            Run(startOf(key, month) ?: return@mapNotNull null, seconds(c.getOrNull(1)) ?: return@mapNotNull null, number(c.getOrNull(0)), c.getOrNull(3)?.substringBefore('/')?.toIntOrNull(), minutesOf(c.getOrNull(5)))
        }
        val days = rows(block, DAYS).mapNotNull { (key, c) ->
            Day(dateOf(key, month) ?: return@mapNotNull null, minutesOf(c.getOrNull(0)), c.getOrNull(1)?.toIntOrNull(), number(c.getOrNull(2)), number(c.getOrNull(3)))
        }
        return Read(runs.sortedBy { it.start }, days.sortedBy { it.date })
    }

    private fun number(cell: String?) = cell?.toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }

    private fun dateOf(key: String, month: String): LocalDate? {
        val (mm, dd) = Regex("^(\\d\\d)-(\\d\\d)").find(key)?.destructured ?: return null
        return runCatching { LocalDate(month.substringBefore('-').toInt(), mm.toInt(), dd.toInt()) }.getOrNull()
    }

    /** When the run row [key] began. */
    private fun startOf(key: String, month: String): LocalDateTime? {
        val (h, min) = Regex("^\\d\\d-\\d\\d (\\d\\d):(\\d\\d)$").find(key)?.destructured ?: return null
        return runCatching { dateOf(key, month)?.atTime(h.toInt(), min.toInt()) }.getOrNull()
    }

    private val WatchRun.key get() = "${dayKey(start.date)} ${hhmm(start.hour, start.minute)}"

    private fun dayKey(day: LocalDate) = "${pad2(day.monthValue)}-${pad2(day.dayOfMonth)}"

    private fun runCells(r: WatchRun): List<String> {
        val km = r.meters?.takeIf { it >= 10 }?.div(1000)
        return listOf(
            km?.let(::two) ?: NONE,
            clock(r.seconds),
            km?.let { clock((r.seconds / it).roundToInt()) } ?: NONE,
            r.avgHr?.let { "$it/${r.maxHr ?: "?"}" } ?: NONE,
            r.cadence?.takeIf { it > 0 }?.toString() ?: NONE,
            r.slept?.takeIf { it > 0 }?.let(::hours) ?: NONE,
        )
    }

    /** The new cells, with an old one where the watch gave nothing this time. */
    private fun over(old: List<String>?, new: List<String>) = new.mapIndexed { i, c -> if (c == NONE) old?.getOrNull(i) ?: c else c }

    /** Whether the run row [key] of the note is the run [r] under another start (another app, or a start that moved). */
    private fun overlaps(r: WatchRun, key: String, cells: List<String>, month: String): Boolean {
        val start = startOf(key, month) ?: return false
        val end = start.plusSeconds((seconds(cells.getOrNull(1)) ?: 0).toLong())
        return start < r.end && r.start < end
    }

    private fun rows(block: String, title: String): Map<String, List<String>> {
        val lines = block.split('\n').map { it.trim() }
        val at = lines.indexOf(title)
        if (at < 0) return emptyMap()
        return lines.drop(at + 1).takeWhile { !it.startsWith("## ") }.filter { it.startsWith("|") }
            .map { l -> l.trim('|').split('|').map { it.trim() } }
            .filter { it[0].firstOrNull()?.isDigit() == true }
            .associate { it[0] to it.drop(1) }
    }

    private fun table(head: List<String>, rows: Map<String, List<String>>) = buildString {
        // A row kept from before a column was added is filled up to it.
        append("| ").append(head.joinToString(" | ")).append(" |\n")
        append("|").append("---|".repeat(head.size)).append("\n")
        rows.entries.sortedBy { it.key }.forEach { (k, c) -> append("| ").append((listOf(k) + c + List(maxOf(0, head.size - 1 - c.size)) { NONE }).joinToString(" | ")).append(" |\n") }
    }

    /** 8.02 */
    internal fun two(x: Double): String {
        val n = (x * 100).roundToInt()
        return "${n / 100}.${pad2(n % 100)}"
    }

    private fun one(x: Double): String {
        val n = (x * 10).roundToInt()
        return "${n / 10}.${n % 10}"
    }

    /** 40:05, or 1:01:40 from an hour up. */
    private fun clock(s: Int) = if (s >= 3600) "${s / 3600}:${pad2(s / 60 % 60)}:${pad2(s % 60)}" else "${s / 60}:${pad2(s % 60)}"

    private fun seconds(clock: String?): Int? {
        val p = clock?.split(':')?.map { it.toIntOrNull() ?: return null } ?: return null
        return if (p.size in 2..3) p.fold(0) { a, n -> a * 60 + n } else null
    }

    private fun hours(m: Int) = "${m / 60} ชม. ${pad2(m % 60)}"

    /** [hours], back to minutes. */
    private fun minutesOf(cell: String?): Int? = cell?.let { Regex("^(\\d+) ชม\\. (\\d\\d)$").find(it) }?.destructured?.let { (h, m) -> h.toInt() * 60 + m.toInt() }
}
