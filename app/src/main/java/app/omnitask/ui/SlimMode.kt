package app.omnitask.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.omnitask.model.tr

/**
 * Slim mode (โหมดเรียบ, owner 2026-11-30: "lot of features not aid my life easier but create burden"): the app opens
 * on Tasks, and Today, Projects and the secretary leave the bottom bar and the side rail, with the assistant line.
 * Settings is the gear on Tasks. Nothing is taken out of the app: switched off, every tab is back as before. Off
 * until the owner switches it on. Kept on this phone, as Compose state so the screens follow the switch at once;
 * [on] is the one place every screen reads it from.
 */
object SlimMode {
    private const val PREFS = "omni-slim"
    var on by mutableStateOf(false)
        private set

    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        on = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", false)
    }

    fun set(context: Context, value: Boolean) {
        on = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("on", value).apply()
    }
}

/**
 * Which places the app shows and where it opens, with or without slim mode: the one decision, kept apart from the
 * screens so it can be tested. Off, every answer is what the app did before slim mode.
 */
object Places {

    /** One spot on the phone's bottom bar, left to right; [ADD] is the + in the middle (hold it to speak). */
    enum class Dock { FOCUS, TASKS, ADD, PROJECTS, SECRETARY, SETTINGS }

    /** The pages slim mode hides. */
    private val HIDDEN = setOf(Screen.FOCUS, Screen.PROJECTS, Screen.AI)

    /** The page the app opens on. */
    fun start(slim: Boolean): Screen = if (slim) Screen.TASKS else Screen.FOCUS

    /** The bottom bar's spots: in slim mode only the +; otherwise the tabs as before, the new look's secretary in place of Settings. */
    fun dock(slim: Boolean, newLook: Boolean): List<Dock> =
        if (slim) listOf(Dock.ADD)
        else listOf(Dock.FOCUS, Dock.TASKS, Dock.ADD, Dock.PROJECTS, if (newLook) Dock.SECRETARY else Dock.SETTINGS)

    /** The pages on the side rail, under its + (Settings is in the rail's menu, or the gear on Tasks in slim mode). */
    fun rail(slim: Boolean): List<Screen> = Screen.entries.filter { it != Screen.MORE && !(slim && it in HIDDEN) }

    /** Where a jump to [target] made by the app itself (a widget's request) lands: in slim mode never a hidden page. */
    fun land(target: Screen, slim: Boolean): Screen = if (slim && target in HIDDEN) Screen.TASKS else target

    /** Whether the back button leads somewhere from [screen], and that place: the page the app opens on. */
    fun back(screen: Screen, slim: Boolean): Screen? = start(slim).takeIf { it != screen }

    /** Whether the bottom bar carries the line to ask the assistant. */
    fun askLine(screen: Screen, slim: Boolean, newLook: Boolean): Boolean = screen != Screen.AI && !newLook && !slim

    /** Whether the side rail's floating assistant button shows. */
    fun assistantButton(screen: Screen, slim: Boolean): Boolean = screen != Screen.AI && !slim

    /** Whether the Tasks page carries a gear to Settings: only in slim mode, where no tab leads there. */
    fun gearOnTasks(slim: Boolean): Boolean = slim
}

/** The Settings switch for slim mode. */
@Composable
fun SlimSetting(context: Context) {
    Card {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            SettingSwitch(
                tr("โหมดเรียบ", "Slim mode"),
                tr(
                    "เปิดแอปมาเจอหน้างาน ซ่อนแท็บ วันนี้ โปรเจกต์ เลขา ปิดแล้วกลับมาเหมือนเดิม",
                    "Opens on Tasks and hides the Today, Projects and Secretary tabs. Switch off to go back.",
                ),
                SlimMode.on,
            ) { SlimMode.set(context, it) }
        }
    }
}
