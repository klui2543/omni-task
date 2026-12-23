package app.omnitask

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import app.omnitask.ui.C
import app.omnitask.ui.CrashDialog
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import app.omnitask.data.BehaviorLog
import app.omnitask.data.TaskLine
import app.omnitask.model.Appearance
import app.omnitask.model.Behavior
import app.omnitask.model.Lang
import app.omnitask.model.load
import app.omnitask.model.Shared
import app.omnitask.model.TaskAsk
import app.omnitask.ui.OmniTaskApp
import app.omnitask.ui.OmniTheme
import app.omnitask.ui.MonthRequest
import app.omnitask.ui.QuickAddRequest
import app.omnitask.ui.TaskViewModel
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import app.omnitask.time.*
import app.omnitask.ui.CalendarStyles

class MainActivity : ComponentActivity() {

    private val viewModel: TaskViewModel by viewModels()

    /** Showing last time's crash report: nothing of the app (its view model, the sleep read) is made until it closes. */
    private var reporting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLog.install(this)
        Lang.load(this)
        Appearance.load(this)
        // Before the first drawing: read inside it, a widget or alarm drawn at that moment would see no labels and no partner.
        CalendarStyles.load(this)
        Appearance.systemDark = systemDark()
        // A crash last time: its report comes first, and the view model, the vault and the app's screens are not made
        // while it shows (see [reporting], also in onResume and onNewIntent), so a crash on every start still leaves a
        // report the owner can copy (owner 30 Nov, the update that closed at once). Closing it opens the app as usual.
        CrashLog.read(this)?.let { report ->
            reporting = true
            setContent {
                OmniTheme {
                    Box(Modifier.fillMaxSize().background(C.bg)) {
                        // Only its buttons close it, so a stray tap does not lose the report before it is copied.
                        CrashDialog(report, closeOutside = false) {
                            CrashLog.clear(this@MainActivity)
                            tapWaits = true
                            recreate()
                        }
                    }
                }
            }
            return
        }
        setContent {
            // Follows the phone's dark mode while the app is open, and keeps the bar icons readable.
            val phoneDark = isSystemInDarkTheme()
            SideEffect { Appearance.systemDark = phoneDark }
            val dark = Appearance.dark
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(style, style)
                onDispose { }
            }
            OmniTheme { OmniTaskApp(viewModel) }
        }
        handle(intent, again = savedInstanceState != null && !tapWaits)
        tapWaits = false
        CrashLog.read(this)?.let { viewModel.showCrash(it) }
    }

    private fun systemDark() =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (reporting) return
        handle(intent)
    }

    /** Widgets and notifications open the app with an action: type a task, say it, go to the assistant, or note stuck tasks. */
    private fun handle(intent: Intent?, again: Boolean = false) {
        // Opened from a task reminder: noted in the behavior log, so the assistant learns which reminders work.
        intent?.getStringExtra(EXTRA_REMINDED)?.let { raw ->
            TaskLine.parse(raw)?.let { BehaviorLog.record(this, Behavior.of(Behavior.OPEN, it, LocalDateTime.now(), BehaviorLog.SRC)) }
            intent?.removeExtra(EXTRA_REMINDED)
        }
        if (intent?.action == Intent.ACTION_SEND && intent.type?.startsWith("text/") == true) {
            val shared = Shared.read(intent.getStringExtra(Intent.EXTRA_SUBJECT), intent.getStringExtra(Intent.EXTRA_TEXT))
            viewModel.requestQuickAdd(QuickAddRequest(text = shared.title, link = shared.link))
            intent.action = null
            return
        }
        // The app made again after the system closed it ([again]), or opened from Recents: Android hands over the old
        // tap, which is done with.
        val replayed = again || (intent?.flags ?: 0) and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        when (intent?.getStringExtra(EXTRA_ACTION)) {
            ACTION_ADD -> viewModel.requestQuickAdd(QuickAddRequest())
            ACTION_VOICE -> viewModel.requestQuickAdd(QuickAddRequest(voice = true))
            ACTION_ASSISTANT -> {
                viewModel.requestQuickAdd(QuickAddRequest(assistant = true))
                // From a secretary widget button: its question asked in the chat.
                intent.getStringExtra(EXTRA_ASK)?.let { viewModel.deskFromWidget(it) }
                intent.removeExtra(EXTRA_ASK)
            }
            ACTION_FREE, ACTION_FREE_ASKS -> {
                viewModel.requestQuickAdd(QuickAddRequest(assistant = true))
                viewModel.freeOpen = true
                viewModel.freeAsks = intent.getStringExtra(EXTRA_ACTION) == ACTION_FREE_ASKS
            }
            ACTION_STUCK -> viewModel.requestStuck(true)
            ACTION_CALENDAR -> viewModel.requestCalendar(
                intent.getStringExtra(EXTRA_DAY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now(),
                reveal = intent.getBooleanExtra(EXTRA_REVEAL, true),
            )
            ACTION_MONTH -> viewModel.requestMonth(
                MonthRequest(
                    intent.getStringExtra(EXTRA_DAY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: LocalDate.now(),
                    intent.getBooleanExtra(EXTRA_PICK, false),
                ),
            )
            ACTION_OVERDUE -> if (!replayed) viewModel.requestOverdue(true)
            ACTION_TASK -> {
                val key = intent.getStringExtra(EXTRA_TASK_KEY)
                val raw = intent.getStringExtra(EXTRA_TASK_RAW)
                if (!replayed && key != null && raw != null) viewModel.requestTask(TaskAsk(key, raw))
            }
            else -> return
        }
        intent.removeExtra(EXTRA_ACTION)
    }

    companion object {
        /** The app is made again after its crash report closed: the tap that opened it has not been handled yet. */
        private var tapWaits = false

        const val EXTRA_ACTION = "app.omnitask.ACTION"
        const val EXTRA_REMINDED = "app.omnitask.REMINDED"
        const val ACTION_ADD = "add"
        const val ACTION_VOICE = "voice"
        const val ACTION_ASSISTANT = "assistant"
        /** With [ACTION_ASSISTANT]: the label of a guide bubble to ask in the secretary's chat. */
        const val EXTRA_ASK = "app.omnitask.ASK"
        /** From the free time widget: the secretary's page with the free time panel open. */
        const val ACTION_FREE = "free"
        /** The same, with the questions about the partner's all-day entries open. */
        const val ACTION_FREE_ASKS = "free-asks"
        /** From the weekly review: ask why each long-open task is still open. */
        const val ACTION_STUCK = "stuck"
        /** From the month widget: the frames and emoji page, at [EXTRA_DAY], that day selected with [EXTRA_PICK]. */
        const val ACTION_MONTH = "month"
        /** From the month widget: the Tasks tab's calendar at [EXTRA_DAY], that day's work listed. */
        const val ACTION_CALENDAR = "calendar"
        /** From the overdue widget's head: the Tasks tab's list, the overdue group on top. */
        const val ACTION_OVERDUE = "overdue"
        /** From a row of the overdue widget: that task's details, by [EXTRA_TASK_KEY] and [EXTRA_TASK_RAW]. */
        const val ACTION_TASK = "task"
        const val EXTRA_TASK_KEY = "app.omnitask.TASK_KEY"
        const val EXTRA_TASK_RAW = "app.omnitask.TASK_RAW"
        const val EXTRA_DAY = "app.omnitask.DAY"
        /** With [ACTION_CALENDAR]: false opens the month view as it is, without scrolling down to the day's list. */
        const val EXTRA_REVEAL = "app.omnitask.REVEAL"
        const val EXTRA_PICK = "app.omnitask.PICK"
    }

    // Obsidian or the sync app may have changed files while the app was in the background.
    override fun onResume() {
        super.onResume()
        if (reporting) return
        viewModel.resumed()
        // Keeps when the full screen permission or the version changes, to tell when an update takes the permission away.
        app.omnitask.notify.PunchLog.appStarted(this)
        // The watch's sleep may have come into Health Connect while the app was away (read at most every 10 minutes).
        lifecycleScope.launch { app.omnitask.ui.SleepMode.refresh(this@MainActivity) }
        // The run note catches up here when the phone held the background reads back.
        lifecycleScope.launch { app.omnitask.data.RunLogSync.sync(applicationContext) }
    }
}
