package app.omnitask.ui

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.omnitask.ui.Places.Dock
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Slim mode (โหมดเรียบ): off by default and, off, every place as before; on, only Tasks on the bottom bar's + and
 * the side rail, the app opening on Tasks and back leading there (owner, 2026-11-30).
 */
@RunWith(AndroidJUnit4::class)
class SlimModeTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext<Application>()

    // Each test leaves the switch as it found it, so the other tests in this JVM see slim mode as they would alone.
    private var was = true
    @Before fun before() { was = SlimMode.on }
    @After fun after() = SlimMode.set(context, was)

    @Test
    fun onFromTheFirstStartEvenIfAnEarlierBuildSavedOffAndKeptOnThePhone() {
        val prefs = context.getSharedPreferences("omni-slim", Context.MODE_PRIVATE)
        // An earlier build saved "off" under the old key: the owner asked for slim mode on (2026-12-21).
        prefs.edit().clear().putBoolean("on", false).commit()
        SlimMode.reload(context)
        assertTrue(SlimMode.on)
        SlimMode.set(context, false)
        assertFalse(SlimMode.on)
        assertFalse(prefs.getBoolean(SlimMode.KEY, true))
        SlimMode.set(context, true)
        assertTrue(SlimMode.on)
        assertTrue(prefs.getBoolean(SlimMode.KEY, false))
    }

    @Test
    fun offEveryPlaceIsAsBefore() {
        assertEquals(Screen.FOCUS, Places.start(false))
        assertEquals(listOf(Dock.FOCUS, Dock.TASKS, Dock.ADD, Dock.PROJECTS, Dock.SETTINGS), Places.dock(false, newLook = false))
        assertEquals(listOf(Dock.FOCUS, Dock.TASKS, Dock.ADD, Dock.PROJECTS, Dock.SECRETARY), Places.dock(false, newLook = true))
        assertEquals(listOf(Screen.FOCUS, Screen.TASKS, Screen.PROJECTS, Screen.AI), Places.rail(false))
        Screen.entries.forEach { s ->
            assertEquals(s, Places.settle(s, slim = false, switchedOn = false))
            // Off, only the today page plans the day, as before.
            assertFalse(Places.keepsPlan(s, false))
            // Back went to Focus from every other page, and let the phone handle it on Focus.
            assertEquals(if (s == Screen.FOCUS) null else Screen.FOCUS, Places.back(s, false))
            assertEquals(s != Screen.AI, Places.askLine(s, slim = false, newLook = false))
            assertFalse(Places.askLine(s, slim = false, newLook = true))
            assertEquals(s != Screen.AI, Places.assistantButton(s, false))
        }
        assertFalse(Places.gearOnTasks(false))
        assertFalse(Places.menuOnTasks(false))
    }

    @Test
    fun onOnlyTasksIsLeft() {
        assertEquals(Screen.TASKS, Places.start(true))
        assertEquals(listOf(Dock.ADD), Places.dock(true, newLook = false))
        assertEquals(listOf(Dock.ADD), Places.dock(true, newLook = true))
        assertEquals(listOf(Screen.TASKS), Places.rail(true))
        // Switching slim mode on leaves every hidden page for Tasks.
        assertEquals(Screen.TASKS, Places.settle(Screen.FOCUS, slim = true, switchedOn = true))
        assertEquals(Screen.TASKS, Places.settle(Screen.PROJECTS, slim = true, switchedOn = true))
        assertEquals(Screen.TASKS, Places.settle(Screen.AI, slim = true, switchedOn = true))
        assertEquals(Screen.TASKS, Places.settle(Screen.TASKS, slim = true, switchedOn = true))
        assertEquals(Screen.MORE, Places.settle(Screen.MORE, slim = true, switchedOn = true))
        // The page made again (unfolded, restored): Today and Projects, which nothing opens in slim mode, go to Tasks;
        // the assistant's page opened by hand (the widget's button, Settings, quick add) stays.
        assertEquals(Screen.TASKS, Places.settle(Screen.FOCUS, slim = true, switchedOn = false))
        assertEquals(Screen.TASKS, Places.settle(Screen.PROJECTS, slim = true, switchedOn = false))
        assertEquals(Screen.AI, Places.settle(Screen.AI, slim = true, switchedOn = false))
        assertEquals(Screen.MORE, Places.settle(Screen.MORE, slim = true, switchedOn = false))
        // The day is planned without the hidden today page, and the side rail's menu sits on Tasks.
        Screen.entries.filter { it != Screen.FOCUS }.forEach { assertTrue(Places.keepsPlan(it, true)) }
        assertTrue(Places.menuOnTasks(true))
        // Back leads to Tasks, never to Focus; on Tasks the phone handles it.
        assertNull(Places.back(Screen.TASKS, true))
        Screen.entries.filter { it != Screen.TASKS }.forEach { assertEquals(Screen.TASKS, Places.back(it, true)) }
        Screen.entries.forEach { s ->
            assertFalse(Places.askLine(s, slim = true, newLook = false))
            assertFalse(Places.askLine(s, slim = true, newLook = true))
            assertFalse(Places.assistantButton(s, true))
        }
        assertTrue(Places.gearOnTasks(true))
    }
}
