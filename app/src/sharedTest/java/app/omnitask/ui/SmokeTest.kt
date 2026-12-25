package app.omnitask.ui

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.omnitask.model.Lang
import app.omnitask.model.load
import app.omnitask.model.NextThing
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opens the app's screens and sheets, so a crash shows up in CI before it reaches the phone. It runs twice:
 * on the JVM with Robolectric, and on an Android emulator, which catches what only Android's own runtime
 * trips on (its regex engine, for one).
 */
@RunWith(AndroidJUnit4::class)
class SmokeTest {

    @get:Rule
    val rule = createComposeRule()

    /** [slim]: slim mode, on by default since 2026-12-21; the tests that walk the bottom bar set it off. */
    private fun vm(slim: Boolean = false): TaskViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        // As MainActivity does before it draws, so that no work behind the screens is the first to set the language up.
        Lang.load(app)
        SlimMode.set(app, slim)
        // A vault is "picked" so the app shows its screens instead of the welcome page; reading it simply fails.
        app.getSharedPreferences("omnitask", Context.MODE_PRIVATE).edit()
            .putString("vault", "content://com.android.externalstorage.documents/tree/primary%3AVault").commit()
        return TaskViewModel(app)
    }

    @Test
    fun addButtonOpensQuickAdd() {
        val vm = vm()
        rule.setContent { OmniTheme { OmniTaskApp(vm) } }
        rule.onNodeWithContentDescription("เพิ่มงาน").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithText("เพิ่มงาน").fetchSemanticsNodes().isNotEmpty().let { check(it) }
        // The sentence is read as it is typed: the time shows as a chip.
        rule.onAllNodes(hasSetTextAction()).onLast().performTextInput("ส่งรายงาน พรุ่งนี้ 9:00 #งาน !!")
        rule.waitForIdle()
        check(rule.onAllNodesWithText("เวลา 09:00").fetchSemanticsNodes().isNotEmpty()) { "the time was not read" }
    }

    @Test
    fun slimTrayAddOpensQuickAdd() {
        val vm = vm(slim = true)
        rule.setContent { OmniTheme { OmniTaskApp(vm) } }
        rule.waitForIdle()
        // Slim mode: no bottom bar, the Tasks page with its gear, and the floating ball opens the tray with +.
        check(rule.onAllNodesWithContentDescription("ตั้งค่า").fetchSemanticsNodes().isNotEmpty()) { "no gear on Tasks" }
        rule.onNodeWithContentDescription("เครื่องมือ").performClick()
        rule.waitForIdle()
        rule.onAllNodesWithContentDescription("เพิ่มงาน")[0].performClick()
        rule.waitForIdle()
        rule.onAllNodes(hasSetTextAction()).onLast().performTextInput("ส่งรายงาน พรุ่งนี้ 9:00 #งาน !!")
        rule.waitForIdle()
        check(rule.onAllNodesWithText("เวลา 09:00").fetchSemanticsNodes().isNotEmpty()) { "quick add did not open from the tray" }
    }

    @Test
    fun monthPageFramesAndAddsEmoji() {
        val vm = vm()
        vm.requestMonth(MonthRequest(kotlinx.datetime.LocalDate(2026, 10, 15), pick = true))
        rule.setContent { OmniTheme { OmniTaskApp(vm) } }
        rule.waitForIdle()
        check(rule.onAllNodesWithText("ตุลาคม 2569").fetchSemanticsNodes().isNotEmpty()) { "the month page did not open" }
        // One day comes chosen from the widget: the frame and the emoji panels both show.
        // The button sits below the grid, past the bottom of a small test screen: scroll to it first.
        rule.onAllNodesWithText("บันทึกกรอบ")[0].performScrollTo().performClick()
        rule.waitForIdle()
        check(rule.onAllNodesWithText("กรอบเดือนนี้").fetchSemanticsNodes().isNotEmpty()) { "the frame was not saved" }
        rule.onAllNodesWithText("ปิด")[0].performClick()
        rule.waitForIdle()
    }

    @Test
    fun everyScreenRenders() {
        val vm = vm()
        rule.setContent { OmniTheme { OmniTaskApp(vm) } }
        // The assistant sits in the bottom bar's Settings tab; the task views are a switch inside the Tasks tab.
        listOf("งาน", "Kanban", "Matrix", "Timeline", "ปฏิทิน", "โปรเจกต์", "ผู้ช่วย", "โฟกัส").forEach { label ->
            if (label == "ผู้ช่วย") {
                rule.onAllNodesWithText("ตั้งค่า")[0].performClick()
                rule.waitForIdle()
            }
            rule.onAllNodesWithText(label).fetchSemanticsNodes().let { check(it.isNotEmpty()) { "no $label" } }
            rule.onAllNodesWithText(label)[0].performClick()
            rule.waitForIdle()
        }
    }

    /**
     * The owner's today page as it is on a Monday: the new look on, and every row of the page made at once (a tall
     * box, as on the unfolded phone), so two rows with one key close the test as they closed the app (owner 30 Nov:
     * "ahead" twice, the Monday card and the week). The emulator's small screen never drew both, and no test used the
     * new look or a Monday before.
     */
    @Test
    fun todayPageInTheNewLookOnAMonday() {
        val vm = vm()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val before = NewLook.on
        NewLook.set(app, true)
        try {
            val monday = kotlinx.datetime.LocalDate(2026, 11, 30)
            check(NextThing.monday(monday)) { "the test day is not a Monday" }
            rule.setContent {
                OmniTheme {
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.requiredHeight(12000.dp)) {
                        FocusScreen(vm.state.value.copy(today = monday), vm, onOpen = {}, menu = {})
                    }
                }
            }
            rule.waitForIdle()
        } finally {
            NewLook.set(app, before)
        }
    }
}
