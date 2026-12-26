package app.omnitask.wear

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.omnitask.model.PunchWatch
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Tonight's alarm, and the place to set or change it on the watch; a time set here goes back to the phone.
 * Opening it also reads the phone's latest time, in case the app came after it.
 */
class MainActivity : ComponentActivity() {
    private var at by mutableStateOf<LocalDateTime?>(null)
    /** What keeps the reminder's screen from coming up; read again whenever the app comes back. */
    private var missing by mutableStateOf<Missing?>(null)
    /** Whether Android would still ask when the red line was tapped; a "no" said just now does not open settings. */
    private var couldExplain = false
    private var testAt by mutableStateOf<LocalDateTime?>(null)
    private var sound by mutableStateOf(false)
    /** The punch clock times, for whether "เตือนทาบบัตร" shows. */
    private var punch by mutableStateOf(PunchWatch.Watch())

    // A plan from the phone while the app is open changes the times shown.
    private val punchKept = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> punch = PunchBell.watch(this) }

    override fun onStart() {
        super.onStart()
        PunchBell.listen(this, punchKept)
        punch = PunchBell.watch(this)
    }

    override fun onStop() {
        PunchBell.unlisten(this, punchKept)
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Without it the ring still buzzes and sounds, but its screen cannot come up over the watch face.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
        at = WakeAlarm.at(this)
        setContent { Overview() }
    }

    private fun edit(draft: Draft) = startActivity(
        Intent(this, WakeEditActivity::class.java).putExtra(EXTRA_AT, draft.at.toString()).putExtra(EXTRA_PICKED_DAY, draft.pickedDay),
    )

    @Composable
    private fun Overview() {
        Column(
            // Scrolls on a small watch, where the red line, the sleep and the punch pill do not all fit.
            Modifier.fillMaxSize().background(Color.Black).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Label("Omni Watch", W.muted, 12)
            val time = at
            // While the red line shows, "tap to change" gives its room on the round screen; the time itself still opens the editor.
            val fix = missing
            val punchSet = punch.plan.times?.on == true
            if (time == null) {
                Label(stringResource(R.string.none), W.text, 15, modifier = Modifier.padding(top = 6.dp))
                Label(
                    stringResource(R.string.set), Color.Black, 13, FontWeight.Medium,
                    Modifier.padding(top = 10.dp).clip(RoundedCornerShape(50)).background(W.lime)
                        .clickable { edit(Draft(WakeAlarm.next(LocalTime.of(6, 0)), pickedDay = false)) }.padding(horizontal = 16.dp, vertical = 6.dp),
                )
                if (fix != null) FixPill(fix)
                if (punchSet) PunchPills()
            } else {
                Column(Modifier.clickable { edit(Draft(time, pickedDay = time != WakeAlarm.next(time.toLocalTime()))) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Label(stringResource(R.string.alarm_on, dayWord(time.toLocalDate())), W.text, 14, modifier = Modifier.padding(top = 6.dp))
                    Label(time.format(HM), W.text, 34, FontWeight.Medium)
                    Label(stringResource(R.string.rings_in, until(time)), W.muted, 12)
                }
                if (fix != null) FixPill(fix)
                val sleep = WakeAlarm.sleepMinutes(this@MainActivity)
                if (sleep > 0) Pill(stringResource(R.string.sleep, hm(sleep)), if (sleep < 5 * 60) W.red else W.lime)
                // "เตือนทาบบัตร" takes the place of "tap to change" (owner's mock ก, 2026-12-25); the time still opens the editor.
                if (punchSet) PunchPills() else if (fix == null) Pill(stringResource(R.string.tap_to_edit), W.muted)
            }
            val test = testAt
            Label(
                if (test == null) stringResource(R.string.test) else stringResource(R.string.test_set, test.format(HM)), W.muted, 11,
                modifier = Modifier.padding(top = 10.dp).clickable { testAt = WakeAlarm.test(this@MainActivity) }.padding(4.dp),
            )
        }
    }

    @Composable
    private fun PunchPills() {
        Box(Modifier.clickable { startActivity(Intent(this, PunchListActivity::class.java)) }) { Pill(stringResource(R.string.punch_open), W.blue) }
        SoundPill()
    }

    /** "เสียงทาบบัตร: ปิด/เปิด" (owner's pick, 2026-12-26): whether the reminder sounds as well as buzzes. */
    @Composable
    private fun SoundPill() {
        Label(
            stringResource(if (sound) R.string.punch_sound_on else R.string.punch_sound_off), if (sound) W.lime else W.muted, 12,
            modifier = Modifier.padding(top = 7.dp).clip(RoundedCornerShape(50)).background(W.raised)
                .clickable { sound = !sound; PunchSound.set(this, sound) }.padding(horizontal = 12.dp, vertical = 3.dp),
        )
    }

    /** "จอเตือนไม่ขึ้น แตะเพื่อแก้" (owner's pick, 2026-12-24): the reminder would buzz with nothing on the screen. */
    @Composable
    private fun FixPill(what: Missing) {
        Box(Modifier.clickable { fix(what) }) { Pill(stringResource(R.string.no_screen), W.red) }
    }

    /** Asks for what is off, or opens its settings page. */
    private fun fix(what: Missing) {
        if (what == Missing.NOTIFICATIONS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            couldExplain = shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
            // Refused for good, Android answers at once without asking; [onRequestPermissionsResult] opens the page then.
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), ASK_FROM_LINE)
        } else {
            openPage(what)
        }
    }

    private fun openPage(what: Missing) {
        val app = Uri.fromParts("package", packageName, null)
        val page = when (what) {
            Missing.FULL_SCREEN ->
                if (Build.VERSION.SDK_INT >= 34) Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, app) else null
            Missing.CHANNEL ->
                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName).putExtra(Settings.EXTRA_CHANNEL_ID, PunchService.CHANNEL)
            Missing.NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
        }
        // A watch may lack a page a phone has; the app's own page is on every one.
        val opened = listOfNotNull(page, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)).firstOrNull { i ->
            try {
                startActivity(i)
                true
            } catch (e: ActivityNotFoundException) {
                Log.w("MainActivity", "no page for ${i.action}", e)
                false
            } catch (e: SecurityException) {
                Log.w("MainActivity", "not allowed to open ${i.action}", e)
                false
            }
        }
        // Not on the page with the switch itself: say where it is.
        if (opened == null || opened !== page) Toast.makeText(this, R.string.fix_by_hand, Toast.LENGTH_LONG).show()
    }

    @Deprecated("The activity result API asks the same")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        missing = PunchService.missing(this)
        val refused = grantResults.isNotEmpty() && grantResults[0] != PackageManager.PERMISSION_GRANTED
        if (requestCode == ASK_FROM_LINE && refused && !couldExplain && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
            openPage(Missing.NOTIFICATIONS)
        }
    }

    override fun onResume() {
        super.onResume()
        PunchBell.words()
        sound = PunchSound.on(this)
        missing = PunchService.missing(this)
        // Puts the saved time back in the alarm clock, in case something (an update, a force stop) cleared it.
        WakeAlarm.schedule(this)
        at = WakeAlarm.at(this)
        PunchBell.refresh(this)
        // With notifications off its screen cannot come up by itself; opening the app still reaches the buttons.
        if (PunchService.ringing.value.isNotEmpty()) startActivity(Intent(this, PunchRingActivity::class.java))
        Wearable.getDataClient(this).getDataItems(Uri.parse("wear://*${WakeAlarm.PATH}")).addOnSuccessListener { items ->
            items.forEach { WakeAlarm.fromPhone(this, DataMapItem.fromDataItem(it).dataMap) }
            items.release()
            at = WakeAlarm.at(this)
        }
    }

    private companion object {
        const val ASK_FROM_LINE = 1
        val HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    }
}

private const val EXTRA_AT = "at"
private const val EXTRA_PICKED_DAY = "pickedDay"
private const val EXTRA_FIELD = "field"

// The screens below the first are activities of their own, so that the watch's swipe to dismiss goes back one screen
// (owner, 2026-12-25); inside one activity it closed the whole app, past any back handler.

/** A screen below the first. Opening the app during a ring lands on it, so it too reaches the reminder's buttons. */
abstract class SubScreen : ComponentActivity() {
    override fun onResume() {
        super.onResume()
        // With notifications off the reminder's screen cannot come up by itself.
        if (PunchService.ringing.value.isNotEmpty()) startActivity(Intent(this, PunchRingActivity::class.java))
    }
}

/** The wake alarm's editor. */
class WakeEditActivity : SubScreen() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val at = intent.getStringExtra(EXTRA_AT)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() } ?: return finish()
        var draft by mutableStateOf(Draft(at, intent.getBooleanExtra(EXTRA_PICKED_DAY, false)))
        setContent {
            Editor(draft, { draft = it }) {
                WakeAlarm.setOnWatch(this, draft.at)
                finish()
            }
        }
    }
}

/** The punch clock times; a plan from the phone while it is open changes them. */
class PunchListActivity : SubScreen() {
    private var punch by mutableStateOf(PunchWatch.Watch())
    private val punchKept = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> read() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        read()
        setContent {
            PunchList(punch) { startActivity(Intent(this, PunchEditActivity::class.java).putExtra(EXTRA_FIELD, it.name)) }
        }
    }

    override fun onStart() {
        super.onStart()
        PunchBell.listen(this, punchKept)
        read()
    }

    override fun onStop() {
        PunchBell.unlisten(this, punchKept)
        super.onStop()
    }

    private fun read() {
        punch = PunchBell.watch(this)
        if (punch.plan.times == null) finish()
    }
}

/** One punch clock time being set; nothing is kept until "บันทึก". */
class PunchEditActivity : SubScreen() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val field = PunchWatch.Field.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_FIELD) } ?: return finish()
        var minutes by mutableStateOf(PunchBell.watch(this).minutes(field) ?: return finish())
        setContent {
            PunchEditor(field, minutes, { minutes = it }) {
                PunchBell.change(this, field, minutes)
                finish()
            }
        }
    }
}

/**
 * What the editor holds: the day and time it would ring. [pickedDay] says the day was chosen by hand; until then the day
 * follows the time, today while it is still ahead and else tomorrow, as an alarm clock does.
 */
data class Draft(val at: LocalDateTime, val pickedDay: Boolean)

/**
 * Set the alarm like a clock's: tap the hours or the minutes to pick which one − and + (and the bezel) move, the hours
 * by one and the minutes by five (held, they keep going); the day line below goes a day back or ahead.
 */
@Composable
private fun Editor(draft: Draft, onChange: (Draft) -> Unit, onSave: () -> Unit) {
    val focus = remember { FocusRequester() }
    val current by rememberUpdatedState(draft)
    var hours by remember { mutableStateOf(true) }
    val step = { up: Boolean ->
        val d = current
        val t = d.at.toLocalTime().let { if (hours) it.plusHours(if (up) 1 else -1) else it.plusMinutes(if (up) 5 else -5) }
        onChange(if (d.pickedDay) d.copy(at = d.at.toLocalDate().atTime(t)) else d.copy(at = WakeAlarm.next(t)))
    }
    val today = LocalDate.now()
    val shiftDay = { days: Long ->
        val d = current
        val day = d.at.toLocalDate().plusDays(days)
        if (day >= today) onChange(Draft(day.atTime(d.at.toLocalTime()), pickedDay = true))
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(
        Modifier.fillMaxSize().background(Color.Black)
            .onRotaryScrollEvent { e -> if (e.verticalScrollPixels != 0f) step(e.verticalScrollPixels > 0); true }
            .focusRequester(focus).focusable(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Repeat("−") { step(false) }
            Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Digits(draft.at.format(H), hours) { hours = true }
                Label(":", W.text, 30, FontWeight.Medium)
                Digits(draft.at.format(M), !hours) { hours = false }
            }
            Repeat("+") { step(true) }
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Label("‹", if (draft.at.toLocalDate() > today) W.text else W.raised, 18, modifier = Modifier.clickable { shiftDay(-1) }.padding(horizontal = 12.dp))
            Label(dayWord(draft.at.toLocalDate()), W.text, 13)
            Label("›", W.text, 18, modifier = Modifier.clickable { shiftDay(1) }.padding(horizontal = 12.dp))
        }
        val passed = draft.at <= LocalDateTime.now()
        Label(
            if (passed) stringResource(R.string.passed) else stringResource(R.string.rings_in, until(draft.at)),
            if (passed) W.red else W.muted, 11, modifier = Modifier.padding(top = 2.dp, bottom = 8.dp),
        )
        Label(
            stringResource(R.string.save), Color.Black, 13, FontWeight.Medium,
            Modifier.clip(RoundedCornerShape(50)).background(if (passed) W.raised else W.lime)
                .clickable(enabled = !passed, onClick = onSave).padding(horizontal = 18.dp, vertical = 6.dp),
        )
    }
}

/** The hours or the minutes of the time; the one − and + move is underlined in lime. */
@Composable
private fun Digits(text: String, selected: Boolean, onClick: () -> Unit) {
    Column(Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Label(text, if (selected) W.text else W.muted, 34, FontWeight.Medium)
        Box(Modifier.size(width = 26.dp, height = 2.dp).background(if (selected) W.lime else Color.Transparent))
    }
}

/** The punch clock times, a row each; the night one only while the phone has night rounds on. */
@Composable
private fun PunchList(watch: PunchWatch.Watch, onPick: (PunchWatch.Field) -> Unit) {
    val focus = remember { FocusRequester() }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(
        Modifier.fillMaxSize().background(Color.Black)
            .onRotaryScrollEvent { e -> scope.launch { scroll.scrollBy(e.verticalScrollPixels) }; true }
            .focusRequester(focus).focusable()
            .verticalScroll(scroll).padding(horizontal = 18.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Label(stringResource(R.string.punch_title), W.muted, 11)
        PunchWatch.Field.entries.filter { it != PunchWatch.Field.NIGHT_LEAD || watch.plan.times?.nightOn == true }.forEach { f ->
            val minutes = watch.minutes(f) ?: return@forEach
            Row(
                Modifier.padding(top = 5.dp).fillMaxWidth().clip(RoundedCornerShape(50)).background(W.raised)
                    .clickable { onPick(f) }.padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Label(
                    stringResource(
                        when (f) {
                            PunchWatch.Field.LEAD -> R.string.punch_lead
                            PunchWatch.Field.NIGHT_LEAD -> R.string.punch_night
                            PunchWatch.Field.OUT_DELAY -> R.string.punch_out
                        },
                    ),
                    W.text, 12,
                )
                Label(
                    if (f == PunchWatch.Field.OUT_DELAY && minutes == 0) stringResource(R.string.punch_on_time) else stringResource(R.string.punch_minutes, minutes),
                    W.lime, 12, FontWeight.Medium,
                )
            }
        }
        // Only what the phone has sent back is said to match it.
        Label(stringResource(if (watch.changes.isEmpty()) R.string.punch_synced else R.string.punch_waiting), W.muted, 11, modifier = Modifier.padding(top = 6.dp))
    }
}

/** One punch clock time: − and + (and the bezel) go by one minute; held, they keep going. */
@Composable
private fun PunchEditor(field: PunchWatch.Field, minutes: Int, onChange: (Int) -> Unit, onSave: () -> Unit) {
    val focus = remember { FocusRequester() }
    val current by rememberUpdatedState(minutes)
    val change by rememberUpdatedState(onChange)
    val step = { up: Boolean -> change(field.step(current, up)) }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(
        Modifier.fillMaxSize().background(Color.Black)
            .onRotaryScrollEvent { e -> if (e.verticalScrollPixels != 0f) step(e.verticalScrollPixels > 0); true }
            .focusRequester(focus).focusable(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Label(
            stringResource(
                when (field) {
                    PunchWatch.Field.LEAD -> R.string.punch_lead_title
                    PunchWatch.Field.NIGHT_LEAD -> R.string.punch_night_title
                    PunchWatch.Field.OUT_DELAY -> R.string.punch_out_title
                },
            ),
            W.text, 13,
        )
        Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Repeat("−") { step(false) }
            Column(Modifier.width(76.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Label("$minutes", W.text, 34, FontWeight.Medium)
                Label(stringResource(R.string.punch_unit), W.muted, 11)
            }
            Repeat("+") { step(true) }
        }
        Label(stringResource(R.string.punch_bezel), W.muted, 11)
        Label(
            stringResource(R.string.save), Color.Black, 13, FontWeight.Medium,
            Modifier.padding(top = 8.dp).clip(RoundedCornerShape(50)).background(W.lime).clickable(onClick = onSave).padding(horizontal = 18.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun Repeat(text: String, onStep: () -> Unit) {
    val latest by rememberUpdatedState(onStep)
    Box(
        Modifier.size(38.dp).clip(CircleShape).background(W.raised).pointerInput(Unit) {
            // The repeat runs in the input's own scope; the gesture block itself cannot start coroutines.
            coroutineScope {
                awaitEachGesture {
                    awaitFirstDown()
                    latest()
                    val held = launch {
                        delay(450)
                        while (true) { latest(); delay(90) }
                    }
                    waitForUpOrCancellation()
                    held.cancel()
                }
            }
        },
        contentAlignment = Alignment.Center,
    ) { Label(text, W.text, 20) }
}
