package app.omnitask.ui

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.omnitask.model.Lang
import app.omnitask.model.PunchClock
import app.omnitask.model.tr
import app.omnitask.notify.AlarmReceiver
import app.omnitask.notify.NotifySettings
import app.omnitask.notify.PunchStore
import app.omnitask.notify.Scheduler
import kotlinx.datetime.LocalTime
import app.omnitask.time.*

private class Perm(val label: String, val granted: Boolean, val fix: () -> Unit)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotifySettingsScreen(settings: NotifySettings, onChange: (NotifySettings) -> Unit, onPermissionChanged: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)
    // The settings as they are now, for a change made as part of the screen goes (the typed punch lead).
    val latest by rememberUpdatedState(settings)

    // Bumped after returning from a system screen so the permission rows re-read their state.
    var tick by remember { mutableIntStateOf(0) }
    var tested by remember { mutableStateOf(false) }
    val requestPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        tick++
        onPermissionChanged()
    }
    val requestCalendar = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        tick++
        onPermissionChanged()
    }
    val openSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        tick++
        onPermissionChanged()
    }
    LaunchedEffect(Unit) { AlarmReceiver.ensureChannels(context) }

    val perms = remember(tick, Lang.english, settings.punchOn) {
        listOfNotNull(
            Perm(
                tr("แสดงการแจ้งเตือน", "Show notifications"),
                Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED,
            ) { if (Build.VERSION.SDK_INT >= 33) requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS) },
            Perm(tr("เตือนตรงเวลา", "Exact alarms"), Scheduler.canScheduleExact(context)) {
                if (Build.VERSION.SDK_INT >= 31) {
                    openSettings.launch(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
                }
            },
            Perm(tr("อ่านปฏิทิน (Google Calendar)", "Read calendar (Google Calendar)"), Scheduler.hasCalendarPermission(context)) {
                requestCalendar.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
            },
            Perm(tr("ไม่จำกัดแบตเตอรี่", "Unrestricted battery"), ignoringBattery(context)) {
                openSettings.launch(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")))
            },
            // The punch clock reminder opens over the lock screen only with this; Android 14 asks for it on its own page.
            // Listed only while that reminder is on.
            if (!settings.punchOn) null else Perm(tr("แสดงเต็มจอ", "Full screen"), canFullScreen(context)) {
                if (Build.VERSION.SDK_INT >= 34) {
                    openSettings.launch(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}")))
                }
            },
        )
    }
    val missing = perms.count { !it.granted }

    LazyColumn(
        Modifier.fillMaxSize().background(C.bg).statusBarsPadding().navigationBarsPadding(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SquareButton(Ic.back, tr("กลับ", "Back"), onBack)
                Text(tr("การแจ้งเตือน", "Notifications"), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleLarge, color = C.text)
            }
        }
        item {
            Card {
                Column(Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("สิทธิ์ที่ต้องใช้", "Required permissions"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = C.text)
                        Text(if (missing > 0) tr("ยังขาด $missing ข้อ", "$missing missing") else tr("ครบแล้ว", "All set"), color = if (missing > 0) C.amber else C.lime, fontSize = TS.caption)
                    }
                    perms.forEach { p ->
                        Divider()
                        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(p.label, Modifier.weight(1f), color = C.text, fontSize = TS.body)
                            if (p.granted) Text(tr("อนุญาตแล้ว", "Allowed"), color = C.lime, fontSize = TS.caption) else PrimaryButton(tr("อนุญาต", "Allow"), p.fix)
                        }
                    }
                    Text(
                        tr(
                            "มือถือ OPPO ต้องเปิด “เริ่มอัตโนมัติ” ให้ Omni Task ด้วย ไม่อย่างนั้นการแจ้งเตือนอาจไม่ดังตอนปิดแอป",
                            "On OPPO phones, turn on “Auto-launch” for Omni Task, or notifications may not ring while the app is closed.",
                        ),
                        Modifier.padding(top = 10.dp).clip(RoundedCornerShape(12.dp)).background(C.accentDeep).padding(12.dp),
                        color = C.accentText, fontSize = TS.body,
                    )
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GhostButton(tr("เปิดการเริ่มอัตโนมัติ", "Open auto-launch"), {
                            runCatching { openSettings.launch(autoStartIntent(context)) }.onFailure {
                                openSettings.launch(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
                            }
                        }, Modifier.weight(1f))
                        PrimaryButton(
                            if (tested) tr("จะเด้งในอีก 1 นาที", "Arrives in 1 minute") else tr("ทดสอบแจ้งเตือน", "Test notification"),
                            { AlarmReceiver.scheduleTest(context); tested = true },
                            Modifier.weight(1f), color = if (tested) C.lime else C.accent,
                        )
                    }
                }
            }
        }
        item {
            Group(tr("งาน", "Tasks")) {
                SwitchRow(
                    tr("เตือนตามเวลาในงาน", "Task reminders"),
                    tr("อ่านเวลาเตือนจาก TaskForge กดเสร็จหรือเลื่อนได้จากแจ้งเตือน", "Reads reminder times from TaskForge. Mark done or snooze from the notification."),
                    settings.taskReminders,
                ) {
                    onChange(settings.copy(taskReminders = it))
                }
            }
        }
        item {
            Group(tr("สรุปงาน", "Summaries")) {
                Text(tr("เวลาสรุป เลือกได้หลายรอบต่อวัน", "Summary times, pick as many as you like"), Modifier.padding(top = 4.dp), color = C.muted, fontSize = TS.body)
                FlowRow(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // The presets plus any time the owner added; tapping a chip turns it on or off.
                    (NotifySettings.DIGEST_PRESETS + settings.digestTimes).distinct().sorted().forEach { time ->
                        val on = time in settings.digestTimes
                        Chip(hhmm(time), on, {
                            val next = if (on) settings.digestTimes - time else settings.digestTimes + time
                            onChange(settings.copy(digestTimes = next.sorted()))
                        })
                    }
                    Chip(tr("+ เพิ่มเวลา", "+ Add time"), false, {
                        pickSystemTime(context, LocalTime.of(8, 0)) { t ->
                            if (t !in settings.digestTimes) onChange(settings.copy(digestTimes = (settings.digestTimes + t).sorted()))
                        }
                    })
                }
                SwitchRow(tr("งานเลยกำหนด", "Overdue tasks"), null, settings.digestOverdue) { onChange(settings.copy(digestOverdue = it)) }
                SwitchRow(tr("งานครบวันนี้", "Due today"), null, settings.digestDueToday) { onChange(settings.copy(digestDueToday = it)) }
                SwitchRow(tr("งานที่มีคนรอ", "Waiting tasks"), tr("งานที่ติด #รอ เรียงตามที่รอนานสุด", "Tasks tagged #รอ, longest wait first"), settings.digestWaiting) { onChange(settings.copy(digestWaiting = it)) }
                SwitchRow(tr("ทบทวนสัปดาห์", "Weekly review"), tr("ทุกวันอาทิตย์ 20:00", "Sundays at 20:00"), settings.weeklyReview) { onChange(settings.copy(weeklyReview = it)) }
            }
        }
        item { PunchGroup(settings, onChange) { m -> onChange(latest.copy(punchLeadMinutes = m)) } }
        item {
            Group(tr("ปฏิทิน", "Calendar")) {
                SwitchRow(
                    tr("เตือนนัดใน Google Calendar", "Google Calendar events"),
                    tr("อ่านจากปฏิทินในเครื่อง ไม่ต้องล็อกอินเพิ่ม", "Reads the calendars on this phone, no extra sign-in"),
                    settings.calendarEvents,
                ) {
                    onChange(settings.copy(calendarEvents = it))
                }
                if (settings.calendarEvents) {
                    // Several leads at once, in minutes or whole days (owner's pick, mock 2026-10-26).
                    LeadChips(tr("ก่อนนัด (เลือกได้หลายอัน)", "Before an event (pick as many as you like)"), NotifySettings.LEAD_PRESETS, settings, onChange)
                    LeadChips(tr("ก่อนเป็นวัน", "Days before"), NotifySettings.DAY_LEAD_PRESETS, settings, onChange)
                    Text(
                        if (settings.calendarLeads.isEmpty()) tr("ยังไม่ได้เลือก จะไม่เตือนนัด", "None picked: no event reminders")
                        else tr("เลือกไว้ ${settings.calendarLeads.size} เวลา", "${settings.calendarLeads.size} picked"),
                        Modifier.padding(top = 6.dp, bottom = 12.dp), color = C.muted, fontSize = TS.caption,
                    )
                }
            }
        }
    }
}

/** One row of event leads: [presets] plus a lead kept from before that is not a preset, so it can be turned off. A tap turns one on or off. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LeadChips(title: String, presets: List<Int>, settings: NotifySettings, onChange: (NotifySettings) -> Unit) {
    val days = presets.first() >= 1440
    Text(title, Modifier.padding(top = 6.dp), color = C.muted, fontSize = TS.caption)
    FlowRow(Modifier.padding(top = 6.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val kept = settings.calendarLeads.filter { it !in NotifySettings.LEAD_PRESETS + NotifySettings.DAY_LEAD_PRESETS && (it >= 1440) == days }
        (presets + kept).distinct().sorted().forEach { m ->
            val on = m in settings.calendarLeads
            val label = NotifySettings.leadLabel(m)
            Chip((if (on) "✓ " else "") + tr("ก่อน $label", "$label before"), on, {
                val next = if (on) settings.calendarLeads - m else settings.calendarLeads + m
                onChange(settings.copy(calendarLeads = next.distinct().sorted()))
            })
        }
    }
}

/**
 * "เตือนทาบบัตรเต็มจอ" (owner's mock version 5): the switch, then how long before a round to remind to punch in, from
 * the chips or typed. A typed lead is kept once the field is left (or Done, or the box goes), and only from 1 to 600
 * minutes; anything else goes back to the lead kept. [onLead] keeps a lead with the settings as they are then, so a
 * lead kept as the box goes never turns the switch back on. Under it, what the last plan could not read.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PunchGroup(settings: NotifySettings, onChange: (NotifySettings) -> Unit, onLead: (Int) -> Unit) {
    val context = LocalContext.current
    var warning by remember { mutableStateOf(PunchStore.warning(context)) }
    DisposableEffect(Unit) {
        val listener = PunchStore.watchWarning(context) { warning = it }
        onDispose { PunchStore.stopWatching(context, listener) }
    }
    Card {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            SwitchRow(
                tr("เตือนทาบบัตรเต็มจอ", "Full-screen punch clock reminder"),
                tr("งานประจำ จ. ถึง ศ. 08:30 ถึง 16:30 และเวรจาก SiRxShift", "Day job Mon to Fri 08:30 to 16:30, and shifts from SiRxShift"),
                settings.punchOn,
            ) { onChange(settings.copy(punchOn = it)) }
            if (settings.punchOn) {
                val lead = PunchClock.lead(settings)
                val kept by rememberUpdatedState(lead)
                fun shown(m: Int) = if (m in PunchClock.LEAD_PRESETS) "" else m.toString()
                Text(tr("เตือนเข้าก่อนเวลาเข้า", "Remind to punch in before the start"), Modifier.padding(top = 6.dp), color = C.muted, fontSize = TS.caption)
                var typed by remember { mutableStateOf(shown(lead)) }
                var focused by remember { mutableStateOf(false) }
                fun commit() {
                    val m = typed.toIntOrNull()
                    if (m != null && m in 1..PunchClock.MAX_MINUTES) {
                        if (m != kept) onLead(m)
                    } else {
                        typed = shown(kept)
                    }
                }
                DisposableEffect(Unit) { onDispose { if (focused) commit() } }
                val focus = LocalFocusManager.current
                FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PunchClock.LEAD_PRESETS.forEach { m ->
                        Chip(PunchClock.leadLabel(m), m == lead, {
                            typed = ""
                            onChange(settings.copy(punchLeadMinutes = m))
                        })
                    }
                }
                Row(Modifier.padding(top = 10.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("หรือพิมพ์เอง", "Or type"), color = C.text, fontSize = TS.body)
                    BasicTextField(
                        typed,
                        { s -> typed = s.filter(Char::isDigit).take(3) },
                        Modifier.padding(horizontal = 10.dp).width(110.dp).height(44.dp).clip(RoundedCornerShape(12.dp)).background(C.bg)
                            .border(1.dp, C.cardBorder, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp)
                            .onFocusChanged { f ->
                                if (focused && !f.isFocused) commit()
                                focused = f.isFocused
                            },
                        textStyle = TextStyle(color = C.text, fontSize = TS.body, fontFamily = AppFont),
                        cursorBrush = SolidColor(C.accent),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                        decorationBox = { inner ->
                            Box {
                                if (typed.isEmpty()) Text(tr("เช่น 75", "e.g. 75"), color = C.faint, fontSize = TS.body)
                                inner()
                            }
                        },
                    )
                    Text(tr("นาที", "min"), color = C.text, fontSize = TS.body)
                }
                // A number out of range is not kept: say the range while it is in the field.
                if (typed.isNotEmpty() && typed.toIntOrNull()?.let { it in 1..PunchClock.MAX_MINUTES } != true) {
                    Text(tr("1 ถึง ${PunchClock.MAX_MINUTES} นาที", "1 to ${PunchClock.MAX_MINUTES} min"), Modifier.padding(bottom = 8.dp), color = C.amber, fontSize = TS.caption)
                }
                warning?.let { w ->
                    Text(
                        when (w) {
                            PunchStore.Warning.NO_CALENDAR -> tr("อ่านปฏิทินไม่ได้: เวรและวันหยุดอาจไม่ถูกนับ", "Cannot read the calendars: shifts and holidays may be missing")
                            PunchStore.Warning.NO_HOLIDAYS -> tr(
                                "ไม่พบปฏิทินวันหยุดในเครื่อง: วันหยุดราชการจะยังเตือนงานประจำ",
                                "No holiday calendar on this phone: public holidays still remind for the day job",
                            )
                        },
                        Modifier.padding(bottom = 12.dp), color = C.amber, fontSize = TS.caption,
                    )
                }
            }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Card {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(title, Modifier.padding(top = 6.dp, bottom = 2.dp), color = C.accentText, style = MaterialTheme.typography.titleSmall)
            content()
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = C.text, fontSize = TS.body)
            subtitle?.let { Text(it, color = C.muted, fontSize = TS.caption) }
        }
        Box(Modifier.width(12.dp))
        OnOff(checked)
    }
}

private fun hhmm(t: LocalTime) = "%02d:%02d".format(t.hour, t.minute)

/** Android 14 lets the owner turn off full-screen reminders per app; before that, every app may show them. */
private fun canFullScreen(context: Context): Boolean =
    Build.VERSION.SDK_INT < 34 || context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

private fun ignoringBattery(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)

/** ColorOS keeps its auto-start list in its own security app; other phones fall back to the app's settings page. */
private fun autoStartIntent(context: Context): Intent {
    val candidates = listOf(
        ComponentName("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
        ComponentName("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
        ComponentName("com.oplus.safecenter", "com.oplus.safecenter.permission.startup.StartupAppListActivity"),
    )
    candidates.forEach { c ->
        val i = Intent().setComponent(c)
        if (i.resolveActivity(context.packageManager) != null) return i
    }
    return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
}
