package app.omnitask.notify

import android.content.Context
import android.content.SharedPreferences
import app.omnitask.model.PunchClock
import kotlinx.datetime.LocalDateTime
import app.omnitask.time.*

/**
 * What the punch clock reminders keep on this phone only (nothing goes to the vault or the calendar): the switch and
 * the lead, which alarms were logged, shown and snoozed, the ends picked for all-day shifts ([PunchClock.State]), the
 * last snooze length, the profile's shift words for planning in the background, and what the last plan could not
 * read. Its own preferences file, not "omnitask": [app.omnitask.data.SettingsSync] copies every "omnitask" key to
 * the vault's omni-settings.json, and none of this may go there.
 */
object PunchStore {

    private const val PREFS = "omni-punch"
    private const val KEY_ON = "on"
    private const val KEY_LEAD = "leadMinutes"
    private const val KEY_SKIP_PAST = "skipPast"
    private const val KEY_STATE = "state"
    private const val KEY_SNOOZE = "snoozeMinutes"
    private const val KEY_SHIFT_WORDS = "shiftWords"
    private const val KEY_WARNING = "warning"

    /** What the last plan could not read, for the settings to say so. */
    enum class Warning {
        /** No calendar permission, or reading the calendars failed: shifts and holidays may be missing. */
        NO_CALENDAR,
        /** No public-holiday calendar on the phone: the day job still rings on public holidays. */
        NO_HOLIDAYS,
    }

    private fun prefs(context: Context): SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isOn(context: Context): Boolean = prefs(context).getBoolean(KEY_ON, false)

    /** The lead as kept; [PunchClock.lead] turns a bad one into the default. */
    fun leadMinutes(context: Context): Int = prefs(context).getInt(KEY_LEAD, PunchClock.DEFAULT_LEAD)

    /**
     * Keeps the switch and the lead. Turning the switch on marks the next plan to count punches already due as done
     * ([PunchClock.switchedOn]), so a round already running does not ring at once.
     */
    @Synchronized
    fun saveSwitch(context: Context, on: Boolean, leadMinutes: Int) {
        val p = prefs(context)
        val turnedOn = on && !p.getBoolean(KEY_ON, false)
        val edit = p.edit()
        if (p.getBoolean(KEY_ON, false) != on) edit.putBoolean(KEY_ON, on)
        if (p.getInt(KEY_LEAD, PunchClock.DEFAULT_LEAD) != leadMinutes) edit.putInt(KEY_LEAD, leadMinutes)
        if (turnedOn) edit.putBoolean(KEY_SKIP_PAST, true)
        if (!on) edit.remove(KEY_SKIP_PAST)
        edit.commit()
    }

    /** Whether the switch was just turned on and the plan has not yet skipped the punches already due. */
    fun skipPastPending(context: Context): Boolean = prefs(context).getBoolean(KEY_SKIP_PAST, false)

    fun clearSkipPast(context: Context) {
        prefs(context).edit().remove(KEY_SKIP_PAST).commit()
    }

    fun state(context: Context): PunchClock.State = PunchClock.State.parse(prefs(context).getString(KEY_STATE, null))

    /** Changes the kept state, dropping rounds over [PunchClock.KEEP_DAYS] old so it stays small. */
    @Synchronized
    fun update(context: Context, change: (PunchClock.State) -> PunchClock.State) {
        val next = change(state(context)).pruned(LocalDateTime.now())
        prefs(context).edit().putString(KEY_STATE, next.render()).commit()
    }

    /** After a reboot no reminder is on the screen any more: ones not logged ring again at the next plan. */
    fun clearShown(context: Context) = update(context) { it.copy(shown = emptyMap()) }

    /** The snooze length picked last, 10 minutes at first. */
    fun snoozeMinutes(context: Context): Int = PunchClock.minutes(prefs(context).getInt(KEY_SNOOZE, PunchClock.DEFAULT_SNOOZE), PunchClock.DEFAULT_SNOOZE)

    fun setSnoozeMinutes(context: Context, minutes: Int) {
        prefs(context).edit().putInt(KEY_SNOOZE, PunchClock.minutes(minutes, PunchClock.DEFAULT_SNOOZE)).apply()
    }

    /** The profile's shift words as the app last read them from the vault; null before the app has read the profile. */
    fun shiftWords(context: Context): List<String>? =
        prefs(context).getString(KEY_SHIFT_WORDS, null)?.split('\n')?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }

    fun keepShiftWords(context: Context, words: List<String>) {
        prefs(context).edit().putString(KEY_SHIFT_WORDS, words.joinToString("\n")).apply()
    }

    /** What the last plan could not read; null when it read the calendars and found a holiday calendar. */
    fun warning(context: Context): Warning? =
        prefs(context).getString(KEY_WARNING, null)?.let { w -> Warning.entries.firstOrNull { it.name == w } }

    fun setWarning(context: Context, warning: Warning?) {
        if (warning == warning(context)) return
        prefs(context).edit().apply { if (warning == null) remove(KEY_WARNING) else putString(KEY_WARNING, warning.name) }.apply()
    }

    /** Calls [onChange] whenever the warning changes, for the settings on screen; give the result to [stopWatching]. */
    fun watchWarning(context: Context, onChange: (Warning?) -> Unit): SharedPreferences.OnSharedPreferenceChangeListener {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == KEY_WARNING || key == null) onChange(warning(context)) }
        prefs(context).registerOnSharedPreferenceChangeListener(listener)
        return listener
    }

    fun stopWatching(context: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(context).unregisterOnSharedPreferenceChangeListener(listener)
    }
}
