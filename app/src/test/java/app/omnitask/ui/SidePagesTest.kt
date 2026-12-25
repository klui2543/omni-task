package app.omnitask.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The slide between Tasks and the secretary (owner, 2026-12-23): two real pages under one finger, both ways. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SidePagesTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private var secretary by mutableStateOf(false)
    private var shownWhileHidden = true
    private var page = 0
    private val ends = mutableListOf<String>()

    private fun show(toSecretary: Boolean = true) {
        rule.setContent {
            SidePages(
                secretary, toSecretary, ready = true, day = 1, onStart = { ends += "start" }, onStay = { ends += "stay" }, onTurn = { ends += "turn"; secretary = it },
                tasksPage = {
                    val pager = rememberPagerState { 3 }
                    val slide = LocalSideSlide.current
                    page = pager.settledPage
                    HorizontalPager(pager, Modifier.fillMaxSize().then(if (slide != null) Modifier.nestedScroll(remember(slide) { SlideFromPager(pager, slide) }) else Modifier)) {
                        Box(Modifier.fillMaxSize().testTag("view$it")) { Text("view $it") }
                    }
                },
                secretaryPage = {
                    if (!secretary) shownWhileHidden = LocalPageShown.current
                    Box(Modifier.fillMaxSize().testTag("secretary")) { Text("chat") }
                },
            )
        }
    }

    private fun there(tag: String) = rule.onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
    private fun left(tag: String) = rule.onNodeWithTag(tag).getUnclippedBoundsInRoot().left
    private fun wide() = rule.onRoot().getUnclippedBoundsInRoot().right

    /** Puts a finger down and moves it by [dp] in small steps, without letting go. */
    private fun drag(dp: Float) = rule.onRoot().performTouchInput {
        down(if (dp > 0) Offset(width * 0.2f, centerY) else Offset(width * 0.8f, centerY))
        repeat(10) { moveBy(Offset(dp.dp.toPx() / 10, 0f), 30) }
        advanceEventTime(200)
    }

    private fun letGo() { rule.onRoot().performTouchInput { up() }; rule.waitForIdle() }

    @Test fun bothPagesMoveTogetherAndTurn() {
        show()
        drag(150f)
        // The two pages touch: no empty stretch between them.
        assertEquals((left("view0") - wide()).value, left("secretary").value, 1f)
        assertTrue("moved ${left("view0")}", left("view0") > 100.dp)
        letGo()
        assertTrue(secretary)
        assertEquals(0f, left("secretary").value, 0.5f)
        assertFalse(there("view0"))
        drag(-150f)
        assertEquals((left("secretary") + wide()).value, left("view0").value, 1f)
        assertTrue(left("secretary") < (-100).dp)
        letGo()
        assertFalse(secretary)
        assertEquals(0f, left("view0").value, 0.5f)
    }

    @Test fun aShortDragSpringsBack() {
        show()
        drag(60f)
        assertTrue(left("view0") > 5.dp)
        letGo()
        assertFalse(secretary)
        assertEquals(0f, left("view0").value, 0.5f)
        assertEquals(listOf("start", "stay"), ends)
    }

    /** A tap at any moment of the ending, also while a hard flick holds the pages at the end, leaves one page in its place. */
    @Test fun aTapWhileSettlingStillEnds() {
        show()
        for (wait in listOf(0L, 32L, 80L, 120L, 160L, 200L, 240L, 300L)) for (hard in listOf(true, false)) {
            rule.runOnIdle { secretary = false }
            rule.waitForIdle()
            ends.clear()
            rule.mainClock.autoAdvance = false
            rule.onRoot().performTouchInput {
                down(Offset(width * 0.1f, centerY))
                repeat(8) { moveBy(Offset(30.dp.toPx(), 0f), 10) }
                if (!hard) repeat(6) { moveBy(Offset(-30.dp.toPx(), 0f), 10) }
                up()
            }
            rule.mainClock.advanceTimeBy(wait)
            rule.onRoot().performTouchInput { down(Offset(width * 0.5f, centerY)); advanceEventTime(60); up() }
            rule.mainClock.autoAdvance = true
            rule.waitForIdle()
            val at = "tap after $wait ms, hard $hard: $ends"
            assertEquals(at, 2, ends.size)
            assertEquals(at, secretary, ends.last() == "turn")
            assertEquals(at, 0f, left(if (secretary) "secretary" else "view0").value, 0.5f)
        }
    }

    /** The system's back gesture or a screenshot takes the touch away in the middle of a fast drag. */
    @Test fun aTouchTakenAwayNeverTurns() {
        show()
        rule.onRoot().performTouchInput {
            down(Offset(width * 0.2f, centerY))
            repeat(6) { moveBy(Offset(20.dp.toPx(), 0f), 10) }
            cancel()
        }
        rule.waitForIdle()
        assertFalse(secretary)
        assertEquals(listOf("start", "stay"), ends)
        assertEquals(0f, left("view0").value, 0.5f)
    }

    @Test fun aDragBackUnderTheSameFingerStays() {
        show()
        drag(150f)
        rule.onRoot().performTouchInput { repeat(10) { moveBy(Offset(-18.dp.toPx(), 0f), 30) }; advanceEventTime(200) }
        letGo()
        assertFalse(secretary)
        // The pager did not turn to the list with what was left of the drag.
        assertEquals(0, page)
    }

    @Test fun aQuickFlickTurns() {
        show()
        rule.onRoot().performTouchInput {
            down(Offset(width * 0.3f, centerY))
            repeat(4) { moveBy(Offset(13.dp.toPx(), 0f), 10) }
            up()
        }
        rule.waitForIdle()
        assertTrue(secretary)
    }

    @Test fun theOtherViewsStillTurnAndTheOldLookHasNoWayIn() {
        show(toSecretary = false)
        drag(150f); letGo()
        assertFalse(secretary)
        drag(-200f); letGo()
        assertEquals(1, page)
        assertFalse(secretary)
    }

    @Test fun fromTheListTheDragGoesToTheCalendarFirst() {
        show()
        drag(-200f); letGo()
        assertEquals(1, page)
        drag(200f); letGo()
        assertEquals(0, page)
        assertFalse(secretary)
    }

    @Test fun thePageBesideIsReadyButOutOfSight() {
        show()
        rule.mainClock.advanceTimeBy(WARM_MS + 100)
        rule.waitForIdle()
        assertFalse(shownWhileHidden)
        assertFalse(there("secretary"))
    }
}
