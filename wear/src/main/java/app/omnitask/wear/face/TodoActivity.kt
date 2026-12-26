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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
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
import app.omnitask.model.WatchAgenda
import app.omnitask.model.WatchTodo
import app.omnitask.model.tr
import app.omnitask.wear.Buzz
import app.omnitask.wear.Label
import app.omnitask.wear.PunchBell
import app.omnitask.wear.SubScreen
import app.omnitask.wear.W
import kotlinx.coroutines.launch

/** A screen of what the phone sent ([DialStore.agenda]), kept up with the phone, the ticks made here and the clock. A swipe to the right goes back. */
abstract class AgendaScreen : SubScreen() {
    internal var minute by mutableIntStateOf(0)
        private set

    /** As the dial: in Standby the watch keeps an app on screen, and the face should show instead. */
    private val clock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_SCREEN_OFF) minute++ else if (isOff(context)) finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PunchBell.words()
        registerReceiver(clock, IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        setContent {
            val change by DialStore.changes.collectAsState()
            val view = remember(change, minute) { DialStore.agenda(this) }
            if (view == null) Without() else Screen(view)
        }
    }

    @Composable
    internal abstract fun Screen(view: WatchAgenda.View)

    /** The phone's Omni is older than this app, or has not run since. */
    @Composable
    internal open fun Without() = Empty()

    internal fun open(row: WatchAgenda.Row) = startActivity(ItemActivity.of(this, row.item.id))

    /** Ticks [row], or takes the tick back. */
    internal fun held(row: WatchAgenda.Row) {
        Buzz.tick(this)
        DialStore.tick(this, row.todo, !row.done)
    }

    override fun onDestroy() {
        unregisterReceiver(clock)
        super.onDestroy()
    }

    @Composable
    private fun Empty() = Box(Modifier.fillMaxSize().background(Color.Black).padding(24.dp), contentAlignment = Alignment.Center) {
        Label(tr("อัปเดต Omni บนมือถือ แล้วเปิด 1 ครั้ง เพื่อส่งงานและนัดมาที่นี่", "Update Omni on the phone and open it once to send tasks and events here"), W.muted, 14)
    }
}

/**
 * Every open task, late, dated or not, and the events of the coming week (owner, 2026-12-26: "I want to see all task In
 * list not even today too"). A task held for a second is done, and held again it is taken back; the phone writes both in
 * the note. A tap opens the details.
 */
class TodoActivity : AgendaScreen() {
    @Composable
    override fun Screen(view: WatchAgenda.View) = TodoList(
        view, onWeek = { startActivity(Intent(this, WeekActivity::class.java)) }, onOpen = ::open, onHeld = ::held,
    )
}

@Composable
internal fun TodoList(view: WatchAgenda.View, onWeek: () -> Unit, onOpen: (WatchAgenda.Row) -> Unit, onHeld: (WatchAgenda.Row) -> Unit) {
    Scrolling(Modifier.padding(start = 17.dp, end = 17.dp, top = 26.dp, bottom = 55.dp)) {
        Label(tr("งานและนัด ${view.left}", "Tasks and events ${view.left}"), size = 14, weight = FontWeight.SemiBold)
        if (view.lost) Label(tr("งานที่ติ๊กเปลี่ยนไปแล้วบนมือถือ ดูรายการอีกครั้ง", "A task you ticked has changed on the phone. Look again."), W.red, 11)
        var group: WatchAgenda.Group? = null
        view.rows.forEach { row ->
            if (row.group != group) {
                group = row.group
                Head(row.group.label, if (row.group == WatchAgenda.Group.LATE) Late else W.muted)
            }
            key(row.item.id) { AgendaRow(view, row, onOpen, onHeld) }
        }
        if (view.waiting) Label(tr("รอส่งถึงมือถือ", "Waiting for the phone"), W.muted, 11, modifier = Modifier.padding(top = 8.dp))
        PillButton(tr("ดูวันอื่น", "Other days"), onWeek)
    }
}

/** A column the finger and the bezel scroll. */
@Composable
internal fun Scrolling(inside: Modifier, content: @Composable () -> Unit) {
    val scroll = rememberScrollState()
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(
        Modifier.fillMaxSize().background(Color.Black)
            .onRotaryScrollEvent { e -> scope.launch { scroll.scrollBy(e.verticalScrollPixels) }; true }
            .focusRequester(focus).focusable()
            .verticalScroll(scroll).then(inside),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

@Composable
internal fun Head(text: String, color: Color) =
    BasicText(text, Modifier.fillMaxWidth().padding(start = 10.dp, top = 8.dp, bottom = 3.dp), style = TextStyle(color = color, fontSize = 11.sp, fontWeight = FontWeight.Medium))

@Composable
internal fun PillButton(text: String, onTap: () -> Unit, modifier: Modifier = Modifier, back: Color = Blue, ink: Color = W.text) = Box(
    modifier.padding(top = 6.dp, bottom = 2.dp).clip(RoundedCornerShape(50)).background(back).clickable(onClick = onTap).heightIn(min = 40.dp).padding(horizontal = 18.dp),
    contentAlignment = Alignment.Center,
) { Label(text, ink, 13) }

/** [inDay]: the day is said above it already. */
@Composable
internal fun AgendaRow(view: WatchAgenda.View, row: WatchAgenda.Row, onOpen: (WatchAgenda.Row) -> Unit, onHeld: (WatchAgenda.Row) -> Unit, inDay: Boolean = false) {
    val color = Color(view.color(row))
    Row(
        Modifier.padding(bottom = 4.dp).fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(Raised)
            .holding(row.done, onTap = { onOpen(row) }, onHeld = if (row.item.task) ({ onHeld(row) }) else null)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) {
            if (row.item.task) Circle(row.done, color) else Box(Modifier.size(5.dp, 26.dp).clip(RoundedCornerShape(50)).background(color))
        }
        Column(Modifier.weight(1f).padding(top = 6.dp, bottom = 6.dp, end = 10.dp), verticalArrangement = Arrangement.Center) {
            BasicText(
                row.item.title,
                style = TextStyle(color = if (row.done) W.muted else W.text, fontSize = 14.sp, textDecoration = if (row.done) TextDecoration.LineThrough else null),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val small = when {
                row.refused -> tr("มือถือเขียนไม่ได้ ลองอีกครั้ง", "The phone could not write it. Try again.")
                row.done -> tr("เสร็จแล้ว กดค้างเพื่อเอาคืน", "Done. Hold to take back")
                else -> view.small(row, inDay)
            }
            if (small.isNotEmpty()) BasicText(small, style = TextStyle(color = if (row.refused) W.red else W.muted, fontSize = 11.sp))
        }
    }
}

@Composable
private fun Circle(done: Boolean, color: Color) = Box(
    Modifier.size(23.dp).clip(CircleShape).then(if (done) Modifier.background(color) else Modifier.border(2.dp, color, CircleShape)).drawBehind {
        if (!done) return@drawBehind
        val corner = Offset(size.width * .43f, size.height * .68f)
        drawLine(Tick, Offset(size.width * .27f, size.height * .52f), corner, 2.5.dp.toPx(), StrokeCap.Round)
        drawLine(Tick, corner, Offset(size.width * .74f, size.height * .34f), 2.5.dp.toPx(), StrokeCap.Round)
    },
)

/**
 * A tap opens, and only a finger held still for [WatchTodo.HOLD_MS] ticks or takes back, while a green bar fills it (owner,
 * 2026-12-26: "Holding for prevent accidentally touch"). One that scrolls or swipes does neither. Without [onHeld] it is a tap or nothing.
 */
@Composable
internal fun Modifier.holding(done: Boolean, onTap: (() -> Unit)?, onHeld: (() -> Unit)?): Modifier {
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHeld)
    var held by remember { mutableStateOf(false) }
    val full = remember { Animatable(0f) }
    LaunchedEffect(held) { if (held) full.animateTo(1f, tween(WatchTodo.HOLD_MS.toInt(), easing = LinearEasing)) else full.snapTo(0f) }
    return drawBehind { drawRect(Filling, size = Size(size.width * full.value, size.height)) }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                if (hold == null) {
                    if (liftedInPlace(down)) tap?.invoke()
                    return@awaitEachGesture
                }
                held = true
                try {
                    if (withTimeout(WatchTodo.HOLD_MS) { liftedInPlace(down) }) tap?.invoke()
                } catch (_: PointerEventTimeoutCancellationException) {
                    hold?.invoke()
                } finally {
                    held = false
                }
            }
        }
        .semantics(mergeDescendants = true) {
            tap?.let { onClick(tr("ดูรายละเอียด", "See the details")) { it(); true } }
            hold?.let { onLongClick(if (done) tr("เอาคืน", "Take back") else tr("ติ๊กเสร็จ", "Tick off")) { it(); true } }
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

internal val Raised = Color(0xFF1C1C20)
internal val Blue = Color(0xFF0F6FA3)
private val Late = Color(0xFFFF7D7D)
private val Filling = Color(0xFF2F7D4F)
private val Tick = Color(0xFF04202E)
