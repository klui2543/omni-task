package app.omnitask.wear.face

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventTimeoutCancellationException
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.omnitask.model.WatchTodo
import app.omnitask.model.tr
import app.omnitask.wear.Buzz
import app.omnitask.wear.Label
import app.omnitask.wear.PunchBell
import app.omnitask.wear.SubScreen
import app.omnitask.wear.W
import kotlinx.coroutines.launch

/**
 * Today's tasks without a time, the overdue ones on top (owner's pick ก, 2026-12-26). A row held for a second is done, a tap
 * on one done takes it back, and the phone writes both in the note. A swipe to the right goes back.
 */
class TodoActivity : SubScreen() {
    /** As the dial: in Standby the watch keeps an app on screen, and the face should show instead. */
    private val dark = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PunchBell.words()
        registerReceiver(dark, IntentFilter(Intent.ACTION_SCREEN_OFF))
        setContent {
            val change by DialStore.changes.collectAsState()
            val rows = remember(change) { DialStore.todos(this) }
            TodoList(rows, lost = remember(change) { DialStore.lostTick(this) }) { row, done ->
                Buzz.tick(this)
                DialStore.tick(this, row, done)
            }
        }
    }

    override fun onDestroy() {
        unregisterReceiver(dark)
        super.onDestroy()
    }
}

@Composable
internal fun TodoList(rows: List<WatchTodo.Row>, lost: Boolean = false, onTick: (WatchTodo.Row, Boolean) -> Unit) {
    val focus = remember { FocusRequester() }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(
        Modifier.fillMaxSize().background(Color.Black)
            .onRotaryScrollEvent { e -> scope.launch { scroll.scrollBy(e.verticalScrollPixels) }; true }
            .focusRequester(focus).focusable()
            .verticalScroll(scroll).padding(start = 22.dp, end = 22.dp, top = 26.dp, bottom = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val left = rows.count { !it.done }
        Label(if (left > 0) tr("งานวันนี้ $left", "Today's tasks $left") else tr("งานวันนี้เสร็จหมดแล้ว", "All done for today"), size = 14, weight = FontWeight.Medium)
        if (left > 0) Label(tr("กดค้างเพื่อติ๊กเสร็จ", "Hold to tick off"), W.muted, 11)
        if (lost) Label(tr("งานที่ติ๊กเปลี่ยนไปแล้วบนมือถือ ดูรายการอีกครั้ง", "A task you ticked has changed on the phone. Look again."), W.red, 11)
        rows.forEach { row -> key(row.id) { TodoRow(row) { onTick(row, it) } } }
        if (rows.any { it.waiting }) Label(tr("รอส่งถึงมือถือ", "Waiting for the phone"), W.muted, 11, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun TodoRow(row: WatchTodo.Row, onTick: (Boolean) -> Unit) {
    val now by rememberUpdatedState(row)
    val tick by rememberUpdatedState(onTick)
    var held by remember { mutableStateOf(false) }
    val full = remember { Animatable(0f) }
    LaunchedEffect(held) { if (held) full.animateTo(1f, tween(WatchTodo.HOLD_MS.toInt(), easing = LinearEasing)) else full.snapTo(0f) }
    Column(
        Modifier.padding(top = 6.dp).fillMaxWidth().alpha(if (row.done) .55f else 1f).clip(RoundedCornerShape(16.dp)).background(Raised)
            .drawBehind { drawRect(Filling, size = Size(size.width * full.value, size.height)) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val done = now.done
                    if (done) {
                        if (liftedInPlace(down)) tick(false)
                        return@awaitEachGesture
                    }
                    held = true
                    try {
                        withTimeout(WatchTodo.HOLD_MS) { liftedInPlace(down) }
                    } catch (_: PointerEventTimeoutCancellationException) {
                        tick(true)
                    } finally {
                        held = false
                    }
                }
            }
            .semantics(mergeDescendants = true) {
                if (row.done) onClick(tr("เอาคืน", "Take back")) { tick(false); true } else onLongClick(tr("ติ๊กเสร็จ", "Tick off")) { tick(true); true }
            }
            .padding(horizontal = 14.dp, vertical = 9.dp),
    ) {
        BasicText(
            row.title,
            style = TextStyle(color = W.text, fontSize = 13.sp, textDecoration = if (row.done) TextDecoration.LineThrough else null),
            maxLines = 3, overflow = TextOverflow.Ellipsis,
        )
        val (note, color) = when {
            row.refused -> tr("มือถือเขียนไม่ได้ ลองอีกครั้ง", "The phone could not write it. Try again.") to W.red
            row.done -> tr("เสร็จแล้ว แตะเพื่อเอาคืน", "Done. Tap to take back") to W.muted
            row.late > 0 -> tr("เลย ${row.late} วัน", if (row.late == 1) "1 day late" else "${row.late} days late") to W.muted
            else -> tr("วันนี้", "Today") to W.muted
        }
        BasicText(note, style = TextStyle(color = color, fontSize = 11.sp))
    }
}

/** Waits for the finger to lift. False once it scrolls, or goes any way further than a resting finger does, as in a swipe back. */
private suspend fun AwaitPointerEventScope.liftedInPlace(down: PointerInputChange): Boolean {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return false
        if (change.isConsumed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) return false
        if (!change.pressed) return true
    }
}

private val Raised = Color(0xFF1C1C20)
private val Filling = Color(0xFF3D4A1C)
