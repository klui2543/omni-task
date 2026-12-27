package app.omnitask.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.omnitask.data.FreeTimeSource
import app.omnitask.data.RunAdvice
import app.omnitask.model.FreeTime
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The free time panel on the secretary's page (specs/free-time): the strip, and the day, week and month behind it. */
@RunWith(AndroidJUnit4::class)
class FreeTimePanelTest {

    @get:Rule
    val rule = createComposeRule()

    private val open = mutableStateOf(false)

    private var said: Pair<String, Boolean?>? = null

    private fun show(read: FreeTimeSource.Read = FreeTimeSample.read()) {
        rule.setContent { OmniTheme { FreeTimeCards(read, FreeTimeSample.now, open.value, { open.value = it }) } }
        rule.waitForIdle()
    }

    private fun shown(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    private fun tap(text: String) { rule.onNodeWithText(text).performScrollTo().performClick(); rule.waitForIdle() }

    @Test
    fun theStripOpensAndFolds() {
        show()
        rule.onNodeWithText("ว่างถึง 24:00").assertIsDisplayed()
        assertTrue(shown("เหลือ 7 ชม."))
        assertFalse(shown("สัปดาห์"))
        rule.onNodeWithText("ดูเพิ่ม").performClick()
        rule.waitForIdle()
        assertTrue(shown("สัปดาห์") && shown("17:00 ถึง 24:00"))
        assertFalse("no word for what the time suits", shown("งานเบา") || shown("ทำงานลึก"))
        assertFalse("no bedtime is told", shown("นอน") || shown("ผ่อน"))
        assertFalse("the two buttons the owner took out", shown("ใส่งาน") || shown("กันไว้พัก"))
        rule.onNodeWithText("พับ").performScrollTo().performClick()
        rule.waitForIdle()
        assertFalse(shown("สัปดาห์"))
    }

    private fun showRun(run: RunAdvice.Read?) {
        open.value = true
        rule.setContent { OmniTheme { FreeTimeCards(FreeTimeSample.read(), FreeTimeSample.now, true, {}, run = run) } }
        rule.waitForIdle()
    }

    @Test
    fun theNextSessionIsOnTopOfEveryView() {
        showRun(FreeTimeSample.run())
        assertTrue(shown("วิ่งครั้งต่อไป") && shown("วันนี้ 22 ธ.ค. 17:00") && shown("วันลงเวรดึก วิ่งสั้นและเบาพอ"))
        assertTrue(shown("ศ 25 17:00") && shown("เวท"))
        assertTrue(shown("สัปดาห์นี้เวรดึก 3 คืน เป้าวิ่ง 2 ครั้ง เวท 1 ครั้ง วิ่งแล้ว 1 ครั้ง"))
        tap("สัปดาห์")
        assertTrue(shown("วิ่งครั้งต่อไป"))
        tap("เดือน")
        assertTrue(shown("วิ่งครั้งต่อไป"))
    }

    @Test
    fun runsNotKnownAndAnOldPlanAreSaid() {
        showRun(FreeTimeSample.run(runs = null).copy(counting = false, planFrom = LocalDate.parse("2026-12-20")))
        assertFalse(shown("วิ่งแล้ว 0"))
        assertTrue(shown("ยังไม่ได้เปิดบันทึกการวิ่งจากนาฬิกา") && shown("ใช้แผนที่อ่านไว้เมื่อ 20 ธ.ค."))
    }

    @Test
    fun withoutAPlanNothingIsSuggested() {
        showRun(RunAdvice.Read.NoPlan)
        assertTrue(shown("อ่านแผนวิ่งไม่ได้") && shown("17:00 ถึง 24:00"))
        assertFalse(shown("ครั้งต่อไป"))
    }

    @Test
    fun theDayPagesOnAndEveryColourHasItsName() {
        open.value = true
        show()
        repeat(4) { rule.onNodeWithContentDescription("ถัดไป").performClick(); rule.waitForIdle() }
        assertTrue(shown("เสาร์ 26 ธ.ค.") && shown("13:30 ถึง 24:00") && shown("นอนชดเชย (จากนาฬิกา)"))
        // The key: only what the bar shows.
        assertTrue(shown("นอนชดเชย") && shown("ไม่นับว่าง"))
        assertFalse(shown("งานประจำ"))
    }

    @Test
    fun theWeekTellsTheMostFreeDayAndOpensADay() {
        open.value = true
        show()
        tap("สัปดาห์")
        assertTrue(shown("วันว่างมากที่สุด") && shown("อาทิตย์ 27 ธ.ค.") && shown("08:45 ถึง 24:00"))
        assertFalse(shown("งานเบา") || shown("ทำงานลึก"))
        tap("27 ธ.ค.")
        assertTrue(shown("อาทิตย์ 27 ธ.ค."))
    }

    @Test
    fun theMonthShowsNextMonthsDaysOff() {
        open.value = true
        show()
        tap("เดือน")
        assertTrue(shown("ธันวาคม"))
        rule.onNodeWithContentDescription("ถัดไป").performClick()
        rule.waitForIdle()
        assertTrue(shown("มกราคม") && shown("หยุดเต็มวัน") && shown("เพิ่งลงเวรดึก"))
    }

    @Test
    fun theTimeWithThePartnerIsToldInEveryView() {
        open.value = true
        show()
        // 19:00 to 20:00 is theirs.
        assertTrue(shown("แฟนว่างด้วย 17:00 ถึง 19:00, 20:00 ถึง 24:00"))
        tap("สัปดาห์")
        assertTrue(shown("ว่างตรงกับแฟนมากสุด"))
        tap("เดือน")
        assertTrue(shown("ว่างตรงกับแฟน") && shown("แฟนว่างด้วย 1 ชม. ขึ้นไป"))
    }

    @Test
    fun anEntryThatIsNotClearIsAskedInOnePlaceAndTheAnswerCanBeChanged() {
        open.value = true
        val read = FreeTimeSample.read()
        val today = read.days.first().date
        fun with(takes: Boolean?) = read.copy(days = read.days.map { if (it.date == today) it.copy(both = emptyList(), theirs = listOf(FreeTime.Theirs("ตีแบดพี่ๆ", takes, asked = true))) else it })
        val shownRead = mutableStateOf(with(null))
        val asks = mutableStateOf(false)
        rule.setContent { OmniTheme { FreeTimeCards(shownRead.value, FreeTimeSample.now, true, {}, asksOpen = asks.value, onAsks = { asks.value = it }, onAnswer = { t, b -> said = t to b; shownRead.value = with(b) }) } }
        rule.waitForIdle()
        assertTrue(shown("แฟนมี 1 รายการที่ไม่แน่ใจ") && shown("แฟน: ยังไม่แน่ใจ"))
        assertFalse("only once opened", shown("แฟนไม่ว่างใช่ไหม"))
        tap("ตอบ")
        tap("ใช่ ไม่ว่าง")
        assertEquals("ตีแบดพี่ๆ" to true, said)
        assertTrue(shown("ตอบครบแล้ว") && shown("แฟนไม่ว่าง: ตีแบดพี่ๆ"))
        tap("แก้")
        assertEquals("ตีแบดพี่ๆ" to null, said)
        tap("ไม่ใช่ ยังว่าง")
        assertEquals("ตีแบดพี่ๆ" to false, said)
        assertTrue(shown("ไม่ได้หักเวลา"))
        // An untimed shift and a free evening after it do not contradict each other.
        shownRead.value = read.copy(days = read.days.map { if (it.date == today) it.copy(theirs = listOf(FreeTime.Theirs("ซ้อมเวร", true, shift = true))) else it })
        rule.waitForIdle()
        assertTrue(shown("แฟนว่างด้วย 17:00"))
        assertFalse(shown("แฟนไม่ว่าง: ซ้อมเวร"))
    }

    @Test
    fun aPartnerNotReadIsNotSaidToBeFree() {
        open.value = true
        val plain = FreeTimeSample.read().let { r -> r.copy(days = r.days.map { it.copy(both = emptyList(), theirs = emptyList()) }, partner = FreeTimeSource.Partner.UNREAD) }
        show(plain)
        assertTrue(shown("อ่านปฏิทินของแฟนไม่ได้"))
        assertFalse(shown("แฟนว่างด้วย"))
        tap("สัปดาห์")
        assertFalse(shown("ว่างตรงกับแฟน"))
    }

    @Test
    fun anUnreadableCalendarIsSaidAndNothingIsFree() {
        open.value = true
        show(FreeTimeSource.Read.NoCalendar)
        assertTrue(shown("อ่านปฏิทินไม่ได้"))
        assertFalse(shown("ว่างถึง"))
        assertFalse("the chat gets its place back", open.value)
    }
}
