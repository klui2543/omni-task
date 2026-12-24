package app.omnitask

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.omnitask.model.Appearance
import app.omnitask.model.Lang
import app.omnitask.model.PunchClock
import app.omnitask.model.load
import app.omnitask.model.tr
import app.omnitask.notify.PunchAlarm
import app.omnitask.notify.PunchLog
import app.omnitask.notify.PunchStore
import app.omnitask.notify.PunchToWatch
import app.omnitask.notify.Scheduler
import app.omnitask.ui.AppFont
import app.omnitask.ui.OmniTheme
import app.omnitask.ui.pickSystemTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import app.omnitask.time.*

/**
 * The punch clock reminder full screen (owner's mock version 5, look ก), over the lock screen too: the clock, punch in
 * or out, when the round starts or that it is over, "ลงเวลาแล้ว", and "เลื่อน N นาที" with "เปลี่ยน" beside it for the
 * snooze length. A round with an all-day shift asks its end on the punch-in screen. It vibrates as an alarm (so silent
 * mode does not quiet it) through [PunchAlarm.ring], started again whenever the screen comes back, until one of the
 * two is held here ("ยังไม่ได้ทาบ" is tapped), or on the watch, which closes this screen as well, or shows another reminder that
 * is still ringing (two due at the same minute). Back does not close it. A try from the settings ([PunchAlarm.isTest])
 * is this screen marked "ลองเตือน", whose buttons close it and keep nothing.
 */
class PunchActivity : ComponentActivity() {

    private var shown by mutableStateOf<Pair<String, PunchClock.Block>?>(null)

    /** The day of the job "วันนี้หยุด" was just held for, while the screen says so and offers the undo. */
    private var offDay by mutableStateOf<LocalDate?>(null)
    private var offShift by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Lang.load(this)
        Appearance.load(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // Kept once per opening, not again when a fold or dark mode recreates it; the state kept says whether the
        // screen was locked, which tells a full screen that came up by itself from one opened by a tap.
        if (savedInstanceState == null) intent?.getStringExtra(Scheduler.EXTRA_ID)?.let { PunchLog.add(this, it, PunchLog.Step.SCREEN_OPENED) }
        val bars = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        // Recreated (fold, dark mode) from an intent whose reminder was logged meanwhile: another
        // still ringing shows instead, as in [close].
        if (!read(intent) && !showNext(intent?.getStringExtra(Scheduler.EXTRA_ID).orEmpty())) {
            finish()
            return
        }
        // A fold or dark mode on the day-off screen: it stays, with its undo, and nothing rings again.
        savedInstanceState?.getString(KEY_OFF_DAY)?.let {
            offDay = LocalDate.parse(it)
            offShift = savedInstanceState.getBoolean(KEY_OFF_SHIFT)
        }
        setContent {
            // Logged or snoozed on the watch: this screen goes too.
            LaunchedEffect(Unit) { PunchAlarm.closed.collect { id -> if (id == shown?.first) close() } }
            OmniTheme {
                // Keyed by the reminder, so one shown next starts with its own end and the sheet closed.
                shown?.let { (id, block) ->
                    val off = offDay
                    if (off != null) OffScreen(offShift, onUndo = { dayOn(id, off) }, onLeave = ::leaveOff)
                    else key(id) { PunchScreen(id, block, ::hold, { done(id) }, { snooze(id, it) }, { dayOff(id, block, it) }) }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        offDay?.let {
            outState.putString(KEY_OFF_DAY, it.toString())
            outState.putBoolean(KEY_OFF_SHIFT, offShift)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Another reminder while this one is up (the punch out of a short round), or this one ringing again: show
        // the newer one and vibrate afresh. The activity's intent always names the reminder shown, so a recreation
        // shows that one; an intent that cannot be shown leaves both as they are.
        if (read(intent)) {
            offDay = null
            intent.getStringExtra(Scheduler.EXTRA_ID)?.let { PunchLog.add(this, it, PunchLog.Step.SCREEN_OPENED) }
            setIntent(intent)
            vibrate()
        }
    }

    override fun onStart() {
        super.onStart()
        // The screen came back after the power button (which stops an app's vibration): vibrate again.
        vibrate()
    }

    override fun onResume() {
        super.onResume()
        // Logged on the notification while this screen was not in front.
        val id = shown?.first ?: return
        if (offDay != null) return
        if (PunchAlarm.isLogged(PunchStore.state(this), id, shown?.second?.encode())) close()
    }

    /** Vibrates for the reminder shown, through [PunchAlarm.ring] (stopped there, then started), unless it was logged or snoozed meanwhile or it cannot come up. */
    private fun vibrate() {
        val id = shown?.first ?: return
        if (offDay != null) return
        val state = PunchStore.state(this)
        val snoozedAhead = state.snoozed[id]?.let { it > LocalDateTime.now() } == true
        when {
            PunchAlarm.isLogged(state, id, shown?.second?.encode()) || snoozedAhead -> close()
            // Notifications or the punch channel turned off or down: no alarm vibration, as in [PunchAlarm.show].
            PunchAlarm.canShow(this) -> PunchAlarm.ring(this, id, shown?.second?.encode())
        }
    }

    private fun read(intent: Intent?): Boolean {
        val id = intent?.getStringExtra(Scheduler.EXTRA_ID) ?: return false
        val block = PunchClock.Block.decode(intent.getStringExtra(Scheduler.EXTRA_TEXT))
        if (block == null) {
            // The notification's own buttons still work.
            Log.w(TAG, "punch screen for $id came without its round")
            return false
        }
        if (PunchAlarm.isLogged(PunchStore.state(this), id, block.encode())) return false
        shown = id to block
        return true
    }

    /** "ลงเวลาแล้ว" held: quiet meanwhile, and on again when it is let go too soon. */
    private fun hold(down: Boolean) = PunchAlarm.hold(this, down)

    private fun done(id: String) {
        // Both vibrations stop here at once (the alarm's and the notification's); the receiver keeps it and plans again.
        // A try ([PunchAlarm.isTest]) only closes: nothing is kept and no real reminder changes.
        PunchAlarm.cancel(this, id)
        PunchAlarm.tick(this)
        if (PunchAlarm.isTest(id)) PunchToWatch.tryOver(this) else sendBroadcast(PunchAlarm.intent(this, PunchAlarm.ACTION_DONE, id))
        close()
    }

    private fun snooze(id: String, minutes: Int) {
        PunchAlarm.cancel(this, id)
        if (PunchAlarm.isTest(id)) PunchToWatch.tryOver(this) else sendBroadcast(PunchAlarm.intent(this, PunchAlarm.ACTION_SNOOZE, id, minutes))
        close()
    }

    /** "วันนี้หยุด" held: quiet at once; the receiver keeps the day and plans again. A try only shows the screen. */
    private fun dayOff(id: String, block: PunchClock.Block, work: List<PunchClock.Source>) {
        val jobDays = work.filter { it.kind == PunchClock.SourceKind.JOB }.map { it.start.date }
        val day = PunchClock.offDay(block, LocalDateTime.now(), jobDays) ?: return
        offShift = PunchClock.shiftStays(block) || work.any { it.kind != PunchClock.SourceKind.JOB }
        // Before the cancel, whose word that this reminder closed must not take the screen down.
        offDay = day
        PunchAlarm.cancel(this, id)
        PunchAlarm.tick(this)
        // Another reminder still ringing goes on: the hold had quieted the phone.
        PunchAlarm.buzz(this)
        if (PunchAlarm.isTest(id)) PunchToWatch.tryOver(this) else sendDay(PunchAlarm.ACTION_DAY_OFF, id, day)
    }

    /** "กดผิด เอาเตือนคืน": the next plan rings the reminder again. */
    private fun dayOn(id: String, day: LocalDate) {
        if (!PunchAlarm.isTest(id)) sendDay(PunchAlarm.ACTION_DAY_ON, id, day)
        leaveOff()
    }

    private fun sendDay(action: String, id: String, day: LocalDate) =
        sendBroadcast(PunchAlarm.intent(this, action, id).putExtra(PunchAlarm.EXTRA_DAY, day.toString()))

    private fun leaveOff() {
        offDay = null
        val id = shown?.first
        // Not [close], which would ring this one again before the receiver has kept the tap.
        if (id == null || !showNext(id)) finishAndRemoveTask() else vibrate()
    }

    /**
     * The reminder shown is over (tapped here or on the notification, or logged or snoozed meanwhile): its vibration
     * stops, and the screen shows another reminder still ringing, or closes when none is.
     */
    private fun close() {
        // The screen says the day is off until it is left.
        if (offDay != null) return
        val id = shown?.first
        if (id != null) {
            PunchAlarm.quiet(id)
            if (showNext(id)) {
                vibrate()
                return
            }
        }
        finishAndRemoveTask()
    }

    /**
     * Shows another reminder than [except] still ringing ([PunchAlarm.nextRinging]), with the activity's intent set to
     * it, so a recreation (fold, dark mode) shows it again rather than the one that is over.
     */
    private fun showNext(except: String): Boolean {
        val (id, block) = PunchAlarm.nextRinging(this, except) ?: return false
        shown = id to block
        setIntent(PunchActivity.intent(this, id, block.encode()))
        return true
    }

    companion object {
        private const val TAG = "PunchActivity"
        private const val KEY_OFF_DAY = "offDay"
        private const val KEY_OFF_SHIFT = "offShift"

        fun intent(context: Context, id: String, encoded: String?): Intent =
            Intent(context, PunchActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(Scheduler.EXTRA_ID, id)
                putExtra(Scheduler.EXTRA_TEXT, encoded)
            }
    }
}

// The mock's colours: a dark orange screen whatever the app's theme, so it reads as an alarm.
private val Ink = Color(0xFFEEF1F6)
private val Muted = Color(0xFF9AA4B8)
private val Orange = Color(0xFFFF8A3D)
private val OnOrange = Color(0xFF1A0D04)
private val OrangeDim = Color(0xFF7A4320)
private val Grey = Color(0xFF2C3447)
private val HeldGrey = Color(0xFF55607A)
private val SheetBg = Color(0xFF1E2330)
private val ChipBorder = Color(0xFF3A4459)
private val FieldBg = Color(0xFF11151F)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PunchScreen(id: String, block: PunchClock.Block, onHold: (Boolean) -> Unit, onDone: () -> Unit, onSnooze: (Int) -> Unit, onDayOff: (List<PunchClock.Source>) -> Unit) {
    val context = LocalContext.current
    val kind = PunchAlarm.kindOf(id)
    // "ลองเตือนตอนนี้" from the settings: the same screen, marked, and nothing it does is kept.
    val test = PunchAlarm.isTest(id)
    // A punch in said to be logged, asked about again before work.
    val ask = remember(id) { id in PunchStore.state(context).claimed }
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    var snoozeMinutes by remember { mutableIntStateOf(PunchStore.snoozeMinutes(context)) }
    LaunchedEffect(Unit) {
        var picked = PunchStore.snoozePickedAt(context)
        while (true) {
            now = LocalDateTime.now()
            // Picked on the watch while this screen is up.
            PunchStore.snoozePickedAt(context).takeIf { it != picked }?.let {
                picked = it
                snoozeMinutes = PunchStore.snoozeMinutes(context)
            }
            delay(1000)
        }
    }
    var sheet by remember { mutableStateOf(false) }
    // The pieces the box shows, which say what "วันนี้หยุด" takes away and what stays.
    var pieces by remember { mutableStateOf(emptyList<PunchClock.Source>()) }
    // Back never closes the reminder (only "ลงเวลาแล้ว" or "เลื่อน N นาที" end it); with the sheet open it closes the sheet.
    BackHandler(enabled = true) { if (sheet) sheet = false }
    val askDay: LocalDate? = block.askDay.takeIf { kind == PunchClock.Kind.IN }
    var end by remember(id) { mutableStateOf(askDay?.let { PunchStore.state(context).ends[it] } ?: PunchClock.DEFAULT_END) }
    fun pickEnd(day: LocalDate, t: LocalTime) {
        end = t
        // Kept at once; the punch out follows it at the next plan, which a tap on either button starts.
        if (!test) PunchStore.update(context) { it.endOn(day, t) }
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2B1A10), Color(0xFF120C08))))) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // Top right, held like "ลงเวลาแล้ว" (owner, 2026-12-24, "ค with hold"), on a round that has the day job.
            if (block.hasJob) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) { OffPill(onHold) { onDayOff(pieces) } }
            }
            if (test) {
                Text(
                    tr("ลองเตือน", "Test"),
                    Modifier.padding(top = 16.dp).clip(RoundedCornerShape(50)).border(1.dp, Orange, RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    color = Orange, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                )
            }
            // The middle, centred between the top and the buttons, scrolls when it is taller than the room left (a
            // long box of work, a large font, landscape), so the buttons keep their size.
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(hhmm(now.hour, now.minute), color = Ink, fontSize = 64.sp, lineHeight = 70.sp, fontWeight = FontWeight.Bold)
                    Text(PunchClock.title(kind, ask), Modifier.padding(top = 18.dp), color = Ink, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                    Text(PunchClock.mainLine(kind, block, now), Modifier.padding(top = 6.dp), color = Orange, fontSize = 18.sp)
                    WorkBox(block, askDay?.let { mapOf(it to end) }.orEmpty()) { pieces = it }
                    PunchClock.subLine(kind, block)?.let { Text(it, Modifier.padding(top = 4.dp), color = Muted, fontSize = 13.sp) }
                    if (askDay != null) {
                        Text(tr("วันนี้เลิกกี่โมง", "When do you finish today?"), Modifier.padding(top = 16.dp), color = Muted, fontSize = 14.sp)
                        FlowRow(
                            Modifier.padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            // A time picked with the clock that is not one of the three shows as its own chip.
                            (PunchClock.END_CHOICES + listOf(end).filter { it !in PunchClock.END_CHOICES }).forEach { t ->
                                AskChip(hhmm(t.hour, t.minute), t == end) { pickEnd(askDay, t) }
                            }
                            AskChip(tr("เลือกเวลาเอง", "Pick a time"), false) { pickSystemTime(context, end) { pickEnd(askDay, it) } }
                        }
                    }
                }
            }
            HoldPill(PunchClock.doneLabel(ask), onHold, onDone, Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 28.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val later = PunchClock.laterLabel(ask, snoozeMinutes)
                // Asked "did you punch in", "ยังไม่ได้ทาบ" is a tap, as on the watch.
                if (ask) Pill(later, Grey, Ink, Modifier.weight(1f)) { onSnooze(snoozeMinutes) }
                else HoldPill(later, onHold, { onSnooze(snoozeMinutes) }, Modifier.weight(1f), Grey, HeldGrey, Muted)
                val describe = tr("เปลี่ยนเวลาเลื่อน", "Change the snooze length")
                if (!ask) Pill(tr("เปลี่ยน", "Change"), Grey, Ink, Modifier.height(60.dp).semantics { contentDescription = describe }) { sheet = true }
            }
        }
        if (sheet) {
            SnoozeSheet(
                snoozeMinutes,
                onUse = { m ->
                    snoozeMinutes = m
                    if (!test) {
                        PunchStore.setSnoozeMinutes(context, m)
                        PunchToWatch.push(context)
                    }
                    sheet = false
                },
                onCancel = { sheet = false },
            )
        }
    }
}

/**
 * The pieces of work the round is made of (owner's mock of 2026-12-21): each a name on the left ("O11 รอบ 3 จาก เพลง",
 * "งานประจำ"), its hours on the right, and under a shift the calendar it came from. Read from the calendars when the
 * reminder shows, and again when an end is picked ([picked], the end on the screen, which a try does not keep), so an
 * all-day shift shows the end chosen. Nothing shows
 * while it is read or when the calendars give none; a long list scrolls inside its box.
 */
@Composable
private fun WorkBox(block: PunchClock.Block, picked: Map<LocalDate, LocalTime>, onRead: (List<PunchClock.Source>) -> Unit) {
    val context = LocalContext.current
    var work by remember(block) { mutableStateOf(emptyList<PunchClock.Source>()) }
    LaunchedEffect(block, picked) {
        work = withContext(Dispatchers.IO) {
            // The box is extra: a failure leaves the reminder up without it.
            runCatching { Scheduler.punchWork(context, block, picked) }
                .onFailure { Log.w("PunchActivity", "work box for ${block.encode()} could not be read", it) }
                .getOrDefault(emptyList())
        }
    }
    LaunchedEffect(work) { onRead(work) }
    if (work.isEmpty()) return
    Column(
        Modifier.padding(top = 14.dp).fillMaxWidth().heightIn(max = 168.dp).clip(RoundedCornerShape(14.dp))
            .border(1.dp, ChipBorder, RoundedCornerShape(14.dp)).verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        work.forEachIndexed { i, s ->
            Row(Modifier.fillMaxWidth().padding(top = if (i == 0) 0.dp else 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(PunchClock.workName(s), Modifier.weight(1f), color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(PunchClock.workHours(s), color = Ink, fontSize = 14.sp)
            }
            PunchClock.workFrom(s)?.let { Text(it, color = Muted, fontSize = 12.sp) }
        }
    }
}

/** "เปลี่ยน": how long each snooze is, 5 10 15 30 minutes or typed, kept for the next time. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SnoozeSheet(current: Int, onUse: (Int) -> Unit, onCancel: () -> Unit) {
    var pick by remember { mutableIntStateOf(current) }
    var own by remember { mutableStateOf(current !in PunchClock.SNOOZE_PRESETS) }
    var text by remember { mutableStateOf(if (current in PunchClock.SNOOZE_PRESETS) "" else current.toString()) }
    val none = remember { MutableInteractionSource() }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).clickable(none, null, onClick = onCancel)) {
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(SheetBg)
                // Taps on the sheet itself do not close it.
                .clickable(remember { MutableInteractionSource() }, null) {}
                .systemBarsPadding().padding(start = 18.dp, end = 18.dp, top = 22.dp, bottom = 26.dp),
        ) {
            Text(tr("เลื่อนครั้งละกี่นาที", "Snooze for how long each time"), color = Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PunchClock.SNOOZE_PRESETS.forEach { m ->
                    SheetChip(tr("$m นาที", "$m min"), !own && pick == m) {
                        own = false
                        pick = m
                    }
                }
                SheetChip(tr("เลือกเอง", "Custom"), own) {
                    own = true
                    if (text.isBlank()) text = pick.toString()
                }
            }
            if (own) {
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(
                        text,
                        { s ->
                            text = s.filter(Char::isDigit).take(3)
                            text.toIntOrNull()?.takeIf { it in 1..PunchClock.MAX_MINUTES }?.let { pick = it }
                        },
                        Modifier.width(110.dp).height(44.dp).clip(RoundedCornerShape(12.dp)).background(FieldBg)
                            .border(1.dp, ChipBorder, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                        textStyle = TextStyle(color = Ink, fontSize = 16.sp, fontFamily = AppFont),
                        cursorBrush = SolidColor(Orange),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    Text(tr("นาที", "min"), Modifier.padding(start = 10.dp), color = Ink, fontSize = 15.sp)
                }
            }
            Pill(tr("ใช้ $pick นาที", "Use $pick min"), Orange, OnOrange, Modifier.fillMaxWidth().padding(top = 16.dp)) { onUse(pick) }
            Pill(tr("ยกเลิก", "Cancel"), Grey, Ink, Modifier.fillMaxWidth().padding(top = 10.dp), onCancel)
        }
    }
}

/** The mock's round buttons: orange for "ลงเวลาแล้ว", grey for the rest. */
@Composable
private fun Pill(text: String, bg: Color, fg: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(50)).background(bg).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = fg, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

/**
 * The orange button (owner's pick A, 2026-12-22): it fills while held and counts once full ([PunchClock.HOLD_MS]); let go
 * sooner, it empties and nothing happened. [onHold] tells when a hold starts and when it is let go too soon. The time is
 * the clock's, not an animation's, which the phone's settings can shorten to nothing. "เลื่อน N นาที" is the same in grey
 * (owner, 2026-12-24).
 */
@Composable
private fun HoldPill(
    text: String, onHold: (Boolean) -> Unit, onDone: () -> Unit, modifier: Modifier,
    bg: Color = OrangeDim, fill: Color = Orange, hint: Color = Color.White,
) {
    // What it does may change while it is up: the snooze length.
    val done by rememberUpdatedState(onDone)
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
        done()
    }
    Box(
        modifier.heightIn(min = 60.dp).clip(RoundedCornerShape(50)).background(bg)
            .drawBehind { drawRect(fill, size = Size(size.width * full, size.height)) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    held = true
                    onHold(true)
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        held = false
                        if (full < 1f) onHold(false)
                    }
                }
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(PunchClock.holdHint(), color = hint, fontSize = 12.sp, maxLines = 1)
        }
    }
}

/** "กดค้าง วันนี้หยุด": outlined, filling grey while held, as [HoldPill] counts. */
@Composable
private fun OffPill(onHold: (Boolean) -> Unit, onDone: () -> Unit) {
    val done by rememberUpdatedState(onDone)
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
        done()
    }
    Box(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(50)).border(1.dp, ChipBorder, RoundedCornerShape(50))
            .drawBehind { drawRect(Grey, size = Size(size.width * full, size.height)) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown()
                    held = true
                    onHold(true)
                    try {
                        waitForUpOrCancellation()
                    } finally {
                        held = false
                        if (full < 1f) onHold(false)
                    }
                }
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(PunchClock.offLabel(), color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1) }
}

/** After "วันนี้หยุด": says so, with the undo. It leaves by itself after half a minute, and on back. */
@Composable
private fun OffScreen(shiftStays: Boolean, onUndo: () -> Unit, onLeave: () -> Unit) {
    BackHandler(onBack = onLeave)
    LaunchedEffect(Unit) {
        delay(30_000)
        onLeave()
    }
    Column(
        Modifier.fillMaxSize().background(Color(0xFF120C08)).systemBarsPadding().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(PunchClock.offDone(), color = Ink, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
        if (shiftStays) Text(PunchClock.offShiftStays(), Modifier.padding(top = 8.dp), color = Muted, fontSize = 14.sp)
        Pill(PunchClock.offUndo(), Grey, Ink, Modifier.padding(top = 20.dp), onUndo)
    }
}

/** An end time on the punch-in screen: orange when picked. */
@Composable
private fun AskChip(text: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(50)).background(if (on) Orange else Grey).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (on) OnOrange else Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
}

/** A snooze length in the sheet: outlined, orange when picked. */
@Composable
private fun SheetChip(text: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(50)).background(if (on) Orange else Color.Transparent)
            .border(1.dp, if (on) Orange else ChipBorder, RoundedCornerShape(50)).clickable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (on) OnOrange else Ink, fontSize = 15.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal) }
}
