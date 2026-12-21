package app.omnitask.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Owner, 2026-12-02: the ⋯ ball moves like a chat bubble, anywhere (way ข), and remembers its last place. */
class TrayPlaceTest {
    private val w = 1000f
    private val h = 2000f
    private val ball = 150f

    @Test fun startsAtTheBottomRight() {
        assertEquals(TrayPlace.Spot(800f, 1650f), TrayPlace.default(w, h, ball, end = 50f, bottom = 200f))
    }

    @Test fun neverLeavesTheScreen() {
        assertEquals(TrayPlace.Spot(20f, 20f), TrayPlace.clamp(TrayPlace.Spot(-300f, -5f), w, h, ball, 20f))
        assertEquals(TrayPlace.Spot(830f, 1830f), TrayPlace.clamp(TrayPlace.Spot(5000f, 9000f), w, h, ball, 20f))
        // Dropped in the middle, it stays in the middle (no snapping to an edge).
        assertEquals(TrayPlace.Spot(400f, 900f), TrayPlace.clamp(TrayPlace.Spot(400f, 900f), w, h, ball, 20f))
    }

    @Test fun rememberedPlaceSurvivesAWiderScreen() {
        val share = TrayPlace.toShare(TrayPlace.Spot(425f, 925f), w, h, ball)
        assertEquals(TrayPlace.Spot(0.5f, 0.5f), share)
        // Unfolded to twice the width, it is still in the middle.
        assertEquals(TrayPlace.Spot(925f, 925f), TrayPlace.fromShare(share, 2000f, h, ball, 20f))
    }

    @Test fun trayOpensTowardTheRoom() {
        assertTrue(TrayPlace.trayToLeft(TrayPlace.Spot(800f, 0f), w, ball))
        assertFalse(TrayPlace.trayToLeft(TrayPlace.Spot(30f, 0f), w, ball))
    }
}
