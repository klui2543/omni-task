package app.omnitask.notify

import app.omnitask.data.TaskLine
import app.omnitask.model.ReminderOn
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.Test
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import app.omnitask.time.*

class AlarmPlanTest {

    private val now = LocalDateTime.parse("2026-10-07T10:30")
    private fun t(line: String) = TaskLine.parse(line)!!

    @Test
    fun readsTaskForgeReminderTimes() {
        val due = t("- [ ] งาน #remind-at-due ⏰ 02:30 ⏫ 📅 2026-10-08")
        assertEquals(LocalTime.of(2, 30), due.reminderTime)
        assertEquals(ReminderOn.DUE, due.reminderOn)
        assertEquals(LocalDateTime.parse("2026-10-08T02:30"), due.reminderAt)
        assertEquals("งาน", due.title)

        val sched = t("- [ ] ประชุม #remind-at-scheduled 🎯 9:05 ⏳ 2026-10-09 📅 2026-10-12")
        assertEquals(ReminderOn.SCHEDULED, sched.reminderOn)
        assertEquals(LocalDateTime.parse("2026-10-09T09:05"), sched.reminderAt)

        assertNull(t("- [ ] ไม่มีวันที่ ⏰ 08:00").reminderAt)
    }

    @Test
    fun plansOnlyOpenFutureRemindersWithinAWeek() {
        val tasks = listOf(
            t("- [ ] พรุ่งนี้ ⏰ 08:00 📅 2026-10-08"),
            t("- [ ] ผ่านไปแล้ว ⏰ 08:00 📅 2026-10-07"),
            t("- [x] เสร็จแล้ว ⏰ 12:00 📅 2026-10-07 ✅ 2026-10-07"),
            t("- [ ] ไกลเกิน ⏰ 08:00 📅 2026-10-20"),
        )
        val plan = AlarmPlan.plan(tasks, emptyList(), NotifySettings(digestTimes = emptyList(), weeklyReview = false), now)
        val taskAlarms = plan.filter { it.kind == AlarmKind.TASK }
        assertEquals(listOf("พรุ่งนี้"), taskAlarms.map { it.title })
        assertEquals(LocalDateTime.parse("2026-10-08T08:00"), taskAlarms.single().at)
        assertTrue(plan.any { it.kind == AlarmKind.RESCAN })
    }

    @Test
    fun taskAlarmsBetweenTwoMomentsAlsoLookBack() {
        val tasks = listOf(
            t("- [ ] เมื่อเช้า ⏰ 08:00 📅 2026-10-07"),
            t("- [ ] เมื่อวาน ⏰ 08:00 📅 2026-10-06"),
            t("- [x] เสร็จแล้ว ⏰ 09:00 📅 2026-10-07 ✅ 2026-10-07"),
        )
        val missed = AlarmPlan.taskAlarms(tasks, now.minusHours(12), now)
        assertEquals(listOf("เมื่อเช้า"), missed.map { it.title })
        assertEquals("task::- [ ] เมื่อเช้า ⏰ 08:00 📅 2026-10-07", missed.single().id)
    }

    @Test
    fun digestsRollToTomorrowAndWeeklyIsNextSunday() {
        val s = NotifySettings(digestTimes = listOf(LocalTime.of(6, 30), LocalTime.of(17, 0)))
        val plan = AlarmPlan.plan(emptyList(), emptyList(), s, now)
        val digests = plan.filter { it.kind == AlarmKind.DIGEST }.map { it.at }.toSet()
        assertEquals(setOf(LocalDateTime.parse("2026-10-08T06:30"), LocalDateTime.parse("2026-10-07T17:00")), digests)
        assertEquals(LocalDateTime.parse("2026-10-11T20:00"), plan.single { it.kind == AlarmKind.WEEKLY }.at)
    }

    @Test
    fun calendarEventsUseLeadTimeAndCanBeTurnedOff() {
        val events = listOf(
            CalendarEvent(1, "ประชุมทีม", LocalDateTime.parse("2026-10-07T13:00"), LocalDateTime.parse("2026-10-07T14:00")),
            CalendarEvent(2, "เริ่มไปแล้ว", LocalDateTime.parse("2026-10-07T10:35"), LocalDateTime.parse("2026-10-07T11:00")),
        )
        val on = AlarmPlan.plan(emptyList(), events, NotifySettings(calendarLeads = listOf(15)), now).filter { it.kind == AlarmKind.EVENT }
        assertEquals(listOf(LocalDateTime.parse("2026-10-07T12:45")), on.map { it.at })
        assertEquals("อีก 15 นาที (13:00 ถึง 14:00)", on.single().text)
        val off = AlarmPlan.plan(emptyList(), events, NotifySettings(calendarEvents = false), now)
        assertTrue(off.none { it.kind == AlarmKind.EVENT })
        val none = AlarmPlan.plan(emptyList(), events, NotifySettings(calendarLeads = emptyList()), now)
        assertTrue(none.none { it.kind == AlarmKind.EVENT })
    }

    @Test
    fun anEventRemindsAtEveryLeadPickedEvenDaysBefore() {
        // now is Wednesday 7 Oct 10:30.
        val events = listOf(
            CalendarEvent(1, "ประชุมทีมยา", LocalDateTime.parse("2026-10-09T09:00"), LocalDateTime.parse("2026-10-09T10:00")),
            CalendarEvent(2, "สอบ", LocalDateTime.parse("2026-10-14T11:00"), LocalDateTime.parse("2026-10-14T12:00")),
            CalendarEvent(3, "ทั้งวัน", LocalDateTime.parse("2026-10-08T00:00"), LocalDateTime.parse("2026-10-09T00:00"), allDay = true),
        )
        val s = NotifySettings(calendarLeads = listOf(30, 1440, 10080))
        val alarms = AlarmPlan.plan(emptyList(), events, s, now).filter { it.kind == AlarmKind.EVENT }.sortedBy { it.at }
        assertEquals(
            listOf(
                // A week before the exam is today 11:00, within the 48 hours the plan sets.
                LocalDateTime.parse("2026-10-07T11:00") to "อีก 1 สัปดาห์ (พ. 14 ต.ค. 11:00 ถึง 12:00)",
                LocalDateTime.parse("2026-10-08T09:00") to "อีก 1 วัน (ศ. 9 ต.ค. 09:00 ถึง 10:00)",
                LocalDateTime.parse("2026-10-09T08:30") to "อีก 30 นาที (09:00 ถึง 10:00)",
            ),
            alarms.map { it.at to it.text },
        )
        // One alarm per lead: the ids differ, so none replaces another.
        assertEquals(alarms.size, alarms.map { it.id }.toSet().size)
        // Not set: a week before the meeting (passed), the exam's day and half-hour alarms (later than 48 hours, a
        // rescan sets them), and the all-day event (no time to count back from).
        assertTrue(alarms.none { it.title == "ทั้งวัน" })
        // The phone reads far enough ahead for a week's lead.
        assertEquals(48L + 168 + 1, AlarmPlan.eventReadHours(s))
        assertEquals(48L + 0 + 1, AlarmPlan.eventReadHours(NotifySettings(calendarLeads = listOf(30))))
    }

    @Test
    fun leadLabelsReadAsMinutesHoursDaysOrWeeks() {
        assertEquals(
            listOf("5 นาที", "30 นาที", "1 ชั่วโมง", "2 ชั่วโมง", "1 วัน", "2 วัน", "1 สัปดาห์", "90 นาที"),
            listOf(5, 30, 60, 120, 1440, 2880, 10080, 90).map { NotifySettings.leadLabel(it) },
        )
    }

    @Test
    fun anEventInTwoCalendarsIsKeptOnce() {
        val at = LocalDateTime.parse("2026-10-07T13:00")
        val events = listOf(
            CalendarEvent(9, "ประชุมทีม", at, at.plusHours(1)),
            CalendarEvent(4, "ประชุมทีม ", at, at.plusHours(1)),
            // Same title at another time, or another title at the same time: different events.
            CalendarEvent(6, "ประชุมทีม", at.plusDays(1), at.plusDays(1).plusHours(1)),
            CalendarEvent(2, "อีกนัด", at, at.plusHours(1)),
            CalendarEvent(8, "ประชุมทีม", at, at.plusHours(1), allDay = true),
        )
        // The lowest id is kept, whichever copy came first, and the order stays as read.
        assertEquals(listOf(4L, 6L, 2L, 8L), CalendarEvent.distinct(events).map { it.id })
        assertEquals(listOf(4L, 6L, 2L, 8L), CalendarEvent.distinct(events.reversed()).map { it.id }.reversed())
        // Each event once, so the reminder is set once.
        val alarms = AlarmPlan.plan(emptyList(), CalendarEvent.distinct(events), NotifySettings(), now).filter { it.kind == AlarmKind.EVENT && it.at.date == at.date }
        assertEquals(2, alarms.size)
    }

    // Owner, 2026-12-02 (video: Duplicate in Google Calendar, and Omni still listed one): two events the owner made
    // with the same title and time in one calendar are two events, as Google shows them.
    @Test
    fun twoEventsWithTheSameTitleAndTimeInOneCalendarBothStay() {
        val at = LocalDateTime.parse("2026-12-02T00:00")
        val end = at.plusDays(2)
        fun e(id: Long, calendar: Long) = CalendarEvent(id, "ตรวจสอบหน่วยกิจ", at, end, allDay = true, calendarId = calendar)
        // A copy made in the same calendar: both stay, lowest id first.
        assertEquals(listOf(5L, 7L), CalendarEvent.distinct(listOf(e(7, 11), e(5, 11))).map { it.id })
        // The same event in a second calendar (an account synced twice): once.
        assertEquals(listOf(5L), CalendarEvent.distinct(listOf(e(5, 11), e(20, 12))).map { it.id })
        // Two copies in a calendar synced twice: two, not four.
        assertEquals(listOf(5L, 7L), CalendarEvent.distinct(listOf(e(20, 12), e(5, 11), e(21, 12), e(7, 11))).map { it.id })
        // The same row read twice (two reads joined): once.
        assertEquals(listOf(5L), CalendarEvent.distinct(listOf(e(5, 11), e(5, 11))).map { it.id })
        // An event Google has that the phone has not synced (id below zero) next to the phone's row: the phone's.
        assertEquals(listOf(5L), CalendarEvent.distinct(listOf(e(-9, 11), e(5, 11))).map { it.id })
        // Where the calendar is not known (0, the web), copies still match on title and time alone, as before.
        assertEquals(listOf(5L), CalendarEvent.distinct(listOf(e(7, 0), e(5, 0))).map { it.id })
    }

    // The days an event shows on, one rule for the month page, the widgets, the secretary desk and the look-ahead
    // (each wrote it out before; the look-ahead's own form must give the same answers).
    @Test
    fun anEventShowsOnTheSameDaysInEveryView() {
        val d = LocalDate.parse("2026-12-02")
        fun at(day: LocalDate, h: Int, m: Int = 0) = day.atTime(h, m)
        val oneDay = CalendarEvent(1, "ทั้งวัน", d.atStartOfDay(), d.plusDays(1).atStartOfDay(), allDay = true)
        val twoDays = CalendarEvent(2, "สองวัน", d.atStartOfDay(), d.plusDays(2).atStartOfDay(), allDay = true)
        val morning = CalendarEvent(3, "เช้า", at(d, 2, 30), at(d, 8, 30))
        val night = CalendarEvent(4, "ข้ามคืน", at(d, 22), at(d.plusDays(1), 6))
        val toMidnight = CalendarEvent(5, "ถึงเที่ยงคืน", at(d, 0), at(d.plusDays(2), 0))
        val point = CalendarEvent(6, "ไม่มีความยาว", at(d, 9), at(d, 9))
        val all = listOf(oneDay, twoDays, morning, night, toMidnight, point)
        fun days(e: CalendarEvent) = (-1..3).map { d.plusDays(it.toLong()) }.filter { e.onDay(it) }
        assertEquals(listOf(d), days(oneDay))
        assertEquals(listOf(d, d.plusDays(1)), days(twoDays))
        assertEquals(listOf(d), days(morning))
        assertEquals(listOf(d), days(night))
        assertEquals(listOf(d, d.plusDays(1)), days(toMidnight))
        assertEquals(listOf(d), days(point))
        // The look-ahead's form, as it was written there, agrees on every one.
        all.forEach { e ->
            (-1..3).map { d.plusDays(it.toLong()) }.forEach { day ->
                assertEquals(e.begin.date <= day && day < maxOf(e.end.date, e.begin.date.plusDays(1)), e.onDay(day), "${e.title} $day")
            }
        }
    }

    @Test
    fun everyListSaysAnEventsTimeTheSameWay() {
        val d = LocalDate.parse("2026-12-02")
        assertEquals("ทั้งวัน", CalendarEvent(1, "a", d.atStartOfDay(), d.plusDays(1).atStartOfDay(), allDay = true).timeText())
        assertEquals("02:30 ถึง 08:30", CalendarEvent(2, "b", d.atTime(2, 30), d.atTime(8, 30)).timeText())
        // Seconds the calendar may hold are not shown (one list used to print them).
        assertEquals("21:00 ถึง 22:00", CalendarEvent(3, "c", LocalDateTime.parse("2026-12-02T21:00:15"), d.atTime(22, 0)).timeText())
    }

    @Test
    fun dailyDigestListsWhatIsSwitchedOn() {
        val today = LocalDate.parse("2026-10-07")
        val tasks = listOf(
            t("- [ ] เลย ⏫ 📅 2026-10-05"),
            t("- [ ] วันนี้ 📅 2026-10-07"),
            t("- [ ] ตอบ #รอ/พี่เอ ➕ 2026-09-25"),
        )
        val all = Digest.daily(tasks, today, NotifySettings())!!
        assertEquals("เลยกำหนด 1, วันนี้ 1, คนรอ 1", all.title)
        assertTrue(all.lines.any { it == "รอ พี่เอ 12 วัน: ตอบ" })
        val noWaiting = Digest.daily(tasks, today, NotifySettings(digestWaiting = false))!!
        assertTrue(noWaiting.lines.none { it.startsWith("รอ") })
    }
}
