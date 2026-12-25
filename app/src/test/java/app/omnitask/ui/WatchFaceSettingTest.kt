package app.omnitask.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.omnitask.data.CalendarReader.Calendar
import app.omnitask.model.WatchDial
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The settings group "หน้าปัดนาฬิกา" (owner's pick ก, 2026-12-26). A picture lands in build/watch-face. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h800dp-xhdpi")
class WatchFaceSettingTest {
    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val shifts = Calendar(1, "SiRxShift", "me@x", isGoogle = true, visible = true, writable = true)
    private val mine = Calendar(2, "me@x", "me@x", isGoogle = true, visible = true, writable = true)
    private val job = Calendar(3, "Job", "me@x", isGoogle = true, visible = true, writable = false, shared = true)
    private val off = Calendar(4, "Family", "me@x", isGoogle = true, visible = true, writable = true)

    private fun clear(id: Long) = CalendarStyles.set(context, id, null)

    @After
    fun clearAll() = listOf(1L, 2L, 3L, 4L, CalendarStyles.TASKS).forEach(::clear)

    private lateinit var view: View

    private fun keep(name: String) {
        val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(picture)) }
        File("build/watch-face").mkdirs()
        File("build/watch-face/$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun row(name: String) = rule.onNode(isToggleable() and hasText(name))

    @Test
    fun eachCalendarShownInOmniHasASwitchAndTheOwnersPickStays() {
        CalendarStyles.set(context, 1, CalendarStyles.Style(0, ""))
        CalendarStyles.set(context, 3, CalendarStyles.Style(1, "", partner = true))
        val choices = CalendarChoices(listOf(shifts, mine, job, off), setOf(4L), { _, _ -> }, {})
        rule.setContent { view = LocalView.current; OmniTheme { Column(Modifier.background(C.bg).padding(12.dp)) { WatchFaceSetting(choices) } } }
        rule.waitForIdle()
        row("SiRxShift").assertIsOn()
        row("me@x").assertIsOn()
        row("Job").assertIsOff()
        row("งานที่มีเวลาใน Omni").assertIsOn()
        rule.onNode(hasText("Family")).assertDoesNotExist()
        // No calendar permission here: it must not look like a free day.
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("อ่านตารางไม่ได้ กำลังลองใหม่")).fetchSemanticsNodes().isNotEmpty() }
        keep("group")

        row("Job").performClick()
        row("me@x").performClick()
        row("งานที่มีเวลาใน Omni").performClick()
        rule.waitForIdle()
        row("Job").assertIsOn()
        row("me@x").assertIsOff()
        val kept = CalendarStyles.kept(context)
        assertEquals("still the partner's, with its colour", CalendarStyles.Style(1, "", partner = true, watch = true), kept[3L])
        assertEquals(CalendarStyles.Style(null, "", watch = false), kept[2L])
        assertTrue(!CalendarStyles.tasksOnWatch(kept))
        clear(3)
        assertNull(CalendarStyles.kept(context)[3L])
    }

    @Test
    fun theSmallDialHasWhatIsWithinTheTwelveHours() {
        val m = 60_000L
        val plan = WatchDial.Plan(0, 9, listOf(
            WatchDial.Timed("จบไปนาน", -500 * m, -300 * m), WatchDial.Timed("กำลังทำ", -300 * m, 60 * m, 0xFF112233.toInt()),
            WatchDial.Timed("งาน", 90 * m, 90 * m, task = true), WatchDial.Timed("ยาว", 500 * m, 900 * m), WatchDial.Timed("พรุ่งนี้", 1000 * m, 1100 * m),
        ))
        assertEquals(
            listOf(DialPiece(-120f, 60f, Color(0xFF112233)), DialPiece(90f, 90f, Color(0xFF1EA7EE)), DialPiece(500f, 600f, Color(WatchDial.tone(WatchDial.UNKNOWN)))),
            pieces(plan, 0),
        )
    }

    @Test
    fun twoAtTheSameTimeAreSideBySide() {
        val m = 60_000L
        val plan = WatchDial.Plan(0, 9, listOf(WatchDial.Timed("ก", 0, 120 * m), WatchDial.Timed("ข", 0, 120 * m), WatchDial.Timed("ง", 0, 120 * m), WatchDial.Timed("ค", 200 * m, 260 * m)))
        assertEquals(listOf(0, 1, null), pieces(plan, 0).map { it.lane })
    }

    @Test
    fun theSmallDialIsDrawn() {
        val now = LocalDateTime.of(2026, 12, 25, 22, 29)
        rule.setContent {
            view = LocalView.current
            SmallDial(listOf(DialPiece(-120f, 60f, CalendarStyles.PALETTE[0]), DialPiece(120f, 300f, CalendarStyles.PALETTE[2], lane = 0), DialPiece(180f, 300f, CalendarStyles.PALETTE[3], lane = 1), DialPiece(400f, 400f, Color(0xFF1EA7EE))), now)
        }
        rule.waitForIdle()
        keep("dial")
    }

    @Test
    fun theLastSendingSaysItsDayWhenNotToday() {
        val zone = ZoneId.of("Asia/Bangkok")
        val at = LocalDateTime.of(2026, 12, 26, 5, 50).atZone(zone).toInstant().toEpochMilli()
        assertEquals("ส่งถึงนาฬิกาล่าสุด 05:50", sentWords(at, LocalDateTime.of(2026, 12, 26, 9, 0), zone))
        assertEquals("ส่งถึงนาฬิกาล่าสุด 26/12 05:50", sentWords(at, LocalDateTime.of(2026, 12, 27, 9, 0), zone))
        assertEquals("ยังไม่เคยส่งถึงนาฬิกา", sentWords(null, LocalDateTime.of(2026, 12, 27, 9, 0), zone))
    }
}
