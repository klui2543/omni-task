package app.omnitask.notify

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import app.omnitask.model.PunchClock
import app.omnitask.model.PunchWatch
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import app.omnitask.time.*

/**
 * What the punch clock reminders keep on this phone only (nothing goes to the vault or the calendar): the switch and
 * the lead, which alarms were logged, shown and snoozed, the ends picked for all-day shifts ([PunchClock.State]), the
 * last snooze length, the profile's shift words for planning in the background, and what the last plan could not
 * read. Its own preferences file, not "omnitask": [app.omnitask.data.SettingsSync] copies every "omnitask" key to
 * the vault's omni-settings.json, and none of this may go there.
 */
object PunchStore {

    private const val TAG = "PunchStore"
    private const val PREFS = "omni-punch"
    private const val KEY_ON = "on"
    private const val KEY_LEAD = "leadMinutes"
    private const val KEY_OUT_DELAY = "outDelayMinutes"
    private const val KEY_NIGHT_ON = "nightOn"
    private const val KEY_NIGHT_FROM = "nightFrom"
    private const val KEY_NIGHT_TO = "nightTo"
    private const val KEY_NIGHT_LEAD = "nightLeadMinutes"
    private const val KEY_SWITCHED_ON = "switchedOnAt"
    private const val KEY_STATE = "state"
    private const val KEY_SNOOZE = "snoozeMinutes"
    private const val KEY_SNOOZE_AT = "snoozeMinutesAt"
    private const val KEY_SHIFT_WORDS = "shiftWords"
    private const val KEY_WARNING = "warning"
    private const val KEY_WATCH_PLAN = "watchPlan"
    private const val KEY_WATCH_TRY = "watchTry"
    private const val KEY_CHANGED_AT = "changedAt."
    /** Written when the watch changed a time, for an open app to read its settings again. */
    const val KEY_FROM_WATCH = "fromWatch"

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

    /** The punch out delay as kept; [PunchClock.outDelay] turns a bad one into on time. */
    fun outDelayMinutes(context: Context): Int = prefs(context).getInt(KEY_OUT_DELAY, 0)

    /** [s] with the night rounds' own lead and span as kept; one that was never kept, or cannot be read, stays as in [s]. */
    fun withNight(context: Context, s: NotifySettings): NotifySettings {
        val p = prefs(context)
        fun time(key: String, default: LocalTime) = p.getString(key, null)?.let { kept ->
            runCatching { LocalTime.parse(kept) }.onFailure { Log.w(TAG, "kept $key cannot be read: $kept", it) }.getOrNull()
        } ?: default
        return s.copy(
            punchNightOn = p.getBoolean(KEY_NIGHT_ON, s.punchNightOn),
            punchNightFrom = time(KEY_NIGHT_FROM, s.punchNightFrom),
            punchNightTo = time(KEY_NIGHT_TO, s.punchNightTo),
            punchNightLeadMinutes = p.getInt(KEY_NIGHT_LEAD, s.punchNightLeadMinutes),
        )
    }

    /** The times the watch shows and sets ([PunchWatch.Times]), as the plan here reads them. */
    fun times(context: Context): PunchWatch.Times {
        val s = withNight(context, NotifySettings(punchLeadMinutes = leadMinutes(context), punchOutDelayMinutes = outDelayMinutes(context)))
        val changed = PunchWatch.Field.entries.mapNotNull { f ->
            val kept = prefs(context).getString(KEY_CHANGED_AT + f.name, null) ?: return@mapNotNull null
            runCatching { f to LocalDateTime.parse(kept) }.onFailure { Log.w(TAG, "kept change time cannot be read: $kept", it) }.getOrNull()
        }.toMap()
        return PunchWatch.Times(PunchClock.lead(s), PunchClock.nightLead(s), PunchClock.outDelay(s), isOn(context), s.punchNightOn, changed)
    }

    /** A time set on the watch, unless it was changed here since. True when taken. */
    @Synchronized
    fun take(context: Context, change: PunchWatch.Change): Boolean {
        val last = times(context).changed[change.field]
        if (last != null && change.at <= last) return false
        val key = when (change.field) {
            PunchWatch.Field.LEAD -> KEY_LEAD
            PunchWatch.Field.NIGHT_LEAD -> KEY_NIGHT_LEAD
            PunchWatch.Field.OUT_DELAY -> KEY_OUT_DELAY
        }
        prefs(context).edit()
            .putInt(key, change.minutes)
            .putString(KEY_CHANGED_AT + change.field.name, change.at.toString())
            .putString(KEY_FROM_WATCH, change.render())
            .commit()
        return true
    }

    private fun SharedPreferences.Editor.changedNow(field: PunchWatch.Field) = putString(KEY_CHANGED_AT + field.name, LocalDateTime.now().toString())

    /** Keeps the night rounds' own lead and span ([withNight]). */
    @Synchronized
    fun saveNight(context: Context, s: NotifySettings) {
        val kept = times(context).nightLead
        prefs(context).edit()
            .apply { if (s.punchNightLeadMinutes != kept) changedNow(PunchWatch.Field.NIGHT_LEAD) }
            .putBoolean(KEY_NIGHT_ON, s.punchNightOn)
            .putString(KEY_NIGHT_FROM, s.punchNightFrom.toString())
            .putString(KEY_NIGHT_TO, s.punchNightTo.toString())
            .putInt(KEY_NIGHT_LEAD, s.punchNightLeadMinutes)
            .commit()
    }

    /**
     * Keeps the switch, the lead and the punch out delay. Turning the switch on keeps when it was turned on, for the first plan that reads
     * the calendars to count as done only the punch in of a round that had already started then and a punch out whose
     * time had already passed ([PunchClock.switchedOn]); every other punch rings, one whose lead has passed included.
     */
    @Synchronized
    fun saveSwitch(context: Context, on: Boolean, leadMinutes: Int, outDelayMinutes: Int) {
        val p = prefs(context)
        val turnedOn = on && !p.getBoolean(KEY_ON, false)
        val edit = p.edit()
        if (p.getBoolean(KEY_ON, false) != on) edit.putBoolean(KEY_ON, on)
        if (p.getInt(KEY_LEAD, PunchClock.DEFAULT_LEAD) != leadMinutes) edit.putInt(KEY_LEAD, leadMinutes).changedNow(PunchWatch.Field.LEAD)
        if (p.getInt(KEY_OUT_DELAY, 0) != outDelayMinutes) edit.putInt(KEY_OUT_DELAY, outDelayMinutes).changedNow(PunchWatch.Field.OUT_DELAY)
        if (turnedOn) edit.putString(KEY_SWITCHED_ON, LocalDateTime.now().toString())
        if (!on) edit.remove(KEY_SWITCHED_ON)
        edit.commit()
    }

    /**
     * When the switch was turned on, while no plan has read the calendars since (a plan that could not read them
     * keeps it for the next one); null otherwise.
     */
    fun switchedOnAt(context: Context): LocalDateTime? {
        val kept = prefs(context).getString(KEY_SWITCHED_ON, null) ?: return null
        return runCatching { LocalDateTime.parse(kept) }
            .onFailure {
                Log.w(TAG, "punch switch-on time '$kept' cannot be read; nothing is skipped", it)
                clearSwitchedOn(context)
            }
            .getOrNull()
    }

    fun clearSwitchedOn(context: Context) {
        prefs(context).edit().remove(KEY_SWITCHED_ON).commit()
    }

    fun state(context: Context): PunchClock.State = PunchClock.State.parse(prefs(context).getString(KEY_STATE, null))

    /** Changes the kept state. What no plan needs any more is dropped by the plan ([PunchClock.State.pruned]). */
    @Synchronized
    fun update(context: Context, change: (PunchClock.State) -> PunchClock.State) {
        val kept = state(context)
        val next = change(kept)
        if (next != kept) prefs(context).edit().putString(KEY_STATE, next.render()).commit()
    }

    /** After a reboot no reminder is on the screen any more: ones not logged ring again at the next plan. */
    fun clearShown(context: Context) = update(context) { it.copy(shown = emptyMap()) }

    /** The snooze length picked last, 10 minutes at first. */
    fun snoozeMinutes(context: Context): Int = PunchClock.minutes(prefs(context).getInt(KEY_SNOOZE, PunchClock.DEFAULT_SNOOZE), PunchClock.DEFAULT_SNOOZE)

    fun setSnoozeMinutes(context: Context, minutes: Int, at: LocalDateTime = LocalDateTime.now()) {
        prefs(context).edit().putInt(KEY_SNOOZE, PunchClock.minutes(minutes, PunchClock.DEFAULT_SNOOZE)).putString(KEY_SNOOZE_AT, at.toString()).apply()
    }

    /** When the snooze length was last picked, on the phone or the watch; null when not known. */
    fun snoozePickedAt(context: Context): LocalDateTime? =
        prefs(context).getString(KEY_SNOOZE_AT, null)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }

    /** The profile's shift words as the app last read them from the vault; null before the app has read the profile. */
    fun shiftWords(context: Context): List<String>? =
        prefs(context).getString(KEY_SHIFT_WORDS, null)?.split('\n')?.filter { it.isNotBlank() }?.takeIf { it.isNotEmpty() }

    fun keepShiftWords(context: Context, words: List<String>) {
        prefs(context).edit().putString(KEY_SHIFT_WORDS, words.joinToString("\n")).apply()
    }

    /** The alarms last planned for the watch, and the try waiting there ([PunchToWatch]). */
    fun watchPlan(context: Context): String? = prefs(context).getString(KEY_WATCH_PLAN, null)

    fun keepWatchPlan(context: Context, text: String) {
        prefs(context).edit().putString(KEY_WATCH_PLAN, text).apply()
    }

    fun watchTry(context: Context): String? = prefs(context).getString(KEY_WATCH_TRY, null)

    fun keepWatchTry(context: Context, text: String?) {
        prefs(context).edit().putString(KEY_WATCH_TRY, text).apply()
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

    /** Calls [onChange] after the watch changed a time; give the result to [stopWatching]. */
    fun watchTimes(context: Context, onChange: () -> Unit): SharedPreferences.OnSharedPreferenceChangeListener {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == KEY_FROM_WATCH) onChange() }
        prefs(context).registerOnSharedPreferenceChangeListener(listener)
        return listener
    }

    fun stopWatching(context: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(context).unregisterOnSharedPreferenceChangeListener(listener)
    }
}
