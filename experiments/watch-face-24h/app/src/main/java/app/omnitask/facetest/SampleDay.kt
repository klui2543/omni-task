package app.omnitask.facetest

import android.graphics.Color
import androidx.core.graphics.ColorUtils
import java.time.LocalDate
import java.time.LocalDateTime

/** One thing on the dial. Times are minutes since 1970 on the watch's own clock, so days join up without a gap. */
data class Event(val title: String, val start: Long, val end: Long, val color: Int, val place: String = "") {
    /** [color] as it is drawn. */
    val tone: Int by lazy { softened(color) }
}

/** The same hue, lighter and less glaring, but dark enough for white words on it (Klui, 24 Dec 2026: the plain colours looked too solid). */
private fun softened(color: Int): Int {
    val hsl = FloatArray(3)
    ColorUtils.colorToHSL(color, hsl)
    hsl[1] = minOf(hsl[1], .85f) * .92f
    hsl[2] = .62f
    while (ColorUtils.calculateContrast(Color.WHITE, ColorUtils.HSLToColor(hsl)) < 3.1) hsl[2] -= .01f
    return ColorUtils.HSLToColor(hsl)
}

/** Made-up shifts and errands, repeating every week. The real face will get these from Omni on the phone. */
object SampleDay {
    const val DAY = 1440L

    private class Slot(val title: String, val from: Int, val to: Int)

    private val colors = mapOf(
        "เวรดึก" to 0xFF4B58D6, "เวรเช้า" to 0xFF2B8FC4, "เวรบ่าย" to 0xFFB0580F, "ออกวิ่ง" to 0xFFD3222A,
        "มื้อเย็น" to 0xFF2AA324, "ซื้อของ" to 0xFF8A3FB5, "นัดเพื่อน" to 0xFFC02F7D, "ประชุม" to 0xFF0F8A7A,
        "ประชุมกรรมการยา" to 0xFF2B8FC4, "โทรหาคลินิก" to 0xFFB0580F, "ส่งเอกสารโครงการวิจัย" to 0xFF8A3FB5, "โทรหาแม่" to 0xFFC02F7D,
        "เตรียมตู้ยาฉุกเฉิน" to 0xFF0F8A7A, "ส่งเวร" to 0xFF2B8FC4,
    )
    private val places = mapOf("เวรเช้า" to "ห้องยา ชั้น 2", "ออกวิ่ง" to "สวนลุมพินี")
    private val run = Slot("ออกวิ่ง", 1050, 1110)
    private val dinner = Slot("มื้อเย็น", 1140, 1200)

    /** Monday first. */
    private val week = listOf(
        listOf(Slot("เวรเช้า", 480, 960), dinner),
        listOf(Slot("เวรบ่าย", 960, 1440)),
        listOf(Slot("ประชุม", 540, 630), run, dinner),
        listOf(Slot("เวรเช้า", 480, 960), run, dinner),
        // Long names and short events too, to see on the watch how they fit.
        listOf(Slot("เวรดึก", 0, 480), Slot("ประชุมกรรมการยา", 600, 720), Slot("โทรหาคลินิก", 780, 792), Slot("ส่งเอกสารโครงการวิจัย", 900, 960), dinner, Slot("โทรหาแม่", 1275, 1285)),
        listOf(Slot("เตรียมตู้ยาฉุกเฉิน", 360, 450), Slot("ส่งเวร", 470, 480), Slot("ซื้อของ", 600, 690), Slot("ประชุมกรรมการยา", 780, 900), Slot("มื้อเย็น", 1080, 1170)),
        listOf(Slot("ออกวิ่ง", 360, 420), Slot("โทรหาคลินิก", 540, 552), Slot("นัดเพื่อน", 780, 900), Slot("ส่งเอกสารโครงการวิจัย", 1020, 1080)),
    )

    /** Shown as a line, because it has a time but no length. */
    const val REMINDER = "อาบน้ำ"
    private const val REMINDER_MINUTE = 1320

    fun minuteOf(time: LocalDateTime): Long = time.toLocalDate().toEpochDay() * DAY + time.hour * 60 + time.minute

    /** Everything touching the days from [from] to [to], and the day after, so the next event is always found. */
    fun events(from: Long, to: Long): List<Event> = days(from, to + 3 * DAY).flatMap { day ->
        week[LocalDate.ofEpochDay(day).dayOfWeek.value - 1].map {
            Event(it.title, day * DAY + it.from, day * DAY + it.to, colors.getValue(it.title).toInt(), places[it.title].orEmpty())
        }
    }

    fun reminders(from: Long, to: Long): List<Long> =
        days(from, to).map { it * DAY + REMINDER_MINUTE }.filter { it in from..to }

    /** Events and reminders in the order they start; a reminder has no length. */
    fun items(from: Long, to: Long): List<Event> =
        (events(from, to) + reminders(from, to).map { Event(REMINDER, it, it, 0xFF2F7FB0.toInt()) }).sortedWith(order)

    /** The item [step] places after [item] (before it when negative), or null when there is none within a week. */
    fun beside(item: Event, step: Int): Event? {
        val near = items(item.start - 7 * DAY, item.start + 7 * DAY)
        return near.getOrNull(near.indexOfFirst { order.compare(it, item) == 0 } + step)
    }

    private val order = compareBy<Event>({ it.start }, { it.end }, { it.title })

    private fun days(from: Long, to: Long) = Math.floorDiv(from, DAY) - 1..Math.floorDiv(to, DAY)
}
