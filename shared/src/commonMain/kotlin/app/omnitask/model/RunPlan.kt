package app.omnitask.model

import app.omnitask.notify.CalendarEvent
import app.omnitask.time.*
import kotlinx.datetime.LocalDate
import kotlin.math.abs

/** The kilometres the owner's plan asks for in a week, from the table he keeps in the vault. */
object RunPlan {
    const val PATH = "📁 Folder/Projects/Run/04 Long run table.md"
    /** From this week on, a week with more night shifts than [NIGHTS] has a number of runs as its target, not kilometres (Klui, 2026-12-26). */
    private val BY_NIGHTS_FROM = LocalDate(2026, 12, 27)
    private const val NIGHTS = 1
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    /** The Sunday the week of [day] began on. */
    fun weekOf(day: LocalDate): LocalDate = day.minusDays(((day.dayOfWeek.ordinal + 1) % 7).toLong())

    /**
     * Kilometres by the Sunday the week starts on. The columns are found by their names ("Start" and [column]), and the
     * dates ("27 Dec") carry no year: the one nearest to [today] is meant. Empty when there is no such table.
     */
    fun parse(text: String, today: LocalDate, column: String = "Week km"): Map<LocalDate, Double> =
        table(text, "Start", column).mapNotNull { (start, km) ->
            val day = dateOf(start, today) ?: return@mapNotNull null
            day to (km.toDoubleOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null)
        }.toMap()

    /** The rows of the first table in [text] with all the [columns], each as the cells of those columns in that order; a cell that is not there is empty. */
    internal fun table(text: String, vararg columns: String): List<List<String>> {
        // A table ends at the first line that is no row of it.
        val lines = text.lines().map { l -> l.trim().takeIf { it.startsWith("|") }?.removePrefix("|")?.removeSuffix("|")?.split('|')?.map { it.trim() } }
        val head = lines.indexOfFirst { r -> r != null && columns.all { c -> r.any { it.equals(c, true) } } }
        if (head < 0) return emptyList()
        val at = columns.map { c -> lines[head]!!.indexOfFirst { it.equals(c, true) } }
        return lines.drop(head + 1).takeWhile { it != null }.map { r -> at.map { r!!.getOrNull(it).orEmpty() } }
    }

    private fun dateOf(cell: String, today: LocalDate): LocalDate? {
        val (d, m) = Regex("^(\\d{1,2}) ([A-Za-z]{3})").find(cell)?.destructured ?: return null
        val month = MONTHS.indexOf(m.lowercase()) + 1
        return (today.year - 1..today.year + 1).mapNotNull { y -> runCatching { LocalDate(y, month, d.toInt()) }.getOrNull() }
            .minByOrNull { abs(it.toEpochDays().toLong() - today.toEpochDays().toLong()) }
    }

    /** The plan's kilometres for the [week], null when it has none to go by; [nights]: its night shifts, null when not known. */
    fun km(week: LocalDate, plan: Map<LocalDate, Double>, nights: Int?): Double? =
        if (week < BY_NIGHTS_FROM || (nights != null && nights <= NIGHTS)) plan[week] else null

    /** How many mornings of the [week] have a night shift of the owner's running into them; the partner's are not counted. */
    fun nights(events: List<CalendarEvent>, profile: Profile, facts: RealDay.Facts, week: LocalDate): Int {
        val shifts = events.filter { !facts.isOthers(it) && RealDay.isNight(it, profile, facts) }
        return (0L..6L).map { week.plusDays(it) }.count { day ->
            shifts.any { e -> if (e.allDay) e.begin.date == day else e.begin < day.atTime(RealDay.NIGHT_END) && e.end > day.atStartOfDay() }
        }
    }
}
