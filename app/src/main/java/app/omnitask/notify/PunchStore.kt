package app.omnitask.notify

import android.content.Context
import android.content.SharedPreferences
import app.omnitask.model.PunchClock
import kotlinx.datetime.LocalDateTime
import app.omnitask.time.*

/**
 * What the punch clock reminders keep on this phone only (nothing goes to the vault or the calendar): which alarms
 * were logged, shown and snoozed, the ends picked for all-day shifts ([PunchClock.State]), the last snooze length,
 * the profile's shift words for planning in the background, and when the calendars last could not be read.
 */
object PunchStore {

    private const val PREFS = "omni-punch"
    private const val KEY_STATE = "state"
    private const val KEY_SNOOZE = "snoozeMinutes"
    private const val KEY_SHIFT_WORDS = "shiftWords"
    private const val KEY_READ_ERROR = "readError"

    private fun prefs(context: Context): SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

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

    /** When the last plan could not read the calendars, for the settings to say so; null when the last read worked. */
    fun readError(context: Context): String? = prefs(context).getString(KEY_READ_ERROR, null)

    fun setReadError(context: Context, at: LocalDateTime?) {
        prefs(context).edit().apply { if (at == null) remove(KEY_READ_ERROR) else putString(KEY_READ_ERROR, hhmm(at.hour, at.minute)) }.apply()
    }
}
