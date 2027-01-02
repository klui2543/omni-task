package app.omnitask.model

import app.omnitask.time.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

/**
 * When the deck of unfinished work ([NagDeck]) comes up (owner, 2027-01-02: "ตามตารางเวรของวันนั้น"): a few times on a day
 * off, once after work, and in the evening on a day a night shift ended, so sleep comes first. Never at work, in the
 * [BEFORE_WORK] minutes before it, or outside [FROM] to [UNTIL].
 */
object NagPlan {
    enum class DayKind { OFF, WORK, NIGHT }

    /** How many times a day of each kind. */
    data class Counts(val off: Int = 3, val work: Int = 1, val night: Int = 1) {
        fun of(kind: DayKind): Int = when (kind) {
            DayKind.OFF -> off.coerceIn(0, MAX_OFF)
            DayKind.WORK -> work.coerceIn(0, MAX_WORK)
            DayKind.NIGHT -> night.coerceIn(0, MAX_WORK)
        }
    }

    /** One time to ring. [after] is the end of work it follows, null when it follows none. */
    data class Ring(val at: LocalDateTime, val kind: DayKind, val after: LocalDateTime? = null)

    const val MAX_OFF = 4
    const val MAX_WORK = 2
    const val AFTER_WORK = 60L
    private const val SECOND_AFTER_WORK = 210L
    private const val EARLY = 120L
    private const val BEFORE_WORK = 30L
    private val FROM: LocalTime = LocalTime.of(8, 0)
    private val UNTIL: LocalTime = LocalTime.of(22, 30)
    private val EARLY_FROM: LocalTime = LocalTime.of(10, 0)
    private val NIGHT_TIMES = listOf(LocalTime.of(18, 0), LocalTime.of(20, 30))

    /** The hours of a day off that rings [count] times. */
    fun offTimes(count: Int): List<LocalTime> = when (count.coerceIn(0, MAX_OFF)) {
        0 -> emptyList()
        1 -> listOf(14)
        2 -> listOf(12, 19)
        3 -> listOf(10, 14, 19)
        else -> listOf(10, 13, 16, 19)
    }.map { LocalTime.of(it, 0) }

    /** A day a shift ran through at 3 in the morning is one to sleep on, whatever comes after it. */
    fun kindOf(day: LocalDate, blocks: List<PunchClock.Block>): DayKind {
        val small = day.atTime(3, 0)
        return when {
            blocks.any { it.start <= small && it.end > small } -> DayKind.NIGHT
            // A shift that ended just after midnight belongs to the day before.
            blocks.any { it.start.date <= day && it.end > small } -> DayKind.WORK
            else -> DayKind.OFF
        }
    }

    /** A few minutes past the hour, another each day, so it does not turn into part of the clock. Same day, same minutes. */
    private fun jitter(day: LocalDate, i: Int): Long = ((day.toEpochDays() * 7L + i * 3L) % 4L + 4L) % 4L * 5L

    /** The rings of [day], earliest first. */
    fun day(day: LocalDate, blocks: List<PunchClock.Block>, counts: Counts): List<Ring> {
        val kind = kindOf(day, blocks)
        val n = counts.of(kind)
        if (n == 0) return emptyList()
        val worked = blocks.filter { it.start.date <= day && it.end > day.atTime(3, 0) }
        val end = worked.maxOfOrNull { it.end }
        val wanted: List<Ring> = when (kind) {
            DayKind.OFF -> offTimes(n).map { Ring(day.atTime(it), kind) }
            DayKind.WORK -> listOfNotNull(
                end?.let { Ring(it.plusMinutes(AFTER_WORK), kind, it) },
                worked.minOf { it.start }.minusMinutes(EARLY).takeIf { it >= day.atTime(EARLY_FROM) }?.let { Ring(it, kind) },
                end?.let { Ring(it.plusMinutes(SECOND_AFTER_WORK), kind, it) },
            )
            DayKind.NIGHT -> NIGHT_TIMES.map { Ring(day.atTime(it), kind) } +
                listOfNotNull(end?.takeIf { it.time >= LocalTime.of(17, 0) }?.let { Ring(it.plusMinutes(AFTER_WORK), kind, it) })
        }
        return wanted.mapIndexed { i, r -> r.copy(at = r.at.plusMinutes(jitter(day, i))) }
            .filter { r -> r.at >= day.atTime(FROM) && r.at <= day.atTime(UNTIL) && free(r.at, blocks) }
            .take(n).sortedBy { it.at }
    }

    private fun free(at: LocalDateTime, blocks: List<PunchClock.Block>) = blocks.none { at > it.start.minusMinutes(BEFORE_WORK) && at < it.end }

    /** An alarm that came this late (the phone was off, a rescan ran first) still rings; an older one is let go. */
    const val LATE_MINUTES = 10L

    /**
     * The next ring at [now] within [days] days. [last] is the ring that came last (or when the reminder was switched
     * on): nothing up to it comes again. Nothing more comes on [answered], the day the deck was last answered.
     */
    fun next(now: LocalDateTime, blocks: List<PunchClock.Block>, counts: Counts, last: LocalDateTime?, answered: LocalDate?, days: Int = 3): Ring? =
        (0..days).asSequence().map { now.date.plusDays(it.toLong()) }.filter { it != answered }
            .flatMap { day(it, blocks, counts).asSequence() }
            .firstOrNull { it.at >= now.minusMinutes(LATE_MINUTES) && (last == null || it.at > last) }

    fun timesLine(kind: DayKind, count: Int): String {
        fun hm(t: LocalTime) = hhmm(t.hour, t.minute)
        fun joined(times: List<LocalTime>) = if (times.size < 2) times.joinToString { hm(it) }
        else times.dropLast(1).joinToString(", ") { hm(it) } + tr(" และ ", " and ") + hm(times.last())
        return when {
            count == 0 -> tr("ไม่เตือน", "No reminder")
            kind == DayKind.OFF -> tr("ราว ", "Around ") + joined(offTimes(count))
            kind == DayKind.WORK -> if (count == 1) tr("หลังเลิก 1 ชั่วโมง เลิกดึกเตือนก่อนเข้างาน", "An hour after work, or before it when it ends late") else tr("หลังเลิก 1 ชั่วโมง และตอนค่ำ", "An hour after work, and later in the evening")
            else -> tr("ตอนเย็น ให้ได้นอนก่อน", "In the evening, after some sleep")
        }
    }
}
