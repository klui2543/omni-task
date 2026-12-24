package app.omnitask.wear

import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.omnitask.model.PunchClock
import app.omnitask.model.PunchWatch
import app.omnitask.model.tr
import app.omnitask.time.*
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDateTime

/**
 * The punch clock reminder on the watch (owner's pick A, 2026-12-22): the phone's words and its two buttons, and a line
 * saying so when the phone is out of reach. [PunchService] does the ringing. Back and swipe do nothing.
 */
class PunchRingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PunchBell.words()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) { override fun handleOnBackPressed() {} })
        setContent {
            val ringing by PunchService.ringing.collectAsState()
            LaunchedEffect(ringing.isEmpty()) { if (ringing.isEmpty()) finish() }
            ringing.firstOrNull()?.let { Reminder(it) }
        }
    }

    override fun onResume() {
        super.onResume()
        PunchService.inFront = true
    }

    override fun onPause() {
        PunchService.inFront = false
        super.onPause()
    }

    @Composable
    private fun Reminder(item: PunchWatch.Item) {
        var picking by remember(item.id) { mutableStateOf(false) }
        // A length picked on the try stays on this screen, as on the phone.
        val test = item.id.startsWith("punch-test-")
        var tried by remember(item.id) { mutableStateOf<Int?>(null) }
        // Read again while up, as the phone may pick another snooze length meanwhile.
        var watch by remember(item) { mutableStateOf(PunchBell.watch(this)) }
        val minutes = tried ?: watch.snoozeMinutes
        val ask = watch.asks(item)
        var now by remember { mutableStateOf(LocalDateTime.now()) }
        var inReach by remember { mutableStateOf(true) }
        LaunchedEffect(Unit) {
            while (true) {
                now = LocalDateTime.now()
                watch = PunchBell.watch(this@PunchRingActivity)
                Wearable.getNodeClient(this@PunchRingActivity).connectedNodes
                    .addOnSuccessListener { inReach = it.isNotEmpty() }
                    .addOnFailureListener { inReach = false }
                delay(3000)
            }
        }
        if (picking) {
            Picker(
                minutes,
                onPick = { m ->
                    if (test) {
                        tried = m
                    } else {
                        PunchBell.pick(this, m)
                        PunchService.relabel()
                        watch = PunchBell.watch(this)
                    }
                    picking = false
                },
                onCancel = { picking = false },
            )
            return
        }
        Column(
            Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Label(hhmm(now.hour, now.minute), W.text, 32, FontWeight.Medium)
            Label(PunchClock.title(item.kind, ask), W.text, 14)
            val work = item.now
            if (work == null) {
                Label(PunchClock.mainLine(item.kind, item.block, now), Orange, 12)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    // A long name is cut, never the hours.
                    Label(work.name, Orange, 12, FontWeight.Medium, Modifier.weight(1f, fill = false), maxLines = 1)
                    Label(work.hours, Orange, 12, FontWeight.Medium, maxLines = 1)
                }
                // How long is left, which the hours do not say.
                if (item.kind == PunchClock.Kind.IN) Label(PunchClock.mainLine(item.kind, item.block, now), W.muted, 10)
            }
            key(item.id) { HoldButton(PunchClock.doneLabel(ask)) { send(PunchService.ACTION_DONE, item.id) } }
            if (!inReach) Label(tr("ไม่ได้เชื่อมมือถือ จะส่งให้เมื่อเชื่อม", "Phone out of reach, sent when it is back"), W.muted, 10, modifier = Modifier.padding(top = 3.dp))
            val later = PunchClock.laterLabel(ask, minutes)
            val snooze = { send(PunchService.ACTION_SNOOZE, item.id) }
            // Asked "did you punch in", the grey button says "ยังไม่ได้ทาบ" and is not held.
            if (ask) Button(later, 12, W.raised, W.text, snooze) else key(item.id) { SnoozeButton(later, onTap = { picking = true }, onHeld = snooze) }
        }
    }

    /**
     * "เลื่อน N นาที" (owner, 2026-12-24): held [PunchClock.HOLD_MS] it snoozes, with the watch quiet while held; a tap
     * picks the length. Let go between the two, nothing happens.
     */
    @Composable
    private fun SnoozeButton(text: String, onTap: () -> Unit, onHeld: () -> Unit) {
        var held by remember { mutableStateOf(false) }
        var full by remember { mutableFloatStateOf(0f) }
        val tap by rememberUpdatedState(onTap)
        LaunchedEffect(held) {
            full = 0f
            if (!held) return@LaunchedEffect
            val from = SystemClock.elapsedRealtime()
            while (full < 1f) {
                delay(16)
                full = ((SystemClock.elapsedRealtime() - from) / PunchClock.HOLD_MS.toFloat()).coerceAtMost(1f)
            }
            onHeld()
        }
        Column(
            Modifier.padding(top = 6.dp).clip(RoundedCornerShape(50)).background(W.raised)
                .drawBehind { drawRect(HeldGrey, size = Size(size.width * full, size.height)) }
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    onClick { tap(); true }
                    onLongClick { onHeld(); true }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        held = true
                        Buzz.hush(this@PunchRingActivity, true)
                        var up: PointerInputChange? = null
                        try {
                            up = waitForUpOrCancellation()
                        } finally {
                            held = false
                            if (full < 1f) Buzz.hush(this@PunchRingActivity, false)
                        }
                        if (up != null && up.uptimeMillis - down.uptimeMillis < TAP_MS) tap()
                    }
                }
                .padding(horizontal = 18.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Label(text, W.text, 12, FontWeight.Medium)
            Label(PunchClock.holdToSnoozeHint(), W.muted, 10)
        }
    }

    @Composable
    private fun Picker(current: Int, onPick: (Int) -> Unit, onCancel: () -> Unit) {
        BackHandler(onBack = onCancel)
        Column(
            Modifier.fillMaxSize().background(Color.Black),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Label(tr("เลื่อนครั้งละ", "Snooze each time"), W.text, 12)
            PunchClock.SNOOZE_PRESETS.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { m ->
                        val on = m == current
                        Button(tr("$m นาที", "$m min"), 13, if (on) Orange else W.raised, if (on) Color.Black else W.text) { onPick(m) }
                    }
                }
            }
            Button(tr("ยกเลิก", "Cancel"), 11, Color.Black, W.muted, onCancel)
        }
    }

    /**
     * The orange button (owner's pick A, 2026-12-22), as on the phone: it fills while held, with the watch quiet, and
     * counts once full ([PunchClock.HOLD_MS]); let go sooner, the watch buzzes on.
     */
    @Composable
    private fun HoldButton(text: String, onDone: () -> Unit) {
        var held by remember { mutableStateOf(false) }
        var full by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(held) {
            full = 0f
            if (!held) return@LaunchedEffect
            val from = SystemClock.elapsedRealtime()
            while (full < 1f) {
                delay(16)
                full = ((SystemClock.elapsedRealtime() - from) / PunchClock.HOLD_MS.toFloat()).coerceAtMost(1f)
            }
            onDone()
        }
        Column(
            Modifier.padding(top = 5.dp).clip(RoundedCornerShape(50)).background(OrangeDim)
                .drawBehind { drawRect(Orange, size = Size(size.width * full, size.height)) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown()
                        held = true
                        Buzz.hush(this@PunchRingActivity, true)
                        try {
                            waitForUpOrCancellation()
                        } finally {
                            held = false
                            if (full < 1f) Buzz.hush(this@PunchRingActivity, false)
                        }
                    }
                }
                .padding(horizontal = 24.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Label(text, Color.White, 14, FontWeight.Medium)
            Label(PunchClock.holdHint(), Color.White, 10)
        }
    }

    @Composable
    private fun Button(text: String, size: Int, background: Color, ink: Color, onClick: () -> Unit) {
        Label(
            text, ink, size, FontWeight.Medium,
            Modifier.padding(top = 6.dp).clip(RoundedCornerShape(50)).background(background).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 7.dp),
        )
    }

    private fun send(action: String, id: String) {
        startService(PunchService.intent(this, action, id))
    }

    private companion object {
        // The phone's punch screen's colours.
        val Orange = Color(0xFFFF8A3D)
        val OrangeDim = Color(0xFF7A4320)
        val HeldGrey = Color(0xFF55555E)

        /** A press shorter than this is a tap; longer and let go before full, it was a hold given up. */
        const val TAP_MS = 1000L
    }
}
