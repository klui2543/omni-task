package app.omnitask.facetest

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Made-up events, the same every day, so the test needs no calendar and shows nobody's real plans. */
data class Event(val title: String, val startMinute: Int, val endMinute: Int)

object SampleDay {
    const val MINUTES = 24 * 60

    val events = listOf(
        Event("เวรดึก", 0, 7 * 60 + 30),
        Event("ประชุมทีม", 9 * 60, 10 * 60 + 30),
        Event("เวรบ่าย", 13 * 60, 16 * 60),
        Event("ออกวิ่ง", 17 * 60 + 30, 19 * 60),
    )

    fun at(day: LocalDate, minute: Int): Instant =
        day.atStartOfDay(ZoneId.systemDefault()).plusMinutes(minute.toLong()).toInstant()

    /** Every minute of the day at which what the watch says changes. */
    val boundaries: List<Int> =
        (listOf(0, MINUTES) + events.flatMap { listOf(it.startMinute, it.endMinute) }).distinct().sorted()

    fun running(minute: Int): Event? = events.firstOrNull { minute >= it.startMinute && minute < it.endMinute }
}
