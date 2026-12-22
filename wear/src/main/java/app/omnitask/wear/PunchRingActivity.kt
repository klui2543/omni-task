package app.omnitask.wear

import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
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

    @Composable
    private fun Reminder(item: PunchWatch.Item) {
        val watch = remember(item) { PunchBell.watch(this) }
        val ask = watch.asks(item)
        var now by remember { mutableStateOf(LocalDateTime.now()) }
        var inReach by remember { mutableStateOf(true) }
        LaunchedEffect(Unit) {
            while (true) {
                now = LocalDateTime.now()
                Wearable.getNodeClient(this@PunchRingActivity).connectedNodes
                    .addOnSuccessListener { inReach = it.isNotEmpty() }
                    .addOnFailureListener { inReach = false }
                delay(3000)
            }
        }
        Column(
            Modifier.fillMaxSize().background(Color.Black).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Label(hhmm(now.hour, now.minute), W.text, 32, FontWeight.Medium)
            Label(PunchClock.title(item.kind, ask), W.text, 14)
            Label(PunchClock.mainLine(item.kind, item.block, now), Orange, 12)
            key(item.id) { HoldButton(PunchClock.doneLabel(ask)) { send(PunchService.ACTION_DONE, item.id) } }
            if (!inReach) Label(tr("ไม่ได้เชื่อมมือถือ จะส่งให้เมื่อเชื่อม", "Phone out of reach, sent when it is back"), W.muted, 10, modifier = Modifier.padding(top = 3.dp))
            Button(PunchClock.laterLabel(ask, watch.plan.snoozeMinutes), 12, W.raised, W.text) { send(PunchService.ACTION_SNOOZE, item.id) }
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
    }
}
