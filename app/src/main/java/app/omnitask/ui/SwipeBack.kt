package app.omnitask.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/** How far a leftward drag must go before the secretary hands back to the calendar; the calendar's own swipe uses 64dp too. */
private val BACK_TURN = 64.dp

/**
 * A drag to the left anywhere on the page calls [onBack] (owner, 2026-12-21: swiping back from the secretary returns to
 * the calendar, the way a swipe right from the calendar opened it). It sits behind the page's own gestures: a row that
 * scrolls sideways, a text field or a list takes the drag first and the page never sees it. A drag to the right does nothing.
 */
fun Modifier.swipeBack(onBack: () -> Unit): Modifier = pointerInput(Unit) {
    var dx = 0f
    detectHorizontalDragGestures(
        onDragStart = { dx = 0f },
        onDragCancel = { dx = 0f },
        onDragEnd = { if (dx < -BACK_TURN.toPx()) onBack(); dx = 0f },
    ) { _, d -> dx += d }
}
