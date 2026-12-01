package app.omnitask.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Obsidian opens only when the owner presses its button (owner, 2026-12-01: "on demand popup button to update"). It used to
 * open by itself whenever the app came to the front and the phone's copy was behind the secretary's last round. The app's
 * code cannot be run on a development machine without the Android SDK, so this reads the source the way the build sees it.
 */
class ObsidianPopupGuardTest {

    private val src = File("src/main/java/app/omnitask")
    private val vm = File(src, "ui/TaskViewModel.kt").readText()

    @Test
    fun noAutomaticOpenLeftInTheViewModel() {
        assertFalse("the automatic open on coming to the front is back", vm.contains("openObsidianIfBehind"))
        assertFalse("the automatic open on coming to the front is back", vm.contains("checkSyncOnLoad"))
    }

    @Test
    fun theObsidianAddressIsOnlyBuiltByTheButtonsFunction() {
        val start = vm.indexOf("fun openObsidianNow()")
        assertTrue("the button's function is missing", start >= 0)
        val end = vm.indexOf("\n    fun ", start + 10).let { if (it < 0) vm.length else it }
        var at = vm.indexOf("obsidian://")
        var found = 0
        while (at >= 0) {
            found++
            assertTrue("obsidian:// is built outside the button's function (index $at)", at in start until end)
            at = vm.indexOf("obsidian://", at + 1)
        }
        assertTrue("nothing opens Obsidian at all", found > 0)
    }

    @Test
    fun onlyTheMenuCallsTheButtonsFunction() {
        val callers = src.walkTopDown().filter { it.extension == "kt" }
            .filter { Regex("""\bopenObsidianNow\(""").containsMatchIn(it.readText()) || it.readText().contains("::openObsidianNow") }
            .map { it.name }.toSortedSet()
        assertEquals(setOf("OmniTaskApp.kt", "TaskViewModel.kt"), callers)
        assertFalse("coming to the front must not call it", File(src, "MainActivity.kt").readText().contains("openObsidianNow"))
    }
}
