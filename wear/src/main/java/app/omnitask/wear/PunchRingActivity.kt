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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isOutOfBounds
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
import kotlinx.datetime.LocalDate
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
            val off = stopped
            LaunchedEffect(ringing.isEmpty(), off == null) { if (ringing.isEmpty() && off == null) finish() }
            val first = ringing.firstOrNull()
            // Another reminder than the one stopped takes the screen.
            if (off != null && (first == null || first.id == off.id)) Stopped(off) else first?.let { Reminder(it) }
        }
    }

    /** The reminder "วันนี้หยุด" was just held on, while the screen says so and offers the undo. */
    private var stopped by mutableStateOf<PunchWatch.Item?>(null)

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
            // Scrolls on a small watch, where the name takes two lines and the buttons still have to be reached.
            Modifier.fillMaxSize().background(Color.Black).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The layout is the owner's pick B, 2026-12-26: room for a long name, one big button, two small ones.
            Label("${PunchClock.title(item.kind, ask)} ${hhmm(now.hour, now.minute)}", W.muted, 12)
            val work = item.now
            if (work == null) {
                Label(PunchClock.mainLine(item.kind, item.block, now), Orange, 12)
            } else {
                // Without its hours, so that a long name can be read (owner, 2026-12-26).
                Label(work.name, Orange, 15, FontWeight.Medium, maxLines = 2)
                // When it starts and how long is left.
                if (item.kind == PunchClock.Kind.IN) Label(PunchClock.mainLine(item.kind, item.block, now), W.muted, 10)
            }
            key(item.id) { HoldButton(PunchClock.doneLabel(ask)) { send(PunchService.ACTION_DONE, item.id) } }
            if (!inReach) Label(tr("ไม่ได้เชื่อมมือถือ จะส่งให้เมื่อเชื่อม", "Phone out of reach, sent when it is back"), W.muted, 10, modifier = Modifier.padding(top = 3.dp))
            val later = if (ask) PunchClock.laterLabel(true, minutes) else tr("เลื่อน $minutes น.", "Snooze $minutes m")
            val snooze = { send(PunchService.ACTION_SNOOZE, item.id) }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // Held like every button here (owner, 2026-12-26). Asked "did you punch in", it says "ยังไม่ได้ทาบ" and a tap does nothing.
                key(item.id) {
                    if (ask) SnoozeButton(later, onTap = {}, onHeld = snooze)
                    else SnoozeButton(later, onTap = { picking = true }, onHeld = snooze)
                }
                // On a round that has the day job.
                if (item.block.hasJob) key(item.id) { OffButton { dayOff(item) } }
            }
            Label(tr("ทุกปุ่มกดค้าง 3 วิ", "Hold every button 3 s"), W.muted, 9, modifier = Modifier.padding(top = 4.dp))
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
            Modifier.clip(RoundedCornerShape(50)).background(W.raised)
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
                            up = waitForHeldUp()
                        } finally {
                            held = false
                            if (full < 1f) Buzz.hush(this@PunchRingActivity, false)
                        }
                        if (up != null && up.uptimeMillis - down.uptimeMillis < TAP_MS) tap()
                    }
                }
                .padding(horizontal = 10.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Label(text, W.text, 11, FontWeight.Medium)
        }
    }

    @Composable
    private fun Picker(current: Int, onPick: (Int) -> Unit, onCancel: () -> Unit) {
        BackHandler(onBack = onCancel)
        Column(
            Modifier.fillMaxSize().swipeBack(onCancel).background(Color.Black),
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
            Modifier.padding(top = 10.dp).width(160.dp).clip(RoundedCornerShape(50)).background(OrangeDim)
                .drawBehind { drawRect(Orange, size = Size(size.width * full, size.height)) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown()
                        held = true
                        Buzz.hush(this@PunchRingActivity, true)
                        try {
                            waitForHeldUp()
                        } finally {
                            held = false
                            if (full < 1f) Buzz.hush(this@PunchRingActivity, false)
                        }
                    }
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Label(text, Color.White, 15, FontWeight.Medium)
        }
    }

    private fun dayOff(item: PunchWatch.Item) {
        val now = LocalDateTime.now()
        val day = offDay(item, now) ?: return
        stopped = item
        heldDay = day
        held = PunchBell.watch(this).plan.items.filter { it.block == item.block }
        Buzz.tick(this)
        // A try keeps nothing: it only ends, here and on the phone.
        if (item.id.startsWith("punch-test-")) return send(PunchService.ACTION_DONE, item.id)
        PunchBell.dayOff(this, PunchWatch.DayOff(day, true, now, item.id))
        PunchService.recheck()
        // Another reminder still ringing goes on: the hold had quieted the watch.
        Buzz.hush(this, false)
    }

    /** The alarms of the round as they were when "วันนี้หยุด" was held, for the undo. */
    private var held = emptyList<PunchWatch.Item>()

    /** The day held, which the undo takes back even after midnight. */
    private var heldDay: LocalDate? = null

    private fun offDay(item: PunchWatch.Item, now: LocalDateTime) = PunchClock.offDay(
        item.block, now,
        // The job's own pieces, where the phone named them.
        item.work.filter { it.isJob }.map { it.start.date },
    )

    /** "วันนี้หยุด": filling grey while held, with the watch quiet, as [HoldButton] counts. */
    @Composable
    private fun OffButton(onDone: () -> Unit) {
        var held by remember { mutableStateOf(false) }
        var full by remember { mutableFloatStateOf(0f) }
        val done by rememberUpdatedState(onDone)
        LaunchedEffect(held) {
            full = 0f
            if (!held) return@LaunchedEffect
            val from = SystemClock.elapsedRealtime()
            while (full < 1f) {
                delay(16)
                full = ((SystemClock.elapsedRealtime() - from) / PunchClock.HOLD_MS.toFloat()).coerceAtMost(1f)
            }
            done()
        }
        Box(
            Modifier.clip(RoundedCornerShape(50)).background(W.raised)
                .drawBehind { drawRect(HeldGrey, size = Size(size.width * full, size.height)) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown()
                        held = true
                        Buzz.hush(this@PunchRingActivity, true)
                        try {
                            waitForHeldUp()
                        } finally {
                            held = false
                            if (full < 1f) Buzz.hush(this@PunchRingActivity, false)
                        }
                    }
                }
                .padding(horizontal = 10.dp, vertical = 7.dp),
        ) { Label(tr("วันนี้หยุด", "Day off"), W.muted, 11, FontWeight.Medium) }
    }

    /** After "วันนี้หยุด": says so, with the undo. It leaves by itself after half a minute, and on back. */
    @Composable
    private fun Stopped(item: PunchWatch.Item) {
        BackHandler { stopped = null }
        LaunchedEffect(item.id) {
            delay(30_000)
            stopped = null
        }
        Column(
            Modifier.fillMaxSize().swipeBack { stopped = null }.background(Color.Black).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Label(PunchClock.offDone(), W.text, 14, FontWeight.Medium)
            if (item.shiftStays) Label(PunchClock.offShiftStays(), W.muted, 10)
            Button(PunchClock.offUndo(), 11, W.raised, W.text) {
                val now = LocalDateTime.now()
                val day = heldDay
                if (day != null && !item.id.startsWith("punch-test-")) PunchBell.dayOff(this@PunchRingActivity, PunchWatch.DayOff(day, false, now, item.id), held)
                stopped = null
            }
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

/**
 * The finger lifting from a held button, or null once it leaves the button. Its movement is taken here, so that a
 * finger drifting during a hold does not scroll the screen and end the hold.
 */
private suspend fun AwaitPointerEventScope.waitForHeldUp(): PointerInputChange? {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull() ?: return null
        // Already taken: the system cancelled the touch, so the hold must not finish on its own.
        if (change.isConsumed) return null
        if (change.changedToUp()) {
            change.consume()
            return change
        }
        if (change.isOutOfBounds(size, extendedTouchPadding)) return null
        change.consume()
    }
}

/** A swipe to the right goes back, on the screens over the reminder: its theme has the system's swipe off, so that the reminder itself is not lost. */
private fun Modifier.swipeBack(onBack: () -> Unit): Modifier = pointerInput(Unit) {
    var gone = 0f
    detectHorizontalDragGestures(onDragStart = { gone = 0f }, onDragEnd = { if (gone > size.width * .25f) onBack() }) { _, by -> gone += by }
}
