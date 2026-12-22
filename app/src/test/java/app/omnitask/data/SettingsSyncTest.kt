package app.omnitask.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The settings file in the vault against the phone's own settings. The case from the owner's clip (2026-11-20):
 * the month grid went back to "สีตามความแน่น" after it was set to "ชื่องาน" on the phone.
 */
@RunWith(AndroidJUnit4::class)
class SettingsSyncTest {

    private lateinit var context: Context
    private val prefs get() = context.getSharedPreferences("omnitask", Context.MODE_PRIVATE)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs.edit().clear().commit()
    }

    /** A settings file as Android and the web write it. */
    private fun file(savedAt: Long, vararg strings: Pair<String, String>): String {
        val body = strings.joinToString(",\n") { (k, v) -> "    \"$k\": { \"string\": \"$v\" }" }
        return "{\n  \"version\": 1,\n  \"savedAt\": $savedAt,\n  \"settings\": {\n$body\n  }\n}"
    }

    @Test
    fun aChoiceMadeOnThePhoneIsNotOverwrittenByAnOlderOneFromTheFile() {
        // The phone and the file agree: the grid shades by load.
        SettingsSync.loadText(context, file(100, "monthCells" to "tint", "tasks.layout" to "CALENDAR"))
        assertEquals("tint", prefs.getString("monthCells", null))
        // The owner picks titles on the phone; the save to the vault has not gone out yet (or failed).
        prefs.edit().putString("monthCells", "bars").commit()
        // Meanwhile another device (the web tab in Obsidian) writes the file: it carries the old choice and a newer time.
        SettingsSync.loadText(context, file(200, "monthCells" to "tint", "tasks.layout" to "LIST"))
        assertEquals("the phone's own new choice must stay", "bars", prefs.getString("monthCells", null))
        assertEquals("what the other device changed still comes in", "LIST", prefs.getString("tasks.layout", null))
        assertTrue("the phone owes the file its choice", SettingsSync.pending(context))
    }

    /** CONTROL: passes before and after the fix. A setting left alone on the phone takes the file's newer value. */
    @Test
    fun aSettingNotChangedOnThePhoneTakesTheNewerFile() {
        SettingsSync.loadText(context, file(100, "monthCells" to "bars"))
        SettingsSync.loadText(context, file(200, "monthCells" to "tint"))
        assertEquals("tint", prefs.getString("monthCells", null))
        assertFalse(SettingsSync.pending(context))
    }

    /** A float the web writes as 1.1 must read as the same setting, or the phone would think it changed it. */
    @Test
    fun aFloatFromTheWebIsNotTakenForAChangeOnThePhone() {
        SettingsSync.loadText(context, "{\"version\":1,\"savedAt\":100,\"settings\":{\"appearance.scale\":{\"float\":1.1}}}")
        assertEquals(1.1f, prefs.getFloat("appearance.scale", 0f), 0f)
        assertFalse(SettingsSync.pending(context))
    }

    /** When Obsidian was opened on this phone is its own: another device must not think its notes are fresh. */
    @Test
    fun theTimeObsidianWasOpenedStaysOnThisPhone() {
        SettingsSync.loadText(context, file(100, "monthCells" to "bars"))
        prefs.edit().putLong(app.omnitask.ui.TaskViewModel.KEY_OBSIDIAN_OPENED, 5L).commit()
        assertFalse(SettingsSync.pending(context))
        assertFalse(SettingsSync.toJson(context).contains(app.omnitask.ui.TaskViewModel.KEY_OBSIDIAN_OPENED))
    }
}
