package app.omnitask.widget

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.compose
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.omnitask.data.FreeTimeSource
import app.omnitask.model.Appearance
import app.omnitask.model.FreeTime
import app.omnitask.model.ThemeMode
import app.omnitask.ui.C
import app.omnitask.ui.FreeTimeCards
import app.omnitask.ui.FreeTimeSample
import app.omnitask.ui.OmniTheme
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Pictures of the free time widget and panel from the real code, kept next to [WidgetShotsTest]'s to be looked at. Emulator only. */
@RunWith(AndroidJUnit4::class)
class FreeTimeShotsTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext<Application>()
    private val out get() = File(context.filesDir, "widget-shots").apply { mkdirs() }

    @After
    fun after() {
        FreeTimeWidget.sample = null
        FreeTimeWidget.sampleNow = null
        FreeTimeWidget.forgetNextChange(context)
    }

    private fun keep(name: String, bmp: Bitmap) = File(out, "free-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

    @OptIn(ExperimentalGlanceApi::class)
    private fun widget(name: String, now: String, night: Boolean, size: DpSize, read: FreeTimeSource.Read = FreeTimeSample.read()) {
        FreeTimeWidget.sample = read
        FreeTimeWidget.sampleNow = LocalDateTime.parse(now)
        val themed = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            },
        )
        val views = runBlocking { FreeTimeWidget().compose(themed, size = size, state = mutablePreferencesOf()) }
        val density = themed.resources.displayMetrics.density
        val w = (size.width.value * density).toInt()
        val h = (size.height.value * density).toInt()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val parent = FrameLayout(themed)
            parent.addView(views.apply(themed, parent), FrameLayout.LayoutParams(w, h))
            repeat(2) {
                parent.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
                parent.layout(0, 0, w, h)
            }
            keep(name, Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).apply { drawColor(if (night) 0xFF2B3A55.toInt() else 0xFFD9D4CC.toInt()); parent.draw(this) } })
        }
    }

    /** The sample with entries of the partner's that wait for an answer. */
    private fun asking() = FreeTimeSample.read().let { r ->
        val names = mapOf("2026-12-24" to "Ambu กินเลี้ยง", "2027-01-13" to "ปีใหม่ฝ่าย", "2027-01-20" to "ตีแบดพี่ๆ")
        r.copy(days = r.days.map { d -> names[d.date.toString()]?.let { d.copy(both = emptyList(), theirs = listOf(FreeTime.Theirs(it, null, asked = true))) } ?: d })
    }

    @Test
    fun drawTheWidget() {
        val medium = DpSize(336.dp, 160.dp)
        widget("widget-now-dark", "2026-12-22T17:00", true, medium)
        widget("widget-now-light", "2026-12-22T17:00", false, medium)
        widget("widget-work-dark", "2026-12-23T12:00", true, medium)
        widget("widget-nap-dark", "2026-12-26T10:00", true, medium)
        widget("widget-small-dark", "2026-12-22T17:00", true, DpSize(158.dp, 158.dp))
        widget("widget-small-work-dark", "2026-12-23T12:00", true, DpSize(158.dp, 158.dp))
        widget("widget-large-dark", "2026-12-26T09:00", true, DpSize(336.dp, 340.dp))
        val owners = DpSize(325.dp, 350.dp)
        widget("widget-owner-busy-dark", "2026-12-23T15:13", true, owners)
        widget("widget-owner-evening-dark", "2026-12-22T17:00", true, owners)
        widget("widget-owner-ask-dark", "2026-12-23T15:13", true, owners, asking())
        widget("widget-owner-night-dark", "2026-12-22T23:30", true, owners)
        widget("widget-unread-dark", "2026-12-22T17:00", true, medium, FreeTimeSource.Read.NoCalendar)
    }

    @Test
    fun drawThePanel() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val before = Appearance.themeMode
        val open = mutableStateOf(false)
        val read = mutableStateOf(FreeTimeSample.read())
        try {
            Appearance.setThemeMode(app, ThemeMode.DARK)
            rule.setContent {
                OmniTheme {
                    Box(Modifier.size(360.dp, 760.dp).background(C.bg).testTag("page")) {
                        FreeTimeCards(read.value, FreeTimeSample.now, open.value, { open.value = it }, asksOpen = true)
                    }
                }
            }
            fun shot(name: String) { rule.waitForIdle(); keep("panel-$name", rule.onNodeWithTag("page").captureToImage().asAndroidBitmap()) }
            shot("strip-dark")
            rule.runOnIdle { open.value = true }
            shot("day-dark")
            rule.runOnIdle { read.value = asking() }
            shot("asks-dark")
            rule.runOnIdle { read.value = FreeTimeSample.read() }
            rule.onNodeWithText("สัปดาห์").performClick()
            shot("week-dark")
            rule.onNodeWithText("เดือน").performClick()
            shot("month-dark")
            rule.runOnIdle { Appearance.setThemeMode(app, ThemeMode.LIGHT) }
            shot("month-light")
            rule.onNodeWithText("สัปดาห์").performClick()
            shot("week-light")
        } finally {
            Appearance.setThemeMode(app, before)
        }
    }
}
