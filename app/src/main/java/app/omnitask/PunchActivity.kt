package app.omnitask

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.media.AudioAttributes
import android.os.Build
import android.os.Bundle
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import app.omnitask.notify.PunchStore
import app.omnitask.notify.Scheduler
import app.omnitask.ui.AppFont
import app.omnitask.ui.OmniTheme
import app.omnitask.ui.pickSystemTime
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import app.omnitask.time.*

/**
 * The punch clock reminder full screen (owner's mock version 5, look ก), over the lock screen too: the clock, punch in
 * or out, when the round starts or that it is over, "ลงเวลาแล้ว", and "เลื่อน N นาที" with "เปลี่ยน" beside it for the
 * snooze length. A round with an all-day shift asks its end on the punch-in screen. The screen vibrates on its own as
 * an alarm (so silent mode does not quiet it) until a button is tapped or it closes; the notification behind it keeps
 * vibrating too until one of the buttons is tapped, here or on the notification, which closes this screen as well.
 */
class PunchActivity : ComponentActivity() {

    private var shown by mutableStateOf<Pair<String, PunchClock.Block>?>(null)
    private var vibrator: Vibrator? = null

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
        val bars = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        if (!read(intent)) {
            finish()
            return
        }
        startVibrating()
        setContent {
            // Logged or snoozed from the notification: this screen goes too.
            LaunchedEffect(Unit) { PunchAlarm.closed.collect { id -> if (id == shown?.first) close() } }
            OmniTheme {
                shown?.let { (id, block) -> PunchScreen(id, block, { done(id) }, { snooze(id, it) }) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Another reminder while this one is up (the punch out of a short round): show the newer one.
        if (read(intent)) startVibrating()
    }

    override fun onResume() {
        super.onResume()
        // Logged on the notification while this screen was not in front.
        val id = shown?.first ?: return
        if (id in PunchStore.state(this).done) close()
    }

    override fun onDestroy() {
        stopVibrating()
        super.onDestroy()
    }

    private fun read(intent: Intent?): Boolean {
        val id = intent?.getStringExtra(Scheduler.EXTRA_ID) ?: return false
        val block = PunchClock.Block.decode(intent.getStringExtra(Scheduler.EXTRA_TEXT))
        if (block == null) {
            // The notification's own buttons still work.
            Log.w(TAG, "punch screen for $id came without its round")
            return false
        }
        if (id in PunchStore.state(this).done) return false
        shown = id to block
        return true
    }

    private fun done(id: String) {
        // Both vibrations stop here at once (this screen's and the notification's); the receiver keeps it and plans again.
        stopVibrating()
        PunchAlarm.cancel(this, id)
        sendBroadcast(PunchAlarm.intent(this, PunchAlarm.ACTION_DONE, id))
        finishAndRemoveTask()
    }

    private fun snooze(id: String, minutes: Int) {
        stopVibrating()
        PunchAlarm.cancel(this, id)
        sendBroadcast(PunchAlarm.intent(this, PunchAlarm.ACTION_SNOOZE, id, minutes))
        finishAndRemoveTask()
    }

    private fun close() {
        stopVibrating()
        finishAndRemoveTask()
    }

    /**
     * The screen's own buzz, over and over, as an alarm: the notification's vibration follows the ringer, so in
     * silent mode only this one is felt. Stopped by a button, by the notification's buttons, or when the screen closes.
     */
    private fun startVibrating() {
        if (vibrator != null) return
        val v = systemVibrator()
        if (v == null || !v.hasVibrator()) {
            Log.w(TAG, "punch screen: this phone has no vibrator to use")
            return
        }
        val effect = VibrationEffect.createWaveform(PunchAlarm.VIBRATION, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            vibrateAsAlarm(v, effect)
        }
        vibrator = v
    }

    @Suppress("DEPRECATION")
    private fun vibrateAsAlarm(v: Vibrator, effect: VibrationEffect) {
        v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
    }

    @Suppress("DEPRECATION")
    private fun systemVibrator(): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) getSystemService(VibratorManager::class.java)?.defaultVibrator
        else getSystemService(Vibrator::class.java)

    private fun stopVibrating() {
        vibrator?.cancel()
        vibrator = null
    }

    companion object {
        private const val TAG = "PunchActivity"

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
private val Grey = Color(0xFF2C3447)
private val SheetBg = Color(0xFF1E2330)
private val ChipBorder = Color(0xFF3A4459)
private val FieldBg = Color(0xFF11151F)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PunchScreen(id: String, block: PunchClock.Block, onDone: () -> Unit, onSnooze: (Int) -> Unit) {
    val context = LocalContext.current
    val kind = PunchAlarm.kindOf(id)
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(1000)
        }
    }
    var snoozeMinutes by remember { mutableIntStateOf(PunchStore.snoozeMinutes(context)) }
    var sheet by remember { mutableStateOf(false) }
    // Back with the sheet open closes only the sheet.
    BackHandler(enabled = sheet) { sheet = false }
    val askDay: LocalDate? = block.askDay.takeIf { kind == PunchClock.Kind.IN }
    var end by remember(id) { mutableStateOf(askDay?.let { PunchStore.state(context).ends[it] } ?: PunchClock.DEFAULT_END) }
    fun pickEnd(day: LocalDate, t: LocalTime) {
        end = t
        // Kept at once; the punch out follows it at the next plan, which a tap on either button starts.
        PunchStore.update(context) { it.endOn(day, t) }
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2B1A10), Color(0xFF120C08))))) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(1f))
            Text(hhmm(now.hour, now.minute), color = Ink, fontSize = 64.sp, lineHeight = 70.sp, fontWeight = FontWeight.Bold)
            Text(PunchClock.title(kind), Modifier.padding(top = 18.dp), color = Ink, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text(PunchClock.mainLine(kind, block, now), Modifier.padding(top = 6.dp), color = Orange, fontSize = 18.sp)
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
            Spacer(Modifier.weight(1f))
            Pill(tr("ลงเวลาแล้ว", "Logged"), Orange, OnOrange, Modifier.fillMaxWidth(), onDone)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 28.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(PunchClock.snoozeLabel(snoozeMinutes), Grey, Ink, Modifier.weight(1f)) { onSnooze(snoozeMinutes) }
                val describe = tr("เปลี่ยนเวลาเลื่อน", "Change the snooze length")
                Pill(tr("เปลี่ยน", "Change"), Grey, Ink, Modifier.semantics { contentDescription = describe }) { sheet = true }
            }
        }
        if (sheet) {
            SnoozeSheet(
                snoozeMinutes,
                onUse = { m ->
                    snoozeMinutes = m
                    PunchStore.setSnoozeMinutes(context, m)
                    sheet = false
                },
                onCancel = { sheet = false },
            )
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
