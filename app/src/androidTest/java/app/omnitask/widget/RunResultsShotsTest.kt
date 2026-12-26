package app.omnitask.widget

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.omnitask.data.RunResults
import app.omnitask.model.Appearance
import app.omnitask.model.ThemeMode
import app.omnitask.ui.C
import app.omnitask.ui.OmniTheme
import app.omnitask.ui.RunResultsCards
import app.omnitask.ui.RunResultsSample
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The running results of the secretary's page, tapped through as the owner would, with pictures kept to be looked at. Emulator only. */
@RunWith(AndroidJUnit4::class)
class RunResultsShotsTest {

    @get:Rule
    val rule = createComposeRule()

    private val out get() = File(ApplicationProvider.getApplicationContext<Application>().filesDir, "widget-shots").apply { mkdirs() }
    private val read = mutableStateOf<RunResults.Read?>(RunResultsSample.read())
    private val open = mutableStateOf(false)
    private var turnedOn = false

    private fun shot(name: String) {
        rule.waitForIdle()
        File(out, "run-$name.png").outputStream().use { rule.onNodeWithTag("page").captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun page(test: (Context) -> Unit) {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val before = Appearance.themeMode
        try {
            Appearance.setThemeMode(app, ThemeMode.DARK)
            rule.setContent {
                OmniTheme {
                    Box(Modifier.size(360.dp, 760.dp).background(C.bg).testTag("page")) {
                        RunResultsCards(read.value, RunResultsSample.today, open.value, { open.value = it }, onTurnOn = { turnedOn = true })
                    }
                }
            }
            test(app)
        } finally {
            Appearance.setThemeMode(app, before)
        }
    }

    @Test
    fun theStripOpensAndEveryTopicShows() = page { app ->
        rule.onNodeWithText("▲ ดีขึ้น").assertIsDisplayed()
        rule.onNodeWithText("สัปดาห์นี้ 8 จากแผน 18 กม.").assertIsDisplayed()
        shot("strip-dark")
        rule.onNodeWithText("ดูเพิ่ม").performClick()
        rule.onNodeWithText("พับ").assertIsDisplayed()
        shot("pace-dark")
        rule.onNodeWithText("ระยะ").performScrollTo().performClick()
        rule.onNodeWithText("แผน 18 กม.").assertExists()
        // The first bar, a week before the plan began.
        rule.onNode(hasContentDescription("15 พ.ย. 15 กม.", substring = true)).performScrollTo().performTouchInput { click(centerLeft.copy(x = width / 12f)) }
        rule.onNodeWithText("สัปดาห์ 15 พ.ย.").assertExists()
        shot("distance-dark")
        rule.onNodeWithText("ชีพจรพัก").performScrollTo().performClick()
        rule.onNodeWithText("ไม่มีข้อมูล").assertExists()
        shot("resting-dark")
        rule.onAllNodesWithText("น้ำหนัก")[0].performScrollTo().performClick()
        rule.onNodeWithText("74.4 กก.").assertExists()
        rule.onNodeWithText("ระยะซ้อม").performScrollTo().performClick()
        rule.onNode(hasContentDescription("ระยะซ้อม เทียบกับความเร็ว", substring = true)).performScrollTo()
        shot("training-dark")
        rule.runOnIdle { Appearance.setThemeMode(app, ThemeMode.LIGHT) }
        shot("training-light")
    }

    @Test
    fun theOtherStatesSayWhatTheyAre() = page { _ ->
        rule.runOnIdle { read.value = RunResultsSample.worse() }
        rule.onNodeWithText("▼ แย่ลง").assertIsDisplayed()
        rule.runOnIdle { open.value = true }
        shot("worse-dark")
        rule.runOnIdle { read.value = RunResultsSample.new() }
        rule.onNodeWithText("ข้อมูลไม่พอ").assertIsDisplayed()
        shot("new-dark")
        rule.runOnIdle { read.value = RunResultsSample.empty() }
        rule.onNodeWithText("อ่านโน้ตของเดือน", substring = true).assertIsDisplayed()
        shot("empty-dark")
        rule.runOnIdle { read.value = RunResults.Read.Off }
        shot("off-dark")
        rule.onNodeWithText("เปิดบันทึกการวิ่งจากนาฬิกา").performClick()
        rule.runOnIdle { assertTrue(turnedOn) }
    }

    @Test
    fun theSendSheetHasTheData() = page { _ ->
        rule.runOnIdle { open.value = true }
        rule.onNodeWithText("ส่งข้อมูลให้ AI").performClick()
        rule.onNodeWithText("ส่งให้ Claude").assertExists()
        rule.onNodeWithText("2026-12-21 05:30", substring = true).assertExists()
        rule.onNodeWithText("2026-11-16", substring = true).assertDoesNotExist()
        rule.onNodeWithText("ทั้งหมด").performClick()
        rule.onNodeWithText("2026-11-16", substring = true).assertExists()
    }
}
