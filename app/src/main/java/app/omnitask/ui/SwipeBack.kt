package app.omnitask.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.dp
import app.omnitask.model.tr
import kotlinx.coroutines.launch

/** How far a leftward drag must go before the page leaves for the calendar; the calendar's own swipe uses 64dp too. */
private val BACK_TURN = 64.dp

/** A quick flick to the left this fast (px a second) leaves too, however short. */
private const val BACK_FLING = 1200f

/**
 * The secretary page, which a drag to the left anywhere takes back to the calendar (owner, 2026-12-21: "เลื่อนตามนิ้ว
 * แล้วไถออก"). The page follows the finger with the word "ปฏิทิน" behind it, the way the calendar shows "เลขา" on the
 * way in; let go past [BACK_TURN] (or flick) and it slides off before [onBack], otherwise it springs back. The drag is
 * read on the still outer box, so moving the page does not change what the finger reads. A row that scrolls sideways,
 * a text field or a list takes its drag first and the page never sees it. A drag to the right does nothing.
 */
@Composable
fun SwipeBackPage(onBack: () -> Unit, content: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val off = remember { Animatable(0f) }
    Box(
        Modifier.fillMaxSize().pointerInput(Unit) {
            val vt = VelocityTracker()
            fun settle() {
                val v = vt.calculateVelocity().x
                scope.launch {
                    if (off.value < -BACK_TURN.toPx() || (off.value < 0f && v < -BACK_FLING)) {
                        off.animateTo(-size.width.toFloat(), tween(180))
                        onBack()
                    } else off.animateTo(0f, tween(180))
                }
            }
            detectHorizontalDragGestures(
                onDragStart = { vt.resetTracking() },
                onDragEnd = { settle() },
                onDragCancel = { vt.resetTracking(); settle() },
            ) { change, d ->
                vt.addPosition(change.uptimeMillis, change.position)
                scope.launch { off.snapTo((off.value + d).coerceAtMost(0f)) }
            }
        },
    ) {
        if (off.value < 0f) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(tr("ปฏิทิน", "Calendar"), color = C.muted, fontSize = TS.body)
            }
        }
        Box(Modifier.fillMaxSize().graphicsLayer { translationX = off.value }.background(C.bg)) { content() }
    }
}
