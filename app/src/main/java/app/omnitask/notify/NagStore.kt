package app.omnitask.notify

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import app.omnitask.model.NagKept
import app.omnitask.model.NagPlan
import app.omnitask.time.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDateTime

/**
 * What the reminder of unfinished work keeps on this phone only: its switch and how many times a day, and the deck with the
 * answers not written yet ([NagKept]). Its own preferences file, as [PunchStore]'s, so none of it goes to the vault.
 */
object NagStore {
    private const val TAG = "NagStore"
    private const val PREFS = "omni-nag"
    private const val KEY_ON = "on"
    private const val KEY_OFF_DAY = "offDay"
    private const val KEY_WORK_DAY = "workDay"
    private const val KEY_NIGHT_DAY = "nightDay"
    private const val KEY_KEPT = "kept"

    private fun prefs(context: Context): SharedPreferences = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** [s] with the switch and the counts kept here. */
    fun with(context: Context, s: NotifySettings): NotifySettings {
        val p = prefs(context)
        return s.copy(
            nagOn = p.getBoolean(KEY_ON, s.nagOn),
            nagOffDay = p.getInt(KEY_OFF_DAY, s.nagOffDay),
            nagWorkDay = p.getInt(KEY_WORK_DAY, s.nagWorkDay),
            nagNightDay = p.getInt(KEY_NIGHT_DAY, s.nagNightDay),
        )
    }

    /** Keeps the switch and the counts. Turned on, only times still ahead ring. */
    @Synchronized
    fun save(context: Context, s: NotifySettings) {
        val p = prefs(context)
        val turnedOn = s.nagOn && !p.getBoolean(KEY_ON, false)
        p.edit().putBoolean(KEY_ON, s.nagOn).putInt(KEY_OFF_DAY, s.nagOffDay).putInt(KEY_WORK_DAY, s.nagWorkDay).putInt(KEY_NIGHT_DAY, s.nagNightDay).commit()
        if (turnedOn) change(context) { it.copy(last = LocalDateTime.now().toString()) }
    }

    fun isOn(context: Context): Boolean = prefs(context).getBoolean(KEY_ON, false)

    fun kept(context: Context): NagKept {
        val text = prefs(context).getString(KEY_KEPT, null)
        return NagKept.parse(text) ?: NagKept().also { Log.e(TAG, "what was kept of the deck cannot be read, starting anew: $text") }
    }

    private val changes = MutableStateFlow(0)

    /** Goes up with every change, for a deck on the screen to read [kept] again. */
    val changed: StateFlow<Int> = changes.asStateFlow()

    /** Changes what is kept and returns it as it is then. */
    @Synchronized
    fun change(context: Context, change: (NagKept) -> NagKept): NagKept {
        val kept = kept(context)
        val next = change(kept)
        if (next != kept) {
            prefs(context).edit().putString(KEY_KEPT, NagKept.render(next)).commit()
            changes.value += 1
        }
        return next
    }
}

/** The counts of [NagPlan] as the settings have them. */
val NotifySettings.nagCounts: NagPlan.Counts get() = NagPlan.Counts(nagOffDay, nagWorkDay, nagNightDay)
