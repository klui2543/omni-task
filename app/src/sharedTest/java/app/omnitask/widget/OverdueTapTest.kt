package app.omnitask.widget

import android.app.Application
import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.omnitask.MainActivity
import app.omnitask.data.TaskLine
import app.omnitask.model.DateBucket
import app.omnitask.model.TaskAsk
import app.omnitask.model.TaskQuery
import app.omnitask.ui.NewLook
import app.omnitask.ui.OmniTaskApp
import app.omnitask.ui.OmniTheme
import app.omnitask.ui.SlimMode
import app.omnitask.ui.TaskViewModel
import app.omnitask.ui.UiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What the overdue widget's taps open (owner, 2026-12-22): the head the whole list, a row its own task. */
@RunWith(AndroidJUnit4::class)
class OverdueTapTest {

    @get:Rule
    val rule = createComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private fun at(line: Int, raw: String) = TaskLine.parse(raw)!!.copy(fileUri = "note", lineIndex = line)
    private val air = "- [ ] โทรนัดช่างแอร์ 📅 2020-12-18"
    private val car = "- [ ] ต่อประกันรถ 📅 2020-12-19"

    private val lookBefore = NewLook.on
    private val slimBefore = SlimMode.on

    @After
    fun putBack() {
        NewLook.set(app, lookBefore)
        SlimMode.set(app, slimBefore)
    }

    private fun kept() = app.getSharedPreferences("omnitask", Context.MODE_PRIVATE).getString("tasks.query", null)

    private fun vm(): TaskViewModel {
        NewLook.set(app, true)
        SlimMode.set(app, true)
        // A test that shows no screen has nothing to pass these two writes on, and waits for them for ever when another
        // class's screens ran before it.
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        app.getSharedPreferences("omnitask", Context.MODE_PRIVATE).edit().clear()
            .putString("vault", "content://com.android.externalstorage.documents/tree/primary%3AVault").commit()
        return TaskViewModel(app)
    }

    /** Puts tasks on screen as a read of the notes would; the vault of the tests cannot be read. */
    @Suppress("UNCHECKED_CAST")
    private fun TaskViewModel.put(change: (UiState) -> UiState) {
        val f = TaskViewModel::class.java.getDeclaredField("_state").apply { isAccessible = true }
        rule.runOnIdle { (f.get(this) as MutableStateFlow<UiState>).update(change) }
        rule.waitForIdle()
    }

    private fun shows(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun eachRowCarriesItsOwnTask() {
        val a = taskIntent(app, at(3, air))
        val b = taskIntent(app, at(4, car))
        // PendingIntents that differ only in extras are one and the same, so every row would open the last task.
        assertFalse(a.filterEquals(b))
        assertEquals(MainActivity.ACTION_TASK, b.getStringExtra(MainActivity.EXTRA_ACTION))
        assertEquals("note#4", b.getStringExtra(MainActivity.EXTRA_TASK_KEY))
        assertEquals(car, b.getStringExtra(MainActivity.EXTRA_TASK_RAW))
    }

    @Test
    fun theHeadOpensTheWholeListPastAKeptFilter() {
        val vm = vm()
        rule.setContent { OmniTheme { OmniTaskApp(vm) } }
        vm.put { it.copy(tasks = listOf(at(3, air), at(4, car)), tasksRead = true, loading = false, query = TaskQuery(buckets = setOf(DateBucket.TODAY), text = "ไม่มี")) }
        assertFalse(shows("มุมมอง: รายการ"))
        rule.runOnIdle { vm.requestOverdue(true) }
        rule.waitForIdle()
        assertTrue("the list is not the view", shows("มุมมอง: รายการ"))
        assertTrue("the overdue task is not on it", shows("ต่อประกันรถ"))
        assertEquals(0, vm.state.value.query.activeFilters)
        assertFalse(vm.state.value.overdueAsk)
    }

    @Test
    fun theOwnersFilterStaysKeptUntilTheOwnerChangesIt() {
        val vm = vm()
        val own = TaskQuery(folders = setOf("Siriraj"))
        rule.runOnIdle {
            vm.setQuery(own)
            vm.showOverdueList()
            // Another view picked from the widget's list, and the widget tapped again.
            vm.setTasksLayout(null)
            vm.showOverdueList()
            vm.setTasksLayout(null)
        }
        assertEquals(own.encodeView(), kept())
        rule.runOnIdle { vm.setQuery(TaskQuery(folders = setOf("Home"))) }
        assertEquals(TaskQuery(folders = setOf("Home")).encodeView(), kept())
    }

    @Test
    fun aTitleBeingTypedIsNeverWrittenOnTheTaskThatTookTheLine() {
        val vm = vm()
        rule.setContent { OmniTheme { OmniTaskApp(vm) } }
        vm.put { it.copy(tasks = listOf(at(3, air), at(4, car)), tasksRead = false, loading = true) }
        rule.runOnIdle { vm.requestTask(TaskAsk("note#4", car)) }
        rule.waitForIdle()
        // The title in the sheet (the note's name and line stand under it), not the same task on the page behind.
        rule.onNode(hasText("ต่อประกันรถ") and hasClickAction() and hasAnySibling(hasText("บรรทัด 5", substring = true)))
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        // The title's own box, not the subtask box under it.
        rule.onNode(hasSetTextAction() and hasText("ต่อประกันรถ")).performTextInput("ด่วน ")
        rule.waitForIdle()
        vm.put { it.copy(tasks = listOf(at(4, air), at(5, car)), tasksRead = true) }
        // Still being read, so still followed: the sheet has moved with the task and shows no other one.
        assertTrue(shows("บรรทัด 6"))
        assertFalse(shows("บรรทัด 5"))
        val titles = vm.state.value.tasks.associate { it.key to it.title }
        assertEquals("โทรนัดช่างแอร์", titles["note#4"])
        val typed = titles.getValue("note#5")
        assertTrue("what was typed is not on its own task: $titles", "ต่อประกันรถ" in typed && "ด่วน" in typed)
    }

    @Test
    fun aNewOverdueGroupComesIntoViewWhenTheNotesAreReadAgain() {
        val vm = vm()
        rule.setContent { OmniTheme { OmniTaskApp(vm) } }
        val later = (10..40).map { at(it, "- [ ] งานไม่มีวัน $it") }
        vm.put { it.copy(tasks = later, tasksRead = true, loading = true) }
        rule.runOnIdle { vm.requestOverdue(true) }
        rule.waitForIdle()
        vm.put { it.copy(tasks = later + at(4, car), loading = false) }
        rule.onAllNodesWithText("ต่อประกันรถ").onFirst().assertIsDisplayed()
    }

    @Test
    fun aRowOpensItsTaskAndFollowsItWhenTheNotesAreRead() {
        val vm = vm()
        rule.setContent { OmniTheme { OmniTaskApp(vm) } }
        vm.put { it.copy(tasks = listOf(at(3, air), at(4, car)), tasksRead = false, loading = true) }
        rule.runOnIdle { vm.requestTask(TaskAsk("note#4", car)) }
        rule.waitForIdle()
        // The sheet's line under the title names the note and the line (counted from 1).
        assertTrue("the task did not open", shows("บรรทัด 5"))
        // A line was added above on another device: the sheet stays on the same task, now one line lower.
        vm.put { it.copy(tasks = listOf(at(4, air), at(5, car)), tasksRead = true, loading = false) }
        assertTrue("the sheet stayed on the line, not on the task", shows("บรรทัด 6"))
        assertNull(vm.state.value.taskAsk)
    }

    @Test
    fun aTaskThatIsGoneOpensNothingAndSaysSo() {
        val vm = vm()
        rule.setContent { OmniTheme { OmniTaskApp(vm) } }
        vm.put { it.copy(tasks = listOf(at(4, air)), tasksRead = true, loading = false) }
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { vm.requestTask(TaskAsk("note#4", car)) }
        rule.mainClock.advanceTimeBy(600)
        assertTrue(shows("ไม่พบงานนี้แล้ว"))
        assertFalse(shows("บรรทัด 5"))
        assertNull(vm.state.value.taskAsk)
    }
}
