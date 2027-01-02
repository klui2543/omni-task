package app.omnitask.model

import app.omnitask.data.TaskLine
import app.omnitask.notify.CalendarEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

class AgendaGroupsTest {
    // Monday 21 Dec 2026, so this week ends Sunday the 27th and next week ends Sunday 3 Jan.
    private val today = LocalDate.parse("2026-12-21")
    private fun t(line: String) = TaskLine.parse(line)!!
    private fun ev(id: Long, title: String, begin: String, end: String, allDay: Boolean = false) =
        CalendarEvent(id, title, LocalDateTime.parse(begin), LocalDateTime.parse(end), allDay, calendarId = 1)

    private val late = t("- [ ] เลยแล้ว 📅 2026-12-12")
    private val now = t("- [ ] ลงประชุม 📅 2026-12-21")
    private val cpap = t("- [ ] ล้าง CPAP 📅 2026-12-27")
    private val nextWeek = t("- [ ] งานสัปดาห์หน้า 📅 2026-12-29")
    private val far = t("- [ ] งานไกล 📅 2027-02-01")
    private val tomorrowTask = t("- [ ] งานพรุ่งนี้ 📅 2026-12-22")
    private val all = listOf(late, now, cpap, nextWeek, far, tomorrowTask)

    private fun laid(events: List<CalendarEvent>, withEvents: Boolean = true) =
        AgendaGroups.of(TaskQuery().run(all, today), events, today, withEvents)

    private val events = listOf(
        ev(1, "O11 เช้า", "2026-12-21T02:30", "2026-12-21T08:30"),
        ev(2, "คลังยา", "2026-12-21T17:00", "2026-12-21T22:00"),
        ev(3, "ตัดรอบ", "2026-12-22T00:00", "2026-12-23T00:00", allDay = true),
        ev(4, "ปีใหม่", "2026-12-31T18:00", "2026-12-31T22:00"),
        ev(5, "ไกลมาก", "2027-02-20T10:00", "2027-02-20T11:00"),
        ev(6, "ต้นปี", "2027-01-10T10:00", "2027-01-10T11:00"),
    )

    @Test
    fun groupsRunOverdueTodayTomorrowThisWeekNextWeekLater() {
        assertEquals(listOf("เลยกำหนด", "วันนี้", "พรุ่งนี้", "สัปดาห์นี้", "สัปดาห์หน้า", "หลังจากนั้น"), laid(events).map { it.label })
    }

    @Test
    fun overdueKeepsTasksOnlyAndEventsComeBeforeTheTasksOfTheirDay() {
        val g = laid(events)
        assertEquals(0, g[0].events)
        val today = g[1].items
        assertEquals(listOf("O11 เช้า", "คลังยา"), today.filterIsInstance<AgendaItem.At>().map { it.event.title })
        assertTrue(today.first() is AgendaItem.At && today.last() is AgendaItem.Of)
        assertEquals("2 งาน".takeIf { false } ?: "1 งาน 2 นัด", g[1].countText)
    }

    @Test
    fun anAllDayEventShowsOnTomorrowAndLaterGroupsAreFoldedWithDayHeads() {
        val g = laid(events)
        assertEquals(listOf("งานพรุ่งนี้"), g[2].items.filterIsInstance<AgendaItem.Of>().map { it.task.title })
        assertTrue(g[2].items.any { it is AgendaItem.At && it.event.title == "ตัดรอบ" })
        assertTrue(g[4].dayHeads && g[3].dayHeads && !g[1].dayHeads && !g[2].dayHeads)
        assertTrue(g[5].foldedByDefault && !g[4].foldedByDefault)
        // An event inside the horizon shows under Later; one beyond it (20 Feb) does not.
        assertEquals(listOf("ต้นปี"), g[5].items.filterIsInstance<AgendaItem.At>().map { it.event.title })
    }

    @Test
    fun withoutEventsTheGroupsAreTheTasksOnlyAsBefore() {
        val g = laid(events, withEvents = false)
        assertEquals(TaskQuery().run(all, today).map { it.label }, g.map { it.label })
        assertFalse(g.any { grp -> grp.items.any { it is AgendaItem.At } })
    }

    @Test
    fun eventsShowOnlyForTheDateGroupingWithNothingNarrowing() {
        assertTrue(AgendaGroups.showsEvents(TaskQuery()))
        assertFalse(AgendaGroups.showsEvents(TaskQuery(groupBy = GroupBy.TAG)))
        assertFalse(AgendaGroups.showsEvents(TaskQuery(tags = setOf("รอ"))))
        assertFalse(AgendaGroups.showsEvents(TaskQuery(text = "ยา")))
    }

    @Test
    fun onASundayTomorrowIsNextWeeksMonday() {
        val sunday = LocalDate.parse("2026-12-27")
        val monday = t("- [ ] งานจันทร์ 📅 2026-12-28")
        val g = AgendaGroups.of(TaskQuery().run(listOf(monday), sunday), emptyList(), sunday, true)
        assertEquals(listOf("พรุ่งนี้"), g.map { it.label })
    }

    @Test
    fun aDatedLinkEndsItsDayAPastOneIsOverdueAndAnUndatedOneIsNotListed() {
        val links = Bookmarks.links(
            "- เลยวัน | x | - | 2026-12-01 | https://a | 📅 2026-12-20\n- วันนี้ | x | - | 2026-12-01 | https://b | 📅 2026-12-21\n" +
                "- พรุ่งนี้ | x | - | 2026-12-01 | https://c | 📅 2026-12-22\n- ไกลมาก | x | - | 2026-12-01 | https://d | 📅 2027-03-01\n- ไม่มีวัน | x | - | 2026-12-01 | https://e",
        )
        val g = AgendaGroups.of(TaskQuery().run(all, today), events, today, true, links)
        assertEquals(listOf("เลยวัน", "วันนี้", "พรุ่งนี้", "ไกลมาก"), g.flatMap { it.items }.filterIsInstance<AgendaItem.See>().map { it.link.title })
        val now = g.first { it.label == "วันนี้" }
        assertTrue(now.items.last() is AgendaItem.See)
        assertEquals("1 งาน 2 นัด 1 ลิงก์", now.countText)
        assertTrue(g.first { it.label == "พรุ่งนี้" }.items.last() is AgendaItem.See)
        assertTrue(g.last { it.links > 0 }.foldedByDefault)
    }

    /** Klui, 2027-01-02: "why no show my task not done on 1st Jan", then "A": a link whose day went by unseen is in Overdue. */
    @Test
    fun aLinkPastItsDayStaysInOverdueUntilItIsSeen() {
        val links = Bookmarks.links(
            "- ใหม่กว่า | x | - | 2026-12-01 | https://b | 📅 2026-12-20\n- เก่ากว่า | x | - | 2026-12-01 | https://a | 📅 2026-12-18\n" +
                "- ดูแล้ว | x | - | 2026-12-01 | https://c | 📅 2026-12-19 | ✅ 2026-12-19",
        )
        val g = AgendaGroups.of(TaskQuery().run(listOf(t("- [ ] งานค้าง 📅 2026-12-17")), today), emptyList(), today, true, links)
        assertEquals(listOf("เลยกำหนด"), g.map { it.label })
        assertTrue(g.single().items.first() is AgendaItem.Of)
        assertEquals(listOf("เก่ากว่า", "ใหม่กว่า"), g.single().items.filterIsInstance<AgendaItem.See>().map { it.link.title })
        assertEquals("1 งาน 2 ลิงก์", g.single().countText)
        assertEquals(listOf("เลยกำหนด"), AgendaGroups.of(emptyList(), emptyList(), today, true, links).map { it.label })
    }
}
