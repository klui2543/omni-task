package app.omnitask.ui

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.omnitask.ui.Places.Dock
import org.junit.After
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

    @After fun after() = SlimMode.set(context, false)

    @Test
    fun offUntilSwitchedOnAndKeptOnThePhone() {
        val prefs = context.getSharedPreferences("omni-slim", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        SlimMode.load(context)
        assertFalse(SlimMode.on)
        SlimMode.set(context, true)
        assertTrue(SlimMode.on)
        assertTrue(prefs.getBoolean("on", false))
        SlimMode.set(context, false)
        assertFalse(SlimMode.on)
        assertFalse(prefs.getBoolean("on", true))
    }

    @Test
    fun offEveryPlaceIsAsBefore() {
        assertEquals(Screen.FOCUS, Places.start(false))
        assertEquals(listOf(Dock.FOCUS, Dock.TASKS, Dock.ADD, Dock.PROJECTS, Dock.SETTINGS), Places.dock(false, newLook = false))
        assertEquals(listOf(Dock.FOCUS, Dock.TASKS, Dock.ADD, Dock.PROJECTS, Dock.SECRETARY), Places.dock(false, newLook = true))
        assertEquals(listOf(Screen.FOCUS, Screen.TASKS, Screen.PROJECTS, Screen.AI), Places.rail(false))
        Screen.entries.forEach { s ->
            assertEquals(s, Places.land(s, false))
            // Back went to Focus from every other page, and let the phone handle it on Focus.
            assertEquals(if (s == Screen.FOCUS) null else Screen.FOCUS, Places.back(s, false))
            assertEquals(s != Screen.AI, Places.askLine(s, slim = false, newLook = false))
            assertFalse(Places.askLine(s, slim = false, newLook = true))
            assertEquals(s != Screen.AI, Places.assistantButton(s, false))
        }
        assertFalse(Places.gearOnTasks(false))
    }

    @Test
    fun onOnlyTasksIsLeft() {
        assertEquals(Screen.TASKS, Places.start(true))
        assertEquals(listOf(Dock.ADD), Places.dock(true, newLook = false))
        assertEquals(listOf(Dock.ADD), Places.dock(true, newLook = true))
        assertEquals(listOf(Screen.TASKS), Places.rail(true))
        // A jump the app makes itself (a widget's assistant request) never lands on a hidden page.
        assertEquals(Screen.TASKS, Places.land(Screen.FOCUS, true))
        assertEquals(Screen.TASKS, Places.land(Screen.PROJECTS, true))
        assertEquals(Screen.TASKS, Places.land(Screen.AI, true))
        assertEquals(Screen.TASKS, Places.land(Screen.TASKS, true))
        assertEquals(Screen.MORE, Places.land(Screen.MORE, true))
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
