package app.omnitask.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.omnitask.model.tr

/**
 * Slim mode (โหมดเรียบ, owner 2026-11-30: "lot of features not aid my life easier but create burden"): the app opens
 * on Tasks, and Today, Projects and the secretary leave the bottom bar and the side rail, with the assistant line.
 * Settings is the gear on Tasks. Nothing is taken out of the app: switched off, every tab is back as before. On
 * from the first start (owner, 2026-12-21, card "คืนทั้งชุด", option A: "เปิดไว้ให้เลย"): the switch is stored under a
 * new [KEY], so a phone that saved "off" with the earlier builds opens in slim mode too, and the owner can switch it
 * off in Settings. Kept on this phone, as Compose state so the screens follow the switch at once; [on] is the one
 * place every screen reads it from.
 */
object SlimMode {
    private const val PREFS = "omni-slim"
    /** The key since 2026-12-21; the earlier builds' "on" (off by default) is no longer read. */
    internal const val KEY = "on-since-2026-12-21"
    var on by mutableStateOf(true)
        private set

    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        loaded = true
        on = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)
    }

    /** Reads the switch again even when it was read before: for the tests, which share this object. */
    internal fun reload(context: Context) {
        loaded = false
        load(context)
    }

    fun set(context: Context, value: Boolean) {
        on = value
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply()
    }
}

/**
 * Which places the app shows and where it opens, with or without slim mode: the one decision, kept apart from the
 * screens so it can be tested. Off, every answer is what the app did before slim mode.
 */
object Places {

    /** One spot on the phone's bottom bar, left to right; [ADD] is the + in the middle (hold it to speak). */
    enum class Dock { FOCUS, TASKS, ADD, PROJECTS, SECRETARY, SETTINGS }

    /** The pages slim mode hides from the tabs. */
    private val HIDDEN = setOf(Screen.FOCUS, Screen.PROJECTS, Screen.AI)

    /** The hidden pages nothing in slim mode opens; the assistant's page is still opened by hand (widget, Settings, quick add). */
    private val UNREACHED = setOf(Screen.FOCUS, Screen.PROJECTS)

    /** The page the app opens on. */
    fun start(slim: Boolean): Screen = if (slim) Screen.TASKS else Screen.FOCUS

    /** The bottom bar's spots: in slim mode only the + (drawn only on the side rail now; the phone uses the floating tray); otherwise the tabs as before, the new look's secretary in place of Settings. */
    fun dock(slim: Boolean, newLook: Boolean): List<Dock> =
        if (slim) listOf(Dock.ADD)
        else listOf(Dock.FOCUS, Dock.TASKS, Dock.ADD, Dock.PROJECTS, if (newLook) Dock.SECRETARY else Dock.SETTINGS)

    /** The pages on the side rail, under its + (Settings is in the rail's menu, or the gear on Tasks in slim mode). */
    fun rail(slim: Boolean): List<Screen> = Screen.entries.filter { it != Screen.MORE && !(slim && it in HIDDEN) }

    /**
     * The page to show once the switch is read: [screen] as it was, except in slim mode a page nothing there opens
     * (Today, Projects), and, the moment slim mode is [switchedOn], any hidden page, the assistant's too. The
     * assistant's page opened by hand stays when the page is made again (the phone unfolded or turned).
     */
    fun settle(screen: Screen, slim: Boolean, switchedOn: Boolean): Screen = when {
        !slim -> screen
        screen in UNREACHED -> Screen.TASKS
        switchedOn && screen in HIDDEN -> Screen.TASKS
        else -> screen
    }

    /**
     * Whether the day is planned without the today page (see DayPlanKeeper): in slim mode, which hides that page.
     * Off, only the today page plans it, as before.
     */
    fun keepsPlan(screen: Screen, slim: Boolean): Boolean = slim && screen != Screen.FOCUS

    /** Whether the Tasks page carries the app's menu: in slim mode, where Focus (which carries it) is hidden. */
    fun menuOnTasks(slim: Boolean): Boolean = slim

    /** Whether the back button leads somewhere from [screen], and that place: the page the app opens on. */
    fun back(screen: Screen, slim: Boolean): Screen? = start(slim).takeIf { it != screen }

    /** Whether the bottom bar carries the line to ask the assistant. */
    fun askLine(screen: Screen, slim: Boolean, newLook: Boolean): Boolean = screen != Screen.AI && !newLook && !slim

    /** Whether the side rail's floating assistant button shows. */
    fun assistantButton(screen: Screen, slim: Boolean): Boolean = screen != Screen.AI && !slim

    /** One button of slim mode's floating tray, left to right. */
    enum class TrayAction { SEARCH, PENCIL, BOOKMARKS, ADD }

    /**
     * The tray's buttons (owner, 2026-12-01): only in slim mode on the phone's layout, where it replaces the bottom bar.
     * Search and the pencil are there only while the page in front has them (the pencil is the calendar view's); the
     * folder of saved links (owner, 2026-12-22) and add are always there. Off, or on the side rail, there is no tray and every page keeps its own buttons.
     */
    fun trayActions(slim: Boolean, rail: Boolean, hasSearch: Boolean, hasPencil: Boolean): List<TrayAction> =
        if (!slim || rail) emptyList()
        else listOfNotNull(TrayAction.SEARCH.takeIf { hasSearch }, TrayAction.PENCIL.takeIf { hasPencil }, TrayAction.BOOKMARKS, TrayAction.ADD)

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
                // The tabs it hides, as each look names them; Settings moves to the gear on Tasks in both.
                if (NewLook.on) tr(
                    "เปิดแอปมาเจอหน้างาน ซ่อนแท็บ วันนี้ โปรเจกต์ เลขา ตั้งค่าอยู่ที่เฟืองบนหน้างาน ปิดแล้วกลับมาเหมือนเดิม",
                    "Opens on Tasks and hides the Today, Projects and Secretary tabs. Settings is the gear on Tasks. Switch off to go back.",
                ) else tr(
                    "เปิดแอปมาเจอหน้างาน ซ่อนแท็บ โฟกัส โปรเจกต์ ตั้งค่า และแถบถามผู้ช่วย ตั้งค่าอยู่ที่เฟืองบนหน้างาน ปิดแล้วกลับมาเหมือนเดิม",
                    "Opens on Tasks and hides the Focus, Projects and Settings tabs and the assistant line. Settings is the gear on Tasks. Switch off to go back.",
                ),
                SlimMode.on,
            ) { SlimMode.set(context, it) }
        }
    }
}

/**
 * The Settings switch for the calendars read straight from Google (see GoogleReadMode), off until switched on.
 * [onChanged] reads the calendars again, so every screen follows at once.
 */
@Composable
fun GoogleReadSetting(context: Context, onChanged: () -> Unit) {
    var on by remember { mutableStateOf(app.omnitask.data.GoogleReadMode.isOn(context)) }
    Card {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            SettingSwitch(
                tr("อ่านปฏิทินจาก Google ตรง", "Read calendars straight from Google"),
                tr(
                    "ปฏิทินที่ Google แสดงแต่เครื่องไม่แสดง เช่น Job ดูได้อย่างเดียว และ Omni ไม่เตือน อัปเดตตอนเปิดแอปและดึงลงโหลดใหม่",
                    "Calendars Google shows that the phone does not, such as Job. View only, and Omni does not remind. Updated when the app opens and on pull to refresh.",
                ),
                on,
            ) {
                app.omnitask.data.GoogleReadMode.set(context, it)
                on = it
                onChanged()
            }
        }
    }
}
