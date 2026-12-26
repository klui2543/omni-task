@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.omnitask.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import app.omnitask.widget.WidgetLog
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.delay
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.omnitask.model.ObsidianSync
import app.omnitask.model.TaskAsk
import app.omnitask.model.Lang
import app.omnitask.model.UrgentRule
import app.omnitask.model.tr

enum class Screen(private val th: String, private val en: String, val icon: ImageVector) {
    FOCUS("โฟกัส", "Focus", Ic.focus),
    TASKS("งาน", "Tasks", Ic.tasks),
    PROJECTS("โปรเจกต์/ลิสต์", "Projects/Lists", Ic.folder),
    AI("ผู้ช่วย", "Assistant", Ic.spark),
    /** The bottom bar's Settings tab; the side rail opens Settings from its menu, so it leaves this one out. */
    MORE("ตั้งค่า", "Settings", Ic.gear),
    ;

    val label get() = tr(th, en)
}

@Composable
fun OmniTaskApp(vm: TaskViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    // Each calendar's colour and label, read once (see CalendarStyles).
    CalendarStyles.load(LocalContext.current)
    NewLook.load(LocalContext.current)
    SlimMode.load(LocalContext.current)
    ReviewMode.load(LocalContext.current)
    DayFillMode.load(LocalContext.current)
    LookAheadMode.load(LocalContext.current)
    val pickVault = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) vm.setVault(uri)
    }

    if (state.vault == null) {
        Welcome(onPick = { pickVault.launch(null) })
        return
    }

    // Slim mode opens on Tasks (see Places); otherwise on Focus, as always.
    var screen by rememberSaveable { mutableStateOf(Places.start(SlimMode.on)) }
    var notifyOpen by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var editingKey by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    var adding by remember { mutableStateOf<QuickAddRequest?>(null) }
    // A new sheet for each task a widget opens, so a question left open in the sheet before never acts on this task.
    var sheetTurn by remember { mutableIntStateOf(0) }
    var bookmarksOpen by rememberSaveable { mutableStateOf(false) }

    // Holding + records tasks by voice; the mic is asked for the first time.
    val voice by vm.voice.collectAsStateWithLifecycle()
    val micContext = LocalContext.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.startVoice() else vm.showMessage(tr("ต้องอนุญาตไมค์ก่อน ถึงจะจดด้วยเสียงได้", "Allow the microphone to note tasks by voice"))
    }
    fun startVoice() {
        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
        if (voice.recording != null) return
        val granted = micContext.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted) vm.startVoice() else askMic.launch(android.Manifest.permission.RECORD_AUDIO)
    }

    // The settings pages are drawn alone, in place of the tabs and their sheets (the frames and emoji page is drawn over them). What a
    // widget asks for closes them first, or quick add or the calendar would wait behind them.
    fun leavePages() {
        if (state.month != null) vm.requestMonth(null)
        notifyOpen = false
        settingsOpen = false
    }

    // Slim mode switched on, or the app opened again on a page slim mode hides: Tasks instead (see Places.settle).
    // The assistant's page, opened by hand (a widget's button, Settings, quick add), stays open, also when the phone
    // is unfolded and the page is made again.
    var slimBefore by rememberSaveable { mutableStateOf(SlimMode.on) }
    LaunchedEffect(SlimMode.on) {
        screen = Places.settle(screen, SlimMode.on, switchedOn = SlimMode.on && !slimBefore)
        slimBefore = SlimMode.on
    }
    // Slim mode hides the today page, which plans the day: the plan is still made and kept (the lock card, the
    // reminder at a taken slot), without the page (see DayPlanKeeper).
    if (DayFillMode.on && Places.keepsPlan(screen, SlimMode.on)) DayPlanKeeper(state, vm)

    // A widget or shortcut asked for quick add (or the assistant): open it once, then clear the request.
    LaunchedEffect(state.quickAdd) {
        state.quickAdd?.let { r ->
            leavePages()
            // A widget's mic records as holding + does, with the app's own recorder (owner picked ก, 2 Nov).
            // The widget's assistant button opens the assistant, in slim mode too (only the tabs are hidden).
            if (r.assistant) screen = Screen.AI else if (r.voice) startVoice() else adding = r
            vm.requestQuickAdd(null)
        }
    }

    // The month widget asked for the calendar: go to the Tasks tab, whose calendar takes the day.
    LaunchedEffect(state.calendarDay) {
        if (state.calendarDay != null) {
            leavePages()
            screen = Screen.TASKS
        }
    }

    // The overdue widget's head asked for the list: go to the Tasks tab, which shows it and clears the request.
    LaunchedEffect(state.overdueAsk) {
        if (state.overdueAsk) {
            leavePages()
            editingKey = null
            bookmarksOpen = false
            screen = Screen.TASKS
        }
    }

    // A row of the overdue widget asked for its task. It opens from the kept copy at once, and is looked up again when
    // the notes are read: a line added on another device since would leave the sheet on the task that took its place.
    LaunchedEffect(state.taskAsk, state.allTasks, state.parked, state.tasksRead, state.loading) {
        // The state as it is now, not as it was drawn: a title being typed is written as the sheet moves, just before this.
        val now = vm.state.value
        val ask = now.taskAsk ?: return@LaunchedEffect
        val settled = now.tasksRead && !now.loading
        val found = ask.find(now.allTasks + now.parked)
        fun gone() = tr("ไม่พบงานนี้แล้ว อาจเสร็จหรือถูกย้ายไป", "This task is no longer there. It may be done or moved.")
        when {
            ask.shown == null -> {
                if (found != null) {
                    leavePages()
                    bookmarksOpen = false
                    sheetTurn++
                    editingKey = found.key
                    vm.requestTask(if (settled) null else TaskAsk(found.key, found.raw, shown = found.key))
                } else if (settled) {
                    vm.showMessage(gone())
                    vm.requestTask(null)
                }
            }
            // Closed, or another task opened from it, meanwhile: nothing left to follow.
            editingKey != ask.shown -> vm.requestTask(null)
            found != null -> {
                editingKey = found.key
                vm.requestTask(if (settled) null else TaskAsk(found.key, found.raw, shown = found.key))
            }
            // Gone from the notes: closed, rather than left on the task that now stands on its line.
            else -> {
                editingKey = null
                vm.showMessage(gone())
                vm.requestTask(null)
            }
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    LaunchedEffect(state.deleted) {
        state.deleted?.let { d ->
            vm.clearDeleted()
            val r = snackbar.showSnackbar(tr("ลบ \"${d.title}\" แล้ว", "Deleted \"${d.title}\""), actionLabel = tr("เลิกทำ", "Undo"), duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) vm.undoDelete(d)
        }
    }

    LaunchedEffect(state.archived) {
        state.archived?.let { d ->
            vm.clearArchived()
            val r = snackbar.showSnackbar(tr("ย้าย \"${d.title}\" เข้าคลังแล้ว", "Archived \"${d.title}\""), actionLabel = tr("เลิกทำ", "Undo"), duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) vm.undoArchive(d)
        }
    }

    LaunchedEffect(state.swapped) {
        state.swapped?.let { u ->
            val text = if (u.toEvent) tr("เปลี่ยน \"${u.title}\" เป็นนัดแล้ว", "\"${u.title}\" is now an event") else tr("เปลี่ยน \"${u.title}\" เป็นงานแล้ว", "\"${u.title}\" is now a task")
            val r = snackbar.showSnackbar(text, actionLabel = tr("เลิกทำ", "Undo"), duration = SnackbarDuration.Short)
            // Cleared only after the snackbar closes: clearing first would restart this effect and cancel it.
            vm.clearSwapped()
            if (r == SnackbarResult.ActionPerformed) u.undo()
        }
    }

    // A move made in Ygdrasil: what moved, that the secretary was told, and a way back.
    LaunchedEffect(state.moved) {
        state.moved?.let { u ->
            val r = snackbar.showSnackbar(u.text, actionLabel = u.undo?.let { tr("เลิกทำ", "Undo") }, duration = SnackbarDuration.Long)
            vm.clearMoved()
            if (r == SnackbarResult.ActionPerformed) u.undo?.invoke()
        }
    }

    // The frames and emoji page, from the month widget or the calendar's pencil, is drawn over the tabs at the end of
    // this function, which stay where they are: leaving them made the Tasks tab start again from nothing when the page
    // closed, and in the owner's clip (2026-12-22) the calendar did not come back. It goes before the pages below.
    val monthAsk = state.month
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    WidgetLog.attach(LocalContext.current)
    LaunchedEffect(monthAsk) {
        WidgetLog.add("month page: request is now ${monthAsk?.let { "${it.day} pick=${it.pick}" } ?: "none"}")
        if (monthAsk != null) {
            notifyOpen = false
            settingsOpen = false
            // The Tasks tab is under the page, so closing it lands on a tab that was already there.
            screen = Screen.TASKS
            focus.clearFocus()
        }
    }

    if (notifyOpen) {
        NotifySettingsScreen(state.notify, vm::setNotify, vm::calendarChanged) { notifyOpen = false }
        return
    }

    if (settingsOpen) {
        // Reload after a language switch, so text the view model keeps (like the assistant's insight card) follows it.
        SettingsScreen(
            profile = state.profile, onSleepTimes = vm::setSleepTimes, onLanguageChange = vm::reload,
            archive = ArchiveSettings(state.archiveDays, state.askOnDone, vm::setArchiveDays, vm::setAskOnDone),
            calendars = CalendarChoices(state.calendars, state.hiddenCalendars, vm::setCalendarShown, vm::calendarChanged),
            drive = DriveSettings(state.drive, vm::connectDrive, vm::driveSignInShown, vm::driveSignedIn, vm::confirmDrive, vm::disconnectDrive, vm::putBackClash, vm::dismissClash),
            ai = AiSettings(state.ai, vm::setAiKey, vm::testAiKey, vm::setAutoBrief),
            urgent = { UrgentGroup(state.urgentRule, vm::setUrgentRule) },
            notifyLink = { NotifyLink { notifyOpen = true } },
            claudeRows = { ClaudeSettingsRows(vm) },
                            timeWords = { TimeWordsGroup(state.timeWords, vm::setTimeWords) },
        ) { settingsOpen = false }
        return
    }

    // Back leads to the page the app opens on: Focus, or Tasks in slim mode.
    val home = Places.back(screen, SlimMode.on)
    BackHandler(enabled = home != null) { home?.let { screen = it } }

    val config = LocalConfiguration.current
    val width = config.screenWidthDp
    val wide = width >= WIDE_DP
    val twoPane = width >= TWO_PANE_DP
    // The unfolded Find N is wide but close to square: its menu stays in the bottom bar, as when folded, and only an
    // opened task sits beside the page. Tablets and landscape (a wider shape) keep the rail on the left.
    val rail = wide && maxOf(width, config.screenHeightDp).toFloat() / minOf(width, config.screenHeightDp).coerceAtLeast(1) > SQUARE_RATIO
    val open: (app.omnitask.model.Task) -> Unit = { editingKey = it.key }
    // On a phone the menu's items live in the Settings tab on the bottom bar, where the thumb reaches; the rail layout keeps the menu at the top.
    val menu: @Composable () -> Unit = {
        if (rail) AppMenu(
            urgentRule = state.urgentRule,
            onUrgent = vm::setUrgentRule,
            onNotify = { notifyOpen = true },
            onSettings = { settingsOpen = true },
            onReload = vm::reload,
            onObsidian = vm::openObsidianNow,
            obsidian = ObsidianSync.lastText(state.obsidianAt, System.currentTimeMillis()),
            onVault = { pickVault.launch(state.vault) },
        )
    }

    // A task just opened from a widget is followed by its line, not its place, from the very frame the notes are read:
    // for one frame the place could hold another task, and a title being typed would be written on the wrong one.
    val asked = state.taskAsk?.takeIf { it.shown != null && it.shown == editingKey }
    val editing = if (asked != null) asked.find(state.allTasks + state.parked) else state.allTasks.firstOrNull { it.key == editingKey } ?: state.parked.firstOrNull { it.key == editingKey }

    val fullPage = remember { mutableIntStateOf(0) }
    // The task view before a slide back from the secretary began (in a list, since null is a view: the list).
    val layoutBefore = remember { mutableStateOf<List<Mode?>?>(null) }
    // On a phone the bottom bar floats over the page: full pages (the mind map) keep their own controls above it.
    // The new look leaves the assistant line out: the secretary has its own tab instead. Slim mode leaves it out too.
    val askShown = Places.askLine(screen, SlimMode.on, NewLook.on)
    // Slim mode on a phone has no bottom bar: one floating button opens the tray (SlimTray), and lists leave room for it.
    val trayHooks = remember { TrayHooks() }.takeIf { SlimMode.on && !rail }
    val dockHeight = if (trayHooks != null) SLIM_TRAY_CLEARANCE else DOCK_HEIGHT + 1.dp + if (askShown) ASK_HEIGHT else 0.dp
    val dock = if (rail || fullPage.intValue > 0) 0.dp else dockHeight + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val content: @Composable () -> Unit = {
        CompositionLocalProvider(LocalFullPage provides fullPage, LocalDockClearance provides dock, LocalTrayHooks provides trayHooks) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                if (state.loading) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = C.accent, trackColor = C.bg)
                } else {
                    Box(Modifier.height(2.dp))
                }
                // The punch reminder cannot open full screen: one tap to the permission's page.
                PunchPermStrip()
                // A newer Omni in Download: one tap installs it.
                UpdateStrip()
                // The notes on this phone are old, or what came in after a sync; Obsidian opens on the tap only.
                ObsidianStrip(state.obsidianStrip, onOpen = vm::openObsidianNow, onCheck = vm::checkObsidian, onHide = vm::hideObsidianStrip)
                // On wide screens reading columns stay a comfortable width; the views (Kanban, Gantt, calendar) use it all.
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    // The task views (Kanban, Gantt, calendar) use all of it; the task list sets its own reading width, and the secretary beside it its own.
                    Box(Modifier.widthIn(max = if (screen == Screen.TASKS || screen == Screen.AI) Dp.Unspecified else 760.dp)) {
                    when (screen) {
                        Screen.FOCUS -> PullToReload(state.loading, vm::pullRefresh) {
                            FocusScreen(
                                state, vm, open, menu,
                                onSettings = { if (rail) settingsOpen = true else screen = Screen.MORE },
                                onAsk = { if (NewLook.on) vm.deskType(it) else vm.askAi(it); screen = Screen.AI },
                                onSecretary = { screen = Screen.AI },
                            )
                        }
                        // Side by side, so a swipe between them moves the two real pages together (see SidePages).
                        Screen.TASKS, Screen.AI -> SidePages(
                            secretary = screen == Screen.AI, toSecretary = NewLook.on, ready = state.tasksRead, day = state.today,
                            // The way back lands on the calendar, which must be what slides in; if it goes back, the old look keeps the view it had.
                            onStart = { toSecretary -> if (!toSecretary) { if (!NewLook.on) layoutBefore.value = listOf(state.tasksLayout); vm.setTasksLayout(Mode.CALENDAR, keep = false) } },
                            onStay = { layoutBefore.value?.let { vm.setTasksLayout(it.single(), keep = false) }; layoutBefore.value = null },
                            onTurn = { toSecretary -> layoutBefore.value = null; screen = if (toSecretary) Screen.AI else Screen.TASKS },
                            // In slim mode no tab leads to Settings, so Tasks carries the gear, and on the side rail the
                            // menu (vault folder, reload) that Focus carries otherwise.
                            tasksPage = {
                                PullToReload(state.loading, vm::pullRefresh) {
                                    val toSettings: () -> Unit = { if (rail) settingsOpen = true else screen = Screen.MORE }
                                    TasksScreen(
                                        state, vm, open,
                                        onSettings = toSettings.takeIf { Places.gearOnTasks(SlimMode.on) },
                                        menu = if (Places.menuOnTasks(SlimMode.on)) menu else null,
                                    )
                                }
                            },
                            // The new look's secretary answers by rules and hands the rest to Claude; the old one is the Gemini chat.
                            secretaryPage = {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                    Box(Modifier.widthIn(max = 760.dp)) {
                                        if (NewLook.on) DeskScreen(state, vm, open, onSettings = { if (rail) settingsOpen = true else screen = Screen.MORE })
                                        else AssistantScreen(state, vm, open, onSettings = { if (rail) settingsOpen = true else screen = Screen.MORE })
                                    }
                                }
                            },
                        )
                        Screen.PROJECTS -> PullToReload(state.loading, vm::pullRefresh) { ProjectsScreen(state, vm, open) }
                        // The Settings tab: the settings, with the assistant, notifications, urgency and the vault around them.
                        Screen.MORE -> SettingsScreen(
                            profile = state.profile, onSleepTimes = vm::setSleepTimes, onLanguageChange = vm::reload,
                            archive = ArchiveSettings(state.archiveDays, state.askOnDone, vm::setArchiveDays, vm::setAskOnDone),
                            calendars = CalendarChoices(state.calendars, state.hiddenCalendars, vm::setCalendarShown, vm::calendarChanged),
                            drive = DriveSettings(state.drive, vm::connectDrive, vm::driveSignInShown, vm::driveSignedIn, vm::confirmDrive, vm::disconnectDrive, vm::putBackClash, vm::dismissClash),
                            ai = AiSettings(state.ai, vm::setAiKey, vm::testAiKey, vm::setAutoBrief),
                            head = {
                                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    SettingsLinks(onAssistant = { screen = Screen.AI }, onNotify = { notifyOpen = true })
                                    UrgentGroup(state.urgentRule, vm::setUrgentRule)
                                }
                            },
                            tail = { VaultLinks(ObsidianSync.lastText(state.obsidianAt, System.currentTimeMillis()), onReload = vm::reload, onVault = { pickVault.launch(state.vault) }, onObsidian = vm::openObsidianNow) },
                            urgent = { UrgentGroup(state.urgentRule, vm::setUrgentRule) },
                            notifyLink = { NotifyLink { notifyOpen = true } },
                            claudeRows = { ClaudeSettingsRows(vm) },
                            timeWords = { TimeWordsGroup(state.timeWords, vm::setTimeWords) },
                        )
                    }
                    }
                }
            }
        }
    }
    // On a phone the assistant opens from the line on the bottom bar; on the side rail it floats at the bottom corner.
    // A page that fills the screen (the project mind map) hides it and the bottom bar ([FullPage]).
    val assistantButton: @Composable (Modifier) -> Unit = { m ->
        if (Places.assistantButton(screen, SlimMode.on) && fullPage.intValue == 0) {
            Box(
                m.size(56.dp).clip(RoundedCornerShape(18.dp)).background(if (C.calm) C.raised else C.accentSoft)
                    .border(1.dp, if (C.calm) C.control else C.accentLine, RoundedCornerShape(18.dp)).clickable { screen = Screen.AI },
                contentAlignment = Alignment.Center,
            ) { Icon(Ic.spark, tr("ผู้ช่วย", "Assistant"), tint = C.accentText, modifier = Modifier.size(24.dp)) }
        }
    }
    // Room above the bottom bar for what pops up over the lists.
    val popupLift = (if (fullPage.intValue > 0) 0.dp else dockHeight) + 12.dp

    // An opened task beside the page (wide screens), under the same close button as the sheet.
    val editPane: @Composable () -> Unit = {
        if (wide && twoPane && editing != null) {
            Box(Modifier.width(400.dp).fillMaxHeight().background(C.card).statusBarsPadding()) {
                CompositionLocalProvider(LocalPane provides true) {
                    key(sheetTurn) { EditSheet(editing, state, vm, onDismiss = { editingKey = null }, onOpen = open) }
                }
            }
        }
    }

    if (rail) {
        // Landscape or tablet: the nav becomes a rail on the left and an opened task sits on the right.
        // Room at the end of the lists for the assistant button floating at the bottom corner.
        CompositionLocalProvider(LocalNavClearance provides 76.dp) {
            Row(Modifier.fillMaxSize().background(C.bg).windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))) {
                NavRail(screen, Places.rail(SlimMode.on), onAdd = { adding = QuickAddRequest() }, onVoice = ::startVoice) { screen = it }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    content()
                    assistantButton(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 18.dp, bottom = 18.dp))
                    SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 84.dp)) {
                        Snackbar(it, containerColor = C.raised, contentColor = C.text, shape = RoundedCornerShape(14.dp))
                    }
                    state.finished?.let { t -> FinishedBar(t, state.archiveDays, state.ticked, vm, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 84.dp)) }
                        ?: state.ticked.lastOrNull()?.let { u -> TickBar(u, state.ticked.size - 1, vm, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 84.dp)) }
                }
                editPane()
            }
        }
    } else {
        // The lists end clear of the bottom bar, which is taller while the assistant line shows.
        CompositionLocalProvider(LocalNavClearance provides dockHeight + 16.dp) {
        Row(Modifier.fillMaxSize().background(C.bg).then(if (wide) Modifier.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)) else Modifier)) {
            Box(Modifier.weight(1f).fillMaxHeight()) {
                content()
                if (fullPage.intValue == 0) {
                    if (trayHooks != null) SlimTray(trayHooks, onAdd = { adding = QuickAddRequest() }, onVoice = ::startVoice, onBookmarks = { bookmarksOpen = true }, unseen = state.bookmarks.count { !it.isSeen }, modifier = Modifier.align(Alignment.BottomEnd), keepClear = trayHooks.foot)
                    else DockNav(
                        selected = screen, spots = Places.dock(SlimMode.on, NewLook.on), showAsk = askShown,
                        onSelect = { screen = it }, onAdd = { adding = QuickAddRequest() }, onVoice = ::startVoice, onAsk = { vm.askAi(it); screen = Screen.AI },
                        presets = askPresets(state, vm),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
                SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = popupLift)) {
                    Snackbar(it, containerColor = C.raised, contentColor = C.text, shape = RoundedCornerShape(14.dp))
                }
                state.finished?.let { t ->
                    FinishedBar(t, state.archiveDays, state.ticked, vm, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = popupLift))
                } ?: state.ticked.lastOrNull()?.let { u ->
                    TickBar(u, state.ticked.size - 1, vm, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = popupLift))
                }
            }
            editPane()
        }
        }
    }

    // Sheets and dialogs are windows of their own, which would draw above the page; they wait for it to close.
    if (monthAsk == null) {
    if (editing != null && !(wide && twoPane)) {
        key(sheetTurn) { EditSheet(editing, state, vm, onDismiss = { editingKey = null }, onOpen = open) }
    }
    // Waits for the tasks to load, so opening from the notification never shows an empty deck first.
    if (state.askStuck && state.tasks.isNotEmpty()) StuckDeck(state, vm, onOpen = open) { vm.requestStuck(false) }
    // Lists become plain folders (owner's pick, 2026-10-28, way ก); the notes change only when the owner says so here.
    if (state.lists.isNotEmpty() && !state.listsLater && state.vault != null) {
        AlertDialog(
            onDismissRequest = { vm.listsToFoldersLater() },
            containerColor = C.raised,
            title = { Text(tr("เปลี่ยน List เป็นโฟลเดอร์", "Turn lists into folders")) },
            text = {
                Text(
                    state.lists.joinToString(", ") { l -> tr("${l.name} ${state.itemsOf(l).count { !it.todayCopy }} งาน", "${l.name} ${state.itemsOf(l).count { !it.todayCopy }} tasks") } + "\n" +
                        tr(
                            "งานอยู่ในโน้ตเดิม ไม่ย้ายไฟล์\nแท็กหมวดเก่าเปลี่ยนเป็นแท็กโฟลเดอร์\nหัวโน้ตที่บอกว่าเป็น List ถูกเอาออก",
                            "Tasks stay in their notes\nOld category tags become folder tags\nThe list header is taken out of the notes",
                        ),
                    color = C.text2,
                )
            },
            confirmButton = { TextButton(onClick = { vm.listsToFoldersLater(); vm.listsToFolders() }) { Text(tr("เปลี่ยนเลย", "Change now"), color = C.accentText) } },
            dismissButton = { TextButton(onClick = { vm.listsToFoldersLater() }) { Text(tr("ยังก่อน", "Not yet"), color = C.text2) } },
        )
    }
    state.pendingImage?.let { AttachChoiceDialog(it, vm::resolvePendingImage) }
    state.crash?.let { report -> CrashDialog(report, onDismiss = vm::dismissCrash) }
    state.closingParent?.let { parent ->
        val left = state.subtasksOf(parent).count { it.isOpen }
        AlertDialog(
            onDismissRequest = { vm.closeParent(null) },
            containerColor = C.raised,
            title = { Text(tr("ยังมีงานย่อยค้าง $left งาน", "$left subtasks are still open")) },
            text = { Text(tr("ติ๊กงานย่อยที่เหลือให้เสร็จไปด้วยไหม", "Tick the remaining subtasks as done too?"), color = C.text2) },
            confirmButton = { TextButton(onClick = { vm.closeParent(true) }) { Text(tr("ติ๊กทั้งหมด", "Tick all"), color = C.accent) } },
            dismissButton = {
                Row {
                    TextButton(onClick = { vm.closeParent(null) }) { Text(tr("ยกเลิก", "Cancel"), color = C.text2) }
                    TextButton(onClick = { vm.closeParent(false) }) { Text(tr("เฉพาะงานแม่", "Only this task"), color = C.text2) }
                }
            },
        )
    }
    adding?.let { r ->
        QuickAddSheet(state, vm, r.voice, r.status, r.text, r.link, onAskAssistant = { vm.askAi(it); screen = Screen.AI }) { adding = null }
    }
    if (bookmarksOpen) BookmarksSheet(state, vm) { bookmarksOpen = false }
    VoiceSheet(voice, vm)
    }
    // Over the tabs, with a solid back; an empty touch handler on the top sibling keeps taps from reaching what is under it.
    monthAsk?.let { r ->
        Box(
            Modifier.fillMaxSize().background(C.bg).pointerInput(Unit) { },
        ) {
            MonthScreen(r, state) { day ->
                WidgetLog.add("month page: closed at $day")
                vm.requestCalendar(day); vm.requestMonth(null)
            }
        }
    }
}

/**
 * Asked once a task is ticked done: move it to the archive note, delete it, or leave it ticked. It goes
 * away on its own after a while, which leaves the task as it is (the daily sweep archives it later).
 */
@Composable
private fun FinishedBar(task: app.omnitask.model.Task, archiveDays: Int, ticked: List<TaskViewModel.UndoStep>, vm: TaskViewModel, modifier: Modifier = Modifier) {
    // Its "เลิกทำ" is the newest tick in the bar, and only when that tick is this task (a tick on Ygdrasil is not in the bar).
    val canUndo = ticked.lastOrNull()?.let { it.kind == TaskViewModel.UndoStep.Kind.DONE && it.title == task.title } == true
    val left = remember(task.raw) { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(task.raw) {
        left.animateTo(0f, androidx.compose.animation.core.tween(UNDO_BAR_MS.toInt(), easing = androidx.compose.animation.core.LinearEasing))
        vm.clearFinished()
    }
    Column(
        modifier.padding(horizontal = 12.dp).widthIn(max = 520.dp).fillMaxWidth()
            .clip(RoundedCornerShape(14.dp)).background(C.raised).border(1.dp, C.cardBorder, RoundedCornerShape(14.dp))
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
    ) {
        Text(tr("เสร็จแล้ว: ${task.title}", "Done: ${task.title}"), color = C.text, fontSize = TS.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            if (archiveDays > 0) tr("ถ้าไม่เลือก จะย้ายเข้าคลังเองหลัง $archiveDays วัน", "If left, it moves to the archive after $archiveDays days")
            else tr("เก็บเข้าคลัง หรือลบออกจากโน้ตเลยไหม", "Archive it, or delete it from the note?"),
            Modifier.padding(top = 2.dp), color = C.muted, fontSize = TS.caption,
        )
        if (canUndo && ticked.size > 1) Text(tr("เลิกทำได้อีก ${ticked.size - 1} งานก่อนหน้า", "${ticked.size - 1} more before it"), color = C.muted, fontSize = TS.caption)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            if (canUndo) TextButton(onClick = vm::undoTick) { Text(tr("เลิกทำ", "Undo"), color = C.accent) }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = vm::clearFinished) { Text(tr("ไว้ก่อน", "Keep"), color = C.text2) }
            TextButton(onClick = { vm.resolveFinished(archive = false) }) { Text(tr("ลบ", "Delete"), color = C.red) }
            TextButton(onClick = { vm.resolveFinished(archive = true) }) { Text(tr("เก็บเข้าคลัง", "Archive"), color = C.accent) }
        }
        Box(Modifier.fillMaxWidth(left.value).height(3.dp).background(C.accent.copy(alpha = 0.6f)))
    }
}

/** How long the undo bar (and the "archive or delete?" bar that carries it) stays, owner's pick 2026-10-27. */
private const val UNDO_BAR_MS = 30_000L

/**
 * After a tick anywhere but Ygdrasil: what was ticked, and "เลิกทำ" for 30 seconds. Several ticks in a row go back one
 * at a time, newest first; [more] says how many wait behind this one. A thin line shows the time left.
 */
@Composable
private fun TickBar(step: TaskViewModel.UndoStep, more: Int, vm: TaskViewModel, modifier: Modifier = Modifier) {
    val left = remember(step) { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(step) {
        left.animateTo(0f, androidx.compose.animation.core.tween(UNDO_BAR_MS.toInt(), easing = androidx.compose.animation.core.LinearEasing))
        vm.clearTicked()
    }
    val what = step.label ?: if (step.kind == TaskViewModel.UndoStep.Kind.OPENED) tr("เปิดงานอีกครั้ง", "Opened again") else tr("เสร็จแล้ว", "Done")
    Column(
        modifier.padding(horizontal = 12.dp).widthIn(max = 520.dp).fillMaxWidth()
            .clip(RoundedCornerShape(14.dp)).background(C.raised).border(1.dp, C.cardBorder, RoundedCornerShape(14.dp)),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("$what: ${step.title}", color = C.text, fontSize = TS.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (more > 0) Text(tr("เลิกทำได้อีก $more งานก่อนหน้า", "$more more before it"), color = C.muted, fontSize = TS.caption)
            }
            TextButton(onClick = vm::undoTick) { Text(tr("เลิกทำ", "Undo"), color = C.accent) }
        }
        Box(Modifier.fillMaxWidth(left.value).height(3.dp).background(C.accent.copy(alpha = 0.6f)))
    }
}

/** The same destinations as a vertical pill on the left, for wide screens. */
@Composable
private fun NavRail(selected: Screen, screens: List<Screen>, onAdd: () -> Unit, onVoice: () -> Unit, onSelect: (Screen) -> Unit) {
    // A phone on its side is short: smaller items, and the rail scrolls rather than clips.
    val itemH = if (LocalConfiguration.current.screenHeightDp < 440) 46.dp else 56.dp
    Column(
        Modifier.fillMaxHeight().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState())
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Column(
            Modifier.clip(RoundedCornerShape(20.dp)).background(C.navBg)
                .border(1.dp, C.cardBorder, RoundedCornerShape(20.dp)).padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Adding a task, where the bottom bar of a phone has it in the middle.
            Box(
                Modifier.width(72.dp).height(itemH).clip(RoundedCornerShape(14.dp)).background(if (C.calm) C.raised else C.accent)
                    .combinedClickable(onClick = onAdd, onLongClick = onVoice, onLongClickLabel = tr("จดด้วยเสียง", "Note by voice")),
                contentAlignment = Alignment.Center,
            ) { Icon(Ic.plus, tr("เพิ่มงาน", "New task"), tint = if (C.calm) C.accentText else C.onAccent, modifier = Modifier.size(24.dp)) }
            // Every page but Settings (in the menu), less the ones slim mode hides (see Places.rail).
            screens.forEach { s ->
                val on = s == selected
                // The quiet look marks the current place softly, as the bottom bar does, instead of a filled pill.
                val onBg = if (C.calm) C.accentSoft else C.accent
                val onFg = if (C.calm) C.accentText else C.onAccent
                Column(
                    Modifier.width(72.dp).height(itemH).clip(RoundedCornerShape(14.dp))
                        .background(if (on) onBg else Color.Transparent).clickable { onSelect(s) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(s.icon, null, tint = if (on) onFg else C.muted, modifier = Modifier.size(20.dp))
                    Text(s.label, fontSize = TS.micro, color = if (on) onFg else C.muted, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal, maxLines = 1)
                }
            }
        }
    }
}

/** Height of the bottom bar's tabs, without the system navigation inset. */
private val DOCK_HEIGHT = 52.dp

/**
 * Height of the line above the tabs for the assistant: the field, with room above and below it and a hairline under
 * it, so a tap meant for a tab does not land in the field (or the other way round).
 */
private val ASK_HEIGHT = 67.dp

/**
 * The bottom bar on a phone, flush with the screen's edge so every button is in the thumb's reach. On top, a line to
 * type a question for the assistant, with Send once something is typed (left out on the assistant's own page, which
 * has its input there); under it the tabs as words around the add button in the middle. While the keyboard is up the
 * tabs step aside: the line rides up with it when it is the one typed in, with ready questions above it, and otherwise
 * the whole bar goes, so it never covers the field being typed in (the assistant's own, a search).
 */
@Composable
private fun DockNav(
    selected: Screen,
    /** What the bar holds, left to right (see Places.dock). */
    spots: List<Places.Dock>,
    showAsk: Boolean,
    onSelect: (Screen) -> Unit,
    onAdd: () -> Unit,
    onVoice: () -> Unit,
    onAsk: (String) -> Unit,
    presets: List<AskPreset>,
    modifier: Modifier = Modifier,
) {
    var question by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    var typingHere by remember { mutableStateOf(false) }
    // The line leaves with the assistant's page while focused, and would otherwise be thought typed in still.
    LaunchedEffect(showAsk) { if (!showAsk) typingHere = false }
    // By the keyboard's height: isImeVisible reads true until the first insets arrive, which hid the bar at start.
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    if (keyboard && !(showAsk && typingHere)) return
    val send = {
        if (question.isNotBlank()) {
            onAsk(question.trim())
            question = ""
        }
    }
    Column(modifier.fillMaxWidth().background(C.card).windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom))) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.cardBorder))
        // While the line is typed in, the ready questions float up above it with the keyboard; one opens the assistant.
        if (showAsk && typingHere) PresetRow(presets, Modifier.padding(top = 10.dp)) {
            question = ""
            focus.clearFocus()
            onSelect(Screen.AI)
        }
        if (showAsk) Row(
            Modifier.fillMaxWidth().height(ASK_HEIGHT - 1.dp).padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = question,
                onValueChange = { question = it },
                modifier = Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(14.dp)).background(C.bg)
                    .border(1.dp, C.control, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp)
                    .onFocusChanged { typingHere = it.isFocused },
                textStyle = TextStyle(color = C.text, fontSize = TS.body, fontFamily = AppFont),
                cursorBrush = SolidColor(C.accent),
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                decorationBox = { inner ->
                    Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                        if (question.isEmpty()) Text(tr("ถามผู้ช่วย", "Ask the assistant"), color = C.faint, fontSize = TS.body, maxLines = 1)
                        inner()
                    }
                },
            )
            // On the right: with nothing typed, a speech bubble that opens the assistant's page; once typed, send.
            if (question.isNotBlank()) Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(C.accent).clickable { send() },
                contentAlignment = Alignment.Center,
            ) { Icon(Ic.send, tr("ส่งถึงผู้ช่วย", "Send to the assistant"), tint = C.onAccent, modifier = Modifier.size(20.dp)) }
            else Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(C.accentSoft).border(1.dp, C.accentLine, RoundedCornerShape(14.dp))
                    .clickable { focus.clearFocus(); onSelect(Screen.AI) },
                contentAlignment = Alignment.Center,
            ) { Icon(Ic.chat, tr("เปิดหน้าผู้ช่วย", "Open the assistant"), tint = C.accentText, modifier = Modifier.size(20.dp)) }
        }
        if (keyboard) return@Column
        if (showAsk) Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp).height(1.dp).background(C.divider))
        Row(Modifier.fillMaxWidth().height(DOCK_HEIGHT).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            // The new look: Today, Tasks, add, Projects and the secretary; Settings moves to the gear on Today.
            // Slim mode: only the add button, in the middle (Settings is the gear on Tasks).
            spots.forEach { spot ->
                when (spot) {
                    Places.Dock.FOCUS -> DockItem(if (NewLook.on) tr("วันนี้", "Today") else Screen.FOCUS.label, selected == Screen.FOCUS, { onSelect(Screen.FOCUS) }, Modifier.weight(1f))
                    Places.Dock.TASKS -> DockItem(Screen.TASKS.label, selected == Screen.TASKS, { onSelect(Screen.TASKS) }, Modifier.weight(1f))
                    // Adding a task, in the middle of the tabs where it always was.
                    Places.Dock.ADD -> Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        Box(
                            Modifier.size(width = 56.dp, height = 38.dp).clip(RoundedCornerShape(14.dp)).background(if (C.calm) C.raised else C.accent)
                                .combinedClickable(onClick = onAdd, onLongClick = onVoice, onLongClickLabel = tr("จดด้วยเสียง", "Note by voice")),
                            contentAlignment = Alignment.Center,
                        ) { Icon(Ic.plus, tr("เพิ่มงาน", "New task"), tint = if (C.calm) C.accentText else C.onAccent, modifier = Modifier.size(22.dp)) }
                    }
                    Places.Dock.PROJECTS -> DockItem(tr("โปรเจกต์", "Projects"), selected == Screen.PROJECTS, { onSelect(Screen.PROJECTS) }, Modifier.weight(1f))
                    Places.Dock.SECRETARY -> DockItem(tr("เลขา", "Secretary"), selected == Screen.AI, { onSelect(Screen.AI) }, Modifier.weight(1f))
                    Places.Dock.SETTINGS -> DockItem(Screen.MORE.label, selected == Screen.MORE, { onSelect(Screen.MORE) }, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun DockItem(label: String, on: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Column(
        modifier.fillMaxHeight().clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(label, fontSize = TS.body, color = if (on) C.text else C.faint, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, softWrap = false)
        // A short line under the current tab; the weight of the word is not the only sign.
        Box(Modifier.padding(top = 4.dp).size(width = 18.dp, height = 2.dp).clip(RoundedCornerShape(1.dp)).background(if (on) C.accent else Color.Transparent))
    }
}

@Composable
private fun AppMenu(urgentRule: UrgentRule, onUrgent: (UrgentRule) -> Unit, onNotify: () -> Unit, onSettings: () -> Unit, onReload: () -> Unit, onObsidian: () -> Unit, onVault: () -> Unit, obsidian: String) {
    var open by remember { mutableStateOf(false) }
    Box {
        SquareButton(Icons.Default.MoreVert, tr("เมนู", "Menu"), { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = C.raised) {
            DropdownMenuItem(text = { Text(tr("การแจ้งเตือน", "Notifications")) }, onClick = { open = false; onNotify() })
            DropdownMenuItem(text = { Text(tr("โหลดใหม่", "Reload")) }, onClick = { open = false; onReload() })
            DropdownMenuItem(text = { Column { Text(tr("อัปเดตจาก Obsidian", "Update from Obsidian")); Text(obsidian, color = C.muted, fontSize = TS.caption) } }, onClick = { open = false; onObsidian() })
            UrgentRule.entries.forEach { rule ->
                DropdownMenuItem(
                    text = { Text(tr("ด่วน = ", "Urgent = ") + rule.label, color = if (rule == urgentRule) C.accentText else C.text) },
                    onClick = { open = false; onUrgent(rule) },
                )
            }
            DropdownMenuItem(text = { Text(tr("เปลี่ยนโฟลเดอร์ตู้โน้ต", "Change vault folder")) }, onClick = { open = false; onVault() })
            // Language, font and text size live on the settings page.
            DropdownMenuItem(text = { Text(tr("ตั้งค่า", "Settings")) }, onClick = { open = false; onSettings() })
        }
    }
}

@Composable
private fun Welcome(onPick: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(C.bg).padding(28.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        ProgressRing(0.7f, 64.dp, 7.dp)
        Text("Omni Task", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.headlineMedium, color = C.text)
        Text(
            tr(
                "เลือกโฟลเดอร์ตู้โน้ต Obsidian บนเครื่องนี้ แอปจะอ่านและแก้ไฟล์งานในโฟลเดอร์นั้นโดยตรง",
                "Pick your Obsidian vault folder on this phone. The app reads and edits the task files there directly.",
            ),
            Modifier.padding(top = 8.dp, bottom = 24.dp),
            color = C.muted,
        )
        PrimaryButton(tr("เลือกโฟลเดอร์ตู้โน้ต", "Choose vault folder"), onPick, Modifier.fillMaxWidth())
    }
}

/** Height the bottom bar covers when it floats over the page (nothing beside the side rail), for pages that fill the screen. */
val LocalDockClearance = staticCompositionLocalOf { 0.dp }

/** Lets a page take the whole screen while it shows: the bottom bar and the floating assistant button step aside (a counter, so pages can nest). */
val LocalFullPage = staticCompositionLocalOf<MutableIntState?> { null }

@Composable
fun FullPage() {
    val hidden = LocalFullPage.current ?: return
    DisposableEffect(hidden) {
        hidden.intValue++
        onDispose { hidden.intValue-- }
    }
}

/** Space the floating nav covers, so the last row of every list can scroll above it. */
val NavClearance: Dp
    @Composable get() = LocalNavClearance.current

/** Extra room at the end of a screen past the bottom bar, so the last card does not sit flush against it. */
val FabClearance = 12.dp

/** Bottom space the floating nav needs; on wide screens the nav sits at the side and only a margin is left. */
val LocalNavClearance = staticCompositionLocalOf { 100.dp }

/** Width from which the app lays out for landscape, tablets and the unfolded Find N: an opened task beside the page, and a rail on the left unless the shape is square (see [SQUARE_RATIO]). */
private const val WIDE_DP = 600

/** Longest side over the shortest, up to which a wide screen counts as square (the unfolded Find N is about 1.1) and keeps the bottom bar. */
private const val SQUARE_RATIO = 1.3f

/** Width from which an opened task shows beside the list instead of in a sheet. */
private const val TWO_PANE_DP = 720

/** Shown once after a crash: the report can be copied or shared, so the bug can be fixed from the real error. */
@Composable
internal fun CrashDialog(report: String, closeOutside: Boolean = true, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = { if (closeOutside) onDismiss() },
        containerColor = C.raised,
        title = { Text(tr("แอปปิดไปเองเมื่อครั้งก่อน", "The app closed unexpectedly last time")) },
        text = {
            Column {
                Text(
                    tr("คัดลอกข้อความนี้ส่งให้ผู้พัฒนา จะช่วยแก้ได้ตรงจุด", "Copy this report and send it to the developer to get it fixed"),
                    color = C.text2, fontSize = TS.caption,
                )
                Text(
                    report,
                    Modifier.padding(top = 8.dp).heightIn(max = 260.dp).verticalScroll(rememberScrollState())
                        .clip(RoundedCornerShape(10.dp)).background(C.sunken).padding(10.dp),
                    color = C.muted, fontSize = TS.micro,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                clipboard.setText(AnnotatedString(report))
                runCatching {
                    context.startActivity(
                        android.content.Intent.createChooser(
                            android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, report),
                            tr("ส่งรายงาน", "Send report"),
                        ),
                    )
                }
                onDismiss()
            }) { Text(tr("คัดลอกและส่ง", "Copy and share"), color = C.accent) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("ปิด", "Close"), color = C.text2) } },
    )
}


/**
 * Pulling the page down past its top reloads the vault and asks Google Calendar to sync, as in Apple's Calendar.
 * The spinner shows only for a reload the owner pulled for, not for the ones the app starts on its own.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PullToReload(loading: Boolean, onRefresh: () -> Unit, content: @Composable () -> Unit) {
    var pulled by remember { mutableStateOf(false) }
    LaunchedEffect(loading) { if (!loading) pulled = false }
    val refreshing = pulled && loading
    val pull = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { pulled = true; onRefresh() },
        state = pull,
        modifier = Modifier.fillMaxSize(),
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pull, isRefreshing = refreshing, modifier = Modifier.align(Alignment.TopCenter),
                containerColor = C.raised, color = C.accent,
            )
        },
    ) { content() }
}
