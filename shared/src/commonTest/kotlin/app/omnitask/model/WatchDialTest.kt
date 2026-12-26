package app.omnitask.model

import app.omnitask.notify.CalendarEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

class WatchDialTest {
    private val bangkok = TimeZone.of("UTC+7")
    private fun ms(t: LocalDateTime) = t.toInstant(bangkok).toEpochMilliseconds()
    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime(2026, 12, day, hour, minute)
    private val from = LocalDate(2026, 12, 19)
    private val until = LocalDate(2026, 12, 31)

    private fun plan(events: List<CalendarEvent> = emptyList(), tasks: List<Task> = emptyList()) =
        WatchDial.plan(events, tasks, from, until, ::ms) { if (it.calendarId == 5L) 0xFF0B8FF0.toInt() else null }

    @Test fun timedAndAllDayEventsGoApart() {
        val p = plan(
            listOf(
                CalendarEvent(1, " เวรดึก ", at(26, 23), at(27, 7), calendarId = 5),
                CalendarEvent(2, "ประชุมวิชาการ", at(28, 0), at(31, 0), allDay = true, calendarId = 5),
                CalendarEvent(3, "วันเกิดแม่", at(28, 0), at(29, 0), allDay = true),
            ),
        )
        assertEquals(listOf(WatchDial.Timed("เวรดึก", ms(at(26, 23)), ms(at(27, 7)), 0xFF0B8FF0.toInt())), p.timed)
        val day = LocalDate(2026, 12, 28).toEpochDays()
        // A one-day event is on its own day only, a three-day one on the 28th to the 30th.
        assertEquals(listOf(WatchDial.AllDay("วันเกิดแม่", day, day), WatchDial.AllDay("ประชุมวิชาการ", day, day + 2, 0xFF0B8FF0.toInt())), p.allDay)
    }

    private fun task(title: String, day: Int?, time: LocalTime?, status: Status = Status.TODO) =
        Task(raw = title, title = title, status = status, due = day?.let { LocalDate(2026, 12, it) }, reminderTime = time)

    @Test fun onlyOpenTasksWithATimeAreOnTheDial() {
        val p = plan(
            tasks = listOf(
                task("อาบน้ำ", 26, LocalTime(22, 0)), task("อาบน้ำ", 26, LocalTime(22, 0)), task("ไม่มีเวลา", 26, null), task("ไม่มีวัน", null, LocalTime(9, 0)),
                task("เสร็จแล้ว", 26, LocalTime(9, 0), Status.DONE), task("ไกลไป", 31, LocalTime(9, 0)), task("เก่าไป", 18, LocalTime(9, 0)),
            ),
        )
        assertEquals(listOf(WatchDial.Timed("อาบน้ำ", ms(at(26, 22)), ms(at(26, 22)), task = true)), p.timed)
    }

    @Test fun aLightColourIsDarkenedInItsOwnHueAndADarkOneIsLeft() {
        assertEquals(0xFF112233.toInt(), WatchDial.tone(0xFF112233.toInt()))
        // The palette's blue and pink, as Android's own colour tools gave them on the watch before.
        assertEquals(0xFF7A99C3.toInt(), WatchDial.tone(0xFF9DB4D3.toInt()))
        assertEquals(0xFFC9819A.toInt(), WatchDial.tone(0xFFD49AAE.toInt()))
    }

    @Test fun aPickedTaskColourGoesAlong() {
        val p = WatchDial.plan(emptyList(), listOf(task("กินยา", 26, LocalTime(9, 0))), from, until, ::ms, taskColor = 7) { null }
        assertEquals(7, p.timed.single().color)
    }

    @Test fun whatIsSentIsReadBack() {
        val p = plan(listOf(CalendarEvent(1, "ประชุม \"ใหญ่\"\nชั้น 2 🎉", at(26, 9), at(26, 10), calendarId = 5), CalendarEvent(3, "หยุด", at(28, 0), at(29, 0), allDay = true)), listOf(task("ยา", 26, LocalTime(8, 0))))
        assertEquals(p, WatchDial.parse(p.render()))
        // A newer phone may send more than this watch knows.
        assertEquals(p, WatchDial.parse(p.render().replaceFirst("{", "{\"later\":1,")))
        assertNull(WatchDial.parse(""))
        assertNull(WatchDial.parse("{\"from\":1"))
    }

    @Test fun aShorterPlanSaysHowFarItGoes() {
        val p = plan(listOf(CalendarEvent(1, "ก", at(26, 9), at(26, 10)), CalendarEvent(2, "ข", at(29, 9), at(29, 10)), CalendarEvent(3, "ค", at(29, 0), at(30, 0), allDay = true)))
        val day = LocalDate(2026, 12, 28).toEpochDays()
        val short = p.upTo(day, ms(at(28, 0)))
        assertEquals(day, short.until)
        assertEquals(listOf("ก"), short.timed.map { it.title })
        assertEquals(emptyList(), short.allDay)
    }
}
