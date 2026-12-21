package app.omnitask.model

import app.omnitask.data.TaskLine
import app.omnitask.notify.CalendarEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

class SecretaryCardTest {
    private val today = LocalDate.parse("2026-12-21")
    private var line = 0
    private fun t(text: String) = TaskLine.parse(text)!!.copy(fileUri = "note", lineIndex = line++)

    private val todayTask = t("- [ ] ส่งรายงานยา 📅 2026-12-21")
    private val tomorrowTask = t("- [ ] ซื้อของเข้าบ้าน ⏳ 2026-12-22")
    private val late = t("- [ ] ต่ออายุใบประกอบ 📅 2026-12-18")
    private val meeting = CalendarEvent(1, "ประชุมทีม", LocalDateTime.parse("2026-12-21T13:00"), LocalDateTime.parse("2026-12-21T14:00"), false, 1)

    private fun ctx() = SecretaryDesk.Ctx(listOf(todayTask, tomorrowTask, late), listOf(meeting), today, LocalDateTime(2026, 12, 21, 10, 0))
    private fun app(b: SecretaryGuide.Builtin) = SecretaryGuide.Action.App(b)

    @Test
    fun buttonsFollowTheGuideAndAlwaysHaveThisWeek() {
        val noWeek = SecretaryGuide.Guide(SecretaryGuide.DEFAULT_BUBBLES.map { if (it.action == app(SecretaryGuide.Builtin.WEEK)) it.copy(on = false) else it })
        val labels = SecretaryCard.bubbles(noWeek).map { it.label }
        assertEquals(noWeek.shown.map { it.label } + "สัปดาห์นี้", labels)
        // Shown already: kept where the owner put it, not twice.
        assertEquals(SecretaryGuide.DEFAULT.shown.map { it.label }, SecretaryCard.bubbles(SecretaryGuide.DEFAULT).map { it.label })
    }

    @Test
    fun todayListsEventsAsLinesAndWorkAsRowsToTick() {
        val a = SecretaryCard.answer(SecretaryGuide.Bubble("วันนี้มีอะไร", app(SecretaryGuide.Builtin.TODAY)), ctx(), SecretaryGuide.DEFAULT)!!
        assertTrue(a.title.startsWith("วันนี้"))
        assertEquals(listOf<SecretaryCard.Row>(SecretaryCard.Row.Line("13:00 ประชุมทีม"), SecretaryCard.Row.Work(todayTask, "")), a.rows)
    }

    @Test
    fun weekAnswersOnTheWidget() {
        val a = SecretaryCard.answer(SecretaryGuide.Bubble("สัปดาห์นี้", app(SecretaryGuide.Builtin.WEEK)), ctx(), SecretaryGuide.DEFAULT)!!
        // Each day's events on a line, its work as rows to tick with the day beside them; empty days left out.
        assertEquals(
            listOf<SecretaryCard.Row>(
                SecretaryCard.Row.Line("จ 21: ประชุมทีม"),
                SecretaryCard.Row.Work(todayTask, "จ 21"),
                SecretaryCard.Row.Work(tomorrowTask, "อ 22"),
            ),
            a.rows,
        )
    }

    @Test
    fun nextPutsTheTaskFirstToTick() {
        val a = SecretaryCard.answer(SecretaryGuide.Bubble("ตอนนี้ทำอะไรดี", app(SecretaryGuide.Builtin.NEXT)), ctx(), SecretaryGuide.DEFAULT)!!
        assertTrue(a.rows.first() is SecretaryCard.Row.Work)
    }

    @Test
    fun theWidgetHasNoMoreButton() {
        val g = SecretaryGuide.Guide(SecretaryGuide.DEFAULT_BUBBLES + SecretaryGuide.Bubble("ต่อ", app(SecretaryGuide.Builtin.MORE)))
        assertTrue(SecretaryCard.bubbles(g).none { it.label == "ต่อ" })
    }

    @Test
    fun claudeAndMoreAreForTheAppOnly() {
        assertNull(SecretaryCard.answer(SecretaryGuide.Bubble("ถาม Claude", SecretaryGuide.Action.Claude("")), ctx(), SecretaryGuide.DEFAULT))
        assertNull(SecretaryCard.answer(SecretaryGuide.Bubble("ต่อ", app(SecretaryGuide.Builtin.MORE)), ctx(), SecretaryGuide.DEFAULT))
    }

    @Test
    fun leftOverShowsTheProposedDays() {
        val a = SecretaryCard.answer(SecretaryGuide.Bubble("งานค้าง", app(SecretaryGuide.Builtin.LATE)), ctx(), SecretaryGuide.DEFAULT)!!
        assertEquals(listOf(late), a.rows.map { (it as SecretaryCard.Row.Work).task })
    }
}
