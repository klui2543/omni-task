package app.omnitask.ui

import android.app.Application
import android.content.Context
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.omnitask.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The frames and emoji page from the tray's pencil, then back (owner's clip, 2026-12-22: after Close the calendar
 * was gone and only the header stayed). Opens the page, moves a month, closes it, and waits for the calendar's own
 * switch (7 days) to be on screen again. It prints how long that took, and fails if it never came.
 */
@RunWith(AndroidJUnit4::class)
class MonthPageCloseTest {

    @get:Rule
    val compose = createEmptyComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext<Application>()

    private fun either(a: String, b: String) = hasContentDescription(a) or hasContentDescription(b)
    private fun text(a: String, b: String) = hasText(a) or hasText(b)

    private fun waitUntil(what: String, ms: Long, ok: () -> Boolean): Long {
        val t0 = System.currentTimeMillis()
        while (System.currentTimeMillis() - t0 < ms) {
            if (ok()) return System.currentTimeMillis() - t0
            Thread.sleep(100)
        }
        error("gave up after ${ms}ms waiting for $what")
    }

    @Test
    fun theCalendarComesBackAfterThePageCloses() {
        context.getSharedPreferences("omnitask", Context.MODE_PRIVATE).edit()
            .putString("vault", "content://com.android.externalstorage.documents/tree/primary%3AVault").commit()
        NewLook.set(context, true)
        SlimMode.set(context, true)
        ActivityScenario.launch(MainActivity::class.java).use {
            val calendarSwitch = text("7 วัน", "7 days")
            val tools = either("เครื่องมือ", "Tools")
            val pencil = either("ใส่กรอบและ Emoji", "Frames and emoji")
            val close = text("ปิด", "Close")
            val next = either("เดือนถัดไป", "Next month")
            val shown = { compose.onAllNodes(calendarSwitch).fetchSemanticsNodes().isNotEmpty() }
            println("MONTHTEST calendar first shown after ${waitUntil("the calendar", 20_000, shown)} ms")

            repeat(3) { round ->
                compose.onAllNodes(tools).onFirst().performClick()
                waitUntil("the pencil", 5_000) { compose.onAllNodes(pencil).fetchSemanticsNodes().isNotEmpty() }
                compose.onAllNodes(pencil).onFirst().performClick()
                println("MONTHTEST round $round page opened after ${waitUntil("the page", 5_000) { compose.onAllNodes(close).fetchSemanticsNodes().isNotEmpty() }} ms")
                compose.onAllNodes(next).onFirst().performClick()
                compose.waitForIdle()
                compose.onAllNodes(close).onFirst().performClick()
                println("MONTHTEST round $round calendar back after ${waitUntil("the calendar after Close", 15_000, shown)} ms")
            }
        }
    }
}
