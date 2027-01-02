package app.omnitask.ui

import android.Manifest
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.omnitask.model.Lang
import app.omnitask.model.NagPlan
import app.omnitask.model.PunchClock
import app.omnitask.model.tr
import app.omnitask.notify.AlarmReceiver
import app.omnitask.notify.NagAlarm
import app.omnitask.notify.NotifySettings
import app.omnitask.notify.PunchAlarm
import app.omnitask.notify.PunchLog
import app.omnitask.notify.PunchStore
import app.omnitask.notify.Scheduler
import app.omnitask.notify.nagCounts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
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
    // Back from the system settings (a channel, a permission) or from logging a punch: the rows, the try line and the 7 days read again.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    LaunchedEffect(Unit) { AlarmReceiver.ensureChannels(context) }

    val perms = remember(tick, Lang.english, settings.punchOn, settings.nagOn) {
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
            // Listed only while that reminder, or the deck of unfinished work, is on.
            if (!settings.punchOn && !settings.nagOn) null else Perm(tr("แสดงเต็มจอ", "Full screen"), PunchAlarm.canFullScreen(context)) {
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
                            // The clock stays open over changes, the watch's too.
                            if (t !in latest.digestTimes) onChange(latest.copy(digestTimes = (latest.digestTimes + t).sorted()))
                        }
                    })
                }
                SwitchRow(tr("งานเลยกำหนด", "Overdue tasks"), null, settings.digestOverdue) { onChange(settings.copy(digestOverdue = it)) }
                SwitchRow(tr("งานครบวันนี้", "Due today"), null, settings.digestDueToday) { onChange(settings.copy(digestDueToday = it)) }
                SwitchRow(tr("งานที่มีคนรอ", "Waiting tasks"), tr("งานที่ติด #รอ เรียงตามที่รอนานสุด", "Tasks tagged #รอ, longest wait first"), settings.digestWaiting) { onChange(settings.copy(digestWaiting = it)) }
                SwitchRow(tr("ทบทวนสัปดาห์", "Weekly review"), tr("ทุกวันอาทิตย์ 20:00", "Sundays at 20:00"), settings.weeklyReview) { onChange(settings.copy(weeklyReview = it)) }
            }
        }
        item { NagGroup(settings, tick, onChange) }
        item {
            PunchGroup(
                settings, tick, onChange,
                onLead = { m -> onChange(latest.copy(punchLeadMinutes = m)) },
                onOutDelay = { m -> onChange(latest.copy(punchOutDelayMinutes = m)) },
                onNightLead = { m -> onChange(latest.copy(punchNightLeadMinutes = m)) },
            )
        }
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
 * A minutes setting of the punch clock group: chips, or typed. A typed value is kept once the field is left (or Done,
 * or the box goes), and only from [min] to 600; anything else goes back to the one kept. [onTyped] must keep it with
 * the settings as they are then, so a value kept as the box goes never turns the switch back on.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MinutesPicker(
    label: String, presets: List<Int>, value: Int, min: Int, chip: (Int) -> String, onPick: (Int) -> Unit, onTyped: (Int) -> Unit,
) {
    val kept by rememberUpdatedState(value)
    fun shown(m: Int) = if (m in presets) "" else m.toString()
    Text(label, Modifier.padding(top = 6.dp), color = C.muted, fontSize = TS.caption)
    var typed by remember { mutableStateOf(shown(value)) }
    // The watch can change the value while this is open. One state throughout: the commit on dispose reads it.
    LaunchedEffect(value) { if (typed.toIntOrNull() != value) typed = shown(value) }
    var focused by remember { mutableStateOf(false) }
    fun commit() {
        val m = typed.toIntOrNull()
        if (m != null && m in min..PunchClock.MAX_MINUTES) {
            if (m != kept) onTyped(m)
        } else {
            typed = shown(kept)
        }
    }
    DisposableEffect(Unit) { onDispose { if (focused) commit() } }
    val focus = LocalFocusManager.current
    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        presets.forEach { m ->
            Chip(chip(m), m == value, {
                typed = ""
                onPick(m)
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
}

/**
 * "เตือนทาบบัตรเต็มจอ" (owner's mock version 5): the switch, then how long before a round to remind to punch in and how
 * long after its end to remind to punch out ([MinutesPicker]), with a lead of their own for night rounds ([NightLead]) between. Then "ลองเตือนตอนนี้" (owner's pick ก, 2026-12-21), what the
 * last plan could not read, and the look ahead: the shift calendar read and the rounds of the next 7 days, read off the
 * main thread as the plan reads them ([Scheduler.punchPreview]) whenever the switch, the lead, the delay or a permission changes
 * ([refresh]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PunchGroup(
    settings: NotifySettings, refresh: Int, onChange: (NotifySettings) -> Unit, onLead: (Int) -> Unit, onOutDelay: (Int) -> Unit,
    onNightLead: (Int) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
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
                val outDelay = PunchClock.outDelay(settings)
                MinutesPicker(
                    tr("เตือนเข้าก่อนเวลาเข้า", "Remind to punch in before the start"),
                    PunchClock.LEAD_PRESETS, lead, 1, PunchClock::leadLabel,
                    onPick = { onChange(settings.copy(punchLeadMinutes = it)) },
                    onTyped = onLead,
                )
                NightLead(settings, onChange, onNightLead)
                MinutesPicker(
                    tr("เตือนออกหลังเลิก", "Remind to punch out after the end"),
                    PunchClock.OUT_DELAY_PRESETS, outDelay, 0, PunchClock::outDelayLabel,
                    onPick = { onChange(settings.copy(punchOutDelayMinutes = it)) },
                    onTyped = onOutDelay,
                )
                val latest by rememberUpdatedState(settings)
                TryButton(tr("ลองเตือนตอนนี้", "Try it now")) { scope.launch(Dispatchers.IO) { Scheduler.punchTest(context, latest) } }
                // The channel is made first, so a new install does not read as turned down.
                val block = remember(refresh) {
                    PunchAlarm.ensureChannel(context)
                    PunchAlarm.tryBlock(context)
                }
                Text(
                    when (block) {
                        null -> tr("จอเตือนขึ้นใน 10 วินาที ล็อกจอรอดูได้", "The reminder comes up in 10 seconds; you can lock the screen and wait")
                        PunchAlarm.TryBlock.NOTIFICATIONS_OFF -> tr("ปิดแจ้งเตือนของแอปอยู่: จอเตือนไม่ขึ้นและไม่สั่น", "Notifications are off for the app: no reminder, no vibration")
                        PunchAlarm.TryBlock.CHANNEL_LOW -> tr(
                            "ช่องแจ้งเตือน “ทาบบัตร” ไม่ได้ตั้งให้เด้ง: ไม่ขึ้นเต็มจอและไม่สั่น",
                            "The “Punch clock” channel is not set to pop up: no full screen, no vibration",
                        )
                        PunchAlarm.TryBlock.NO_FULL_SCREEN -> tr("ยังไม่อนุญาตแสดงเต็มจอ: เตือนเด้งเป็นแถบบนจอแทน", "Full screen is not allowed: the reminder pops up as a banner instead")
                        PunchAlarm.TryBlock.NO_EXACT -> tr("ยังไม่อนุญาตเตือนตรงเวลา: อาจขึ้นช้ากว่า 10 วินาที", "Exact alarms are not allowed: it may come later than 10 seconds")
                    },
                    Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp),
                    color = if (block == null) C.muted else C.amber, fontSize = TS.caption, textAlign = TextAlign.Center,
                )
                PunchLastBox()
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
                // Null until read, and when the calendars cannot be read (the warning above says so).
                var preview by remember { mutableStateOf<PunchClock.Preview?>(null) }
                LaunchedEffect(lead, outDelay, settings.punchNightOn, settings.punchNightFrom, settings.punchNightTo, settings.punchNightLeadMinutes, refresh) { preview = withContext(Dispatchers.IO) { Scheduler.punchPreview(context, latest) } }
                preview?.let { PunchPreviewList(it) }
            }
        }
    }
}

/**
 * Night rounds reminded with a lead of their own (owner's pick, 2026-12-24, "Let me set"): a switch, off at first, then the
 * span a round has to start in to be a night one, set on the phone's clock, and that lead.
 */
@Composable
private fun NightLead(settings: NotifySettings, onChange: (NotifySettings) -> Unit, onTyped: (Int) -> Unit) {
    val context = LocalContext.current
    Box(Modifier.fillMaxWidth().height(1.dp).background(C.divider))
    SwitchRow(
        tr("เวรดึกเตือนคนละเวลา", "Night shifts at another time"),
        tr("นับเป็นดึกตามช่วงที่ตั้งเอง", "Night is the span you set"),
        settings.punchNightOn,
    ) { onChange(settings.copy(punchNightOn = it)) }
    if (settings.punchNightOn) {
        // The clock stays open over later changes, so what it picks goes into the settings as they are then.
        val latest by rememberUpdatedState(settings)
        Text(tr("เวรดึกคือรอบที่เริ่มระหว่าง", "A night shift starts between"), color = C.muted, fontSize = TS.caption)
        Row(Modifier.padding(top = 6.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            TimeBox(settings.punchNightFrom) { pickSystemTime(context, latest.punchNightFrom) { t -> onChange(latest.copy(punchNightFrom = t)) } }
            Text(tr("ถึง", "and"), color = C.text, fontSize = TS.body)
            TimeBox(settings.punchNightTo) { pickSystemTime(context, latest.punchNightTo) { t -> onChange(latest.copy(punchNightTo = t)) } }
        }
        MinutesPicker(
            tr("เวรดึก เตือนก่อนเวลาเข้า", "Night shift: remind before the start"),
            PunchClock.LEAD_PRESETS, PunchClock.nightLead(settings), 1, PunchClock::leadLabel,
            onPick = { onChange(settings.copy(punchNightLeadMinutes = it)) },
            onTyped = onTyped,
        )
    }
}

/** A time to tap, in the look of the typed minutes' box. */
@Composable
private fun TimeBox(time: LocalTime, onClick: () -> Unit) {
    Box(
        Modifier.width(80.dp).height(44.dp).clip(RoundedCornerShape(12.dp)).background(C.bg)
            .border(1.dp, C.cardBorder, RoundedCornerShape(12.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(hhmm(time), color = C.text, fontSize = TS.body) }
}

/** The mock's look ahead: a dot and the shift calendar read, then a row a round, its day bold and punch in in the accent. */
@Composable
private fun PunchPreviewList(p: PunchClock.Preview) {
    Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = 6.dp).size(10.dp).clip(CircleShape).background(if (p.shiftCalendars.isEmpty()) C.amber else C.lime))
        val line = PunchClock.foundLine(p)
        Text(
            buildAnnotatedString {
                append(line)
                p.shiftCalendars.forEach { name ->
                    val at = line.indexOf(name)
                    if (at >= 0) addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), at, at + name.length)
                }
            },
            Modifier.padding(start = 8.dp), color = C.text, fontSize = TS.body,
        )
    }
    Text(PunchClock.previewCaption(), Modifier.padding(top = 10.dp), color = C.muted, fontSize = TS.caption)
    Column(Modifier.padding(top = 8.dp, bottom = 12.dp)) {
        Divider()
        if (p.rows.isEmpty()) Text(PunchClock.previewEmpty(), Modifier.padding(vertical = 8.dp), color = C.muted, fontSize = TS.caption)
        p.rows.forEach { r ->
            Column(Modifier.padding(vertical = 8.dp)) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(PunchClock.rowDay(r)) }
                        append(" ")
                        withStyle(SpanStyle(color = C.accent)) { append(PunchClock.rowIn(r)) }
                        append(" ")
                        val out = PunchClock.rowOut(r)
                        val time = out.indexOfFirst(Char::isDigit)
                        if (PunchClock.delayed(r) && time >= 0) {
                            append(out.substring(0, time))
                            withStyle(SpanStyle(color = C.lime)) { append(out.substring(time)) }
                        } else {
                            append(out)
                        }
                    },
                    color = C.text, fontSize = TS.body,
                )
                Text(PunchClock.rowSources(r), color = C.muted, fontSize = TS.caption)
            }
            Divider()
        }
    }
}

/**
 * What happened to the last punch reminder or try ([PunchLog.summary], owner's pick ข, 2026-12-21): its outcome, then
 * when it was set for and came, and the phone's state that decides whether it comes up. Read again every 2 seconds while
 * shown, so a try's steps come in as they happen. Nothing shows before the first reminder or try.
 */
@Composable
private fun PunchLastBox() {
    val context = LocalContext.current
    var summary by remember { mutableStateOf<PunchLog.Summary?>(null) }
    LaunchedEffect(Unit) {
        while (true) {
            summary = withContext(Dispatchers.IO) { PunchLog.summary(PunchLog.entries(context)) }
            kotlinx.coroutines.delay(2000)
        }
    }
    val s = summary ?: return
    Column(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).clip(RoundedCornerShape(8.dp))
            .background(if (s.bad) C.amberSoft else C.limeSoft).padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        val ink = if (s.bad) C.amber else C.text
        Text(s.title, color = ink, fontSize = TS.caption, fontWeight = FontWeight.SemiBold)
        s.lines.forEach { Text(it, color = ink, fontSize = TS.caption) }
    }
}

/**
 * "เตือนงานค้าง" (owner's "Ok" to the mock, 2027-01-02): the switch, how many times on a day off, a day with work and a day
 * a night shift ended, when it comes next, and "ลองเตือนตอนนี้".
 */
@Composable
private fun NagGroup(settings: NotifySettings, refresh: Int, onChange: (NotifySettings) -> Unit) {
    val context = LocalContext.current
    Card {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            SwitchRow(tr("เตือนงานค้าง", "Unfinished work"), tr("ไพ่ทีละใบ มือถือและนาฬิกา", "One card at a time, phone and watch"), settings.nagOn) { onChange(settings.copy(nagOn = it)) }
            if (!settings.nagOn) return@Column
            CountRow(tr("วันหยุด", "Day off"), NagPlan.DayKind.OFF, settings.nagOffDay, NagPlan.MAX_OFF) { onChange(settings.copy(nagOffDay = it)) }
            CountRow(tr("วันทำงานหรือมีเวร", "Work or a shift"), NagPlan.DayKind.WORK, settings.nagWorkDay, NagPlan.MAX_WORK) { onChange(settings.copy(nagWorkDay = it)) }
            CountRow(tr("วันลงเวรดึก", "After a night shift"), NagPlan.DayKind.NIGHT, settings.nagNightDay, NagPlan.MAX_WORK) { onChange(settings.copy(nagNightDay = it)) }
            Divider()
            val latest by rememberUpdatedState(settings)
            var read by remember { mutableStateOf(false) }
            var unread by remember { mutableStateOf(false) }
            var next by remember { mutableStateOf<Pair<NagPlan.Ring, String?>?>(null) }
            LaunchedEffect(settings.nagCounts, refresh) {
                withContext(Dispatchers.IO) { Scheduler.nagPreview(context, latest) }.let { next = it.ring?.to(it.work); unread = !it.read }
                read = true
            }
            Column(Modifier.padding(vertical = 12.dp)) {
                Text(tr("เตือนครั้งหน้า", "Next reminder"), color = C.muted, fontSize = TS.caption)
                val ring = next?.first
                Text(
                    when {
                        ring != null -> nagWhen(ring)
                        read -> tr("ไม่มีในสัปดาห์นี้", "None this week")
                        else -> ""
                    },
                    color = C.text, fontSize = TS.title, fontWeight = FontWeight.SemiBold,
                )
                ring?.after?.let { end ->
                    val name = next?.second ?: tr("งาน", "work")
                    Text(tr("หลังเลิก $name ${hhmm(end.time)}", "After $name ends at ${hhmm(end.time)}"), color = C.muted, fontSize = TS.caption)
                }
                Text(tr("ตอบไพ่แล้ว วันนั้นไม่เตือนอีก", "Once you answer, no more that day"), color = C.muted, fontSize = TS.caption)
                if (unread) Text(tr("อ่านปฏิทินไม่ได้ อาจเตือนระหว่างเวร", "The calendar cannot be read, so it may come up during a shift"), color = C.amber, fontSize = TS.caption)
            }
            var tried by remember { mutableStateOf(false) }
            TryButton(tr("ลองเตือนตอนนี้", "Try it now")) {
                Scheduler.nagTest(context)
                tried = true
            }
            val open = remember(refresh) { NagAlarm.canShow(context) }
            Text(
                when {
                    !open -> tr("แจ้งเตือน “เตือนงานค้าง” ปิดอยู่ หรือไม่ได้ตั้งให้เด้ง", "The “Unfinished work” notifications are off or not set to pop up")
                    !PunchAlarm.canFullScreen(context) -> tr("ยังไม่อนุญาตแสดงเต็มจอ: จะเด้งเป็นแถบแทน", "Full screen is not allowed: it pops up as a banner instead")
                    tried -> tr("ขึ้นใน ${NagAlarm.TEST_SECONDS} วินาที ล็อกจอรอดูได้", "Comes up in ${NagAlarm.TEST_SECONDS} seconds; you can lock the screen and wait")
                    else -> tr("ตอบไพ่ตอนลองไม่ถูกบันทึก", "Answers during a try are not saved")
                },
                Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 12.dp),
                color = if (open) C.muted else C.amber, fontSize = TS.caption, textAlign = TextAlign.Center,
            )
        }
    }
}

/** "วันนี้ ราว 17:30", "พรุ่งนี้ ราว 10:00" or the weekday. */
private fun nagWhen(ring: NagPlan.Ring): String {
    val today = LocalDate.now()
    val day = when (ring.at.date) {
        today -> tr("วันนี้", "Today")
        today.plusDays(1) -> tr("พรุ่งนี้", "Tomorrow")
        else -> ring.at.date.format(SHORT_DATE)
    }
    return day + tr(" ราว ", " around ") + hhmm(ring.at.time)
}

/** One kind of day: when it rings, and how many times, picked from a small menu. */
@Composable
private fun CountRow(title: String, kind: NagPlan.DayKind, count: Int, max: Int, onPick: (Int) -> Unit) {
    fun times(n: Int) = if (n == 0) tr("ไม่เตือน", "Off") else tr("$n ครั้ง", if (n == 1) "once" else "$n times")
    var open by remember { mutableStateOf(false) }
    Divider()
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = C.text, fontSize = TS.body)
            if (count > 0) Text(NagPlan.timesLine(kind, count), color = C.muted, fontSize = TS.caption)
        }
        Box {
            Box(
                Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, C.control, RoundedCornerShape(12.dp))
                    .clickable { open = true }.padding(horizontal = 14.dp, vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) { Text(times(count), color = C.text, fontSize = TS.body) }
            DropdownMenu(open, { open = false }, containerColor = C.raised) {
                (0..max).forEach { n ->
                    DropdownMenuItem({ Text(times(n), color = if (n == count) C.accentText else C.text, fontSize = TS.body) }, {
                        open = false
                        onPick(n)
                    })
                }
            }
        }
    }
}

/** The mock's "ลองเตือนตอนนี้": outlined in the accent, full width. */
@Composable
private fun TryButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(50)).border(1.dp, C.accent, RoundedCornerShape(50))
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = C.accent, fontSize = TS.body, fontWeight = FontWeight.SemiBold) }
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
