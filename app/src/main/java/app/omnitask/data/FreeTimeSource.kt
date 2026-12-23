package app.omnitask.data

import android.content.Context
import android.util.Log
import app.omnitask.model.DayFill
import app.omnitask.model.FreeTime
import app.omnitask.model.Profile
import app.omnitask.notify.PunchStore
import app.omnitask.notify.Scheduler
import app.omnitask.time.*
import app.omnitask.ui.DayFillMode
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

/**
 * Reads what the free time view is made from ([FreeTime]), the one way for the home screen widget and the secretary
 * page's panel, so both say the same: the calendars as the punch clock reads them ([Scheduler.readPunch], shift
 * calendars included even when switched off in Omni's list), the wake and bed times of the profile note, and the sleeps the watch
 * recorded ([RunLogSync.sleeps]).
 */
object FreeTimeSource {
    private const val TAG = "FreeTime"
    private const val PREFS = "omni-freetime"
    private const val PROFILE = "profile"

    sealed interface Read {
        /** Today and every day to the end of next month. [noHolidays]: the phone has no holiday calendar, so the day job is counted on them. */
        data class Ok(val days: List<FreeTime.Day>, val noHolidays: Boolean) : Read
        /** The calendars could not be read: nothing is known, so nothing is said to be free. */
        data object NoCalendar : Read
    }

    /** Reads the calendars and the vault: not on the main thread. */
    fun load(context: Context, now: LocalDateTime): Read {
        val today = now.date
        val month = LocalDate(today.year, today.monthNumber, 1)
        val last = month.plusMonths(2).minusDays(1)
        // From the start of this month at least: a shift early in it says the month is posted.
        val from = minOf(month, today.minusDays(BACK_DAYS))
        // Two days past the last one: a night shift the morning after makes its evening short.
        val input = Scheduler.readPunch(context, now, (last.toEpochDays() - today.toEpochDays()) + 2L, from, strict = true)
        if (!input.read) return Read.NoCalendar
        val memory = DayFill.decode(context.getSharedPreferences(DayFillMode.PREFS, Context.MODE_PRIVATE).getString(DayFillMode.MEMORY, null)) ?: DayFill.Memory()
        val inp = DayFill.Input(emptyList(), input.events, profile(context, input.profile), input.facts, now, memory, sleeps = RunLogSync.sleeps(context))
        return Read.Ok(FreeTime.days(inp, today, last), noHolidays = input.warning == PunchStore.Warning.NO_HOLIDAYS)
    }

    private const val BACK_DAYS = 3L

    /** The profile note; when the vault cannot be read just now, as it was read last, and before that [otherwise]. */
    private fun profile(context: Context, otherwise: Profile): Profile {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val text = runCatching { Scheduler.readVaultFile(context, Profile.PATH) ?: Scheduler.readVaultFile(context, Profile.LEGACY_PATH) }
            .onFailure { Log.w(TAG, "profile not read, the last one stays", it) }.getOrNull()
        if (text != null) prefs.edit().putString(PROFILE, text).apply()
        val known = text ?: prefs.getString(PROFILE, null) ?: return otherwise
        return Profile.parse(known)
    }
}
