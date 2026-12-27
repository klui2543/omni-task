package app.omnitask.data

import android.content.Context
import android.util.Log
import app.omnitask.model.FreeTime
import app.omnitask.model.RunPlan
import app.omnitask.model.RunSuggest
import app.omnitask.notify.Scheduler
import app.omnitask.time.*
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Reads what the next training session is suggested from ([RunSuggest]): the plan's two notes in the vault, the
 * calendars as the free time view reads them, and the runs and sleeps the watch recorded. It only reads the vault; the
 * last plan that could be read is kept on the phone.
 */
object RunAdvice {
    private const val TAG = "RunAdvice"
    private const val PREFS = "omni-run-advice"
    private const val NUMBERS = "numbers"
    private const val LONG_RUNS = "long"
    private const val READ_ON = "read-on"
    /** The sessions as suggested last. */
    private const val SUGGESTED = "suggested"
    /** The watch's data older than this can lack a run. */
    private const val FRESH_MS = 24 * 3_600_000L

    sealed interface Read {
        /**
         * [planFrom]: the plan could not be read now, so this is the one read on that day. [counting]: whether the
         * watch's runs are switched on at all, when [RunSuggest.Advice.done] is null.
         */
        data class Ok(val advice: RunSuggest.Advice, val planFrom: LocalDate? = null, val counting: Boolean = true) : Read
        /** No plan could be read, now or before: nothing is suggested. */
        data object NoPlan : Read
        /** Not read yet since the app opened. */
        data object Reading : Read
        /** The calendars could not be read. */
        data object NoCalendar : Read
    }

    /** Reads the calendars and the vault: not on the main thread. */
    @Synchronized
    fun load(context: Context, now: LocalDateTime): Read {
        val today = now.date
        val (plan, planFrom) = plan(context, today) ?: return Read.NoPlan
        val span = RunSuggest.span(today)
        val calendar = FreeTimeSource.calendar(context, now, span.start) ?: return Read.NoCalendar
        val inp = calendar.input
        val days = FreeTime.days(inp, span.start, span.endInclusive)
        val runs = runs(context, today)
        val advice = RunSuggest.advise(days, now, plan, { RunPlan.nights(inp.events, inp.profile, inp.facts, it) }, runs, RunLogSync.watchSleeps(context), RunSuggest.decode(prefs(context).getString(SUGGESTED, null).orEmpty()), syncedAt(context) ?: now)
        // What is past of it is kept, so a missed session is not suggested again and a new shift only moves what is still to come.
        prefs(context).edit().putString(SUGGESTED, RunSuggest.encode(advice.keep)).apply()
        return Read.Ok(advice, planFrom, RunLogSync.on)
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The plan as it is now, or as it was read last with the day of that; null when there is neither. */
    private fun plan(context: Context, today: LocalDate): Pair<RunSuggest.Plan, LocalDate?>? {
        val prefs = prefs(context)
        fun note(path: String) = runCatching { Scheduler.readVaultFile(context, path) }.onFailure { Log.w(TAG, "$path was not read", it) }.getOrNull()
        val numbers = note(RunSuggest.PATH)
        val long = note(RunPlan.PATH)
        val plan = if (numbers == null || long == null) null else RunSuggest.parse(numbers, long, today)
        if (plan != null) {
            prefs.edit().putString(NUMBERS, numbers).putString(LONG_RUNS, long).putString(READ_ON, today.toString()).apply()
            return plan to null
        }
        Log.w(TAG, "the plan is missing or not whole, the last one stays")
        val readOn = prefs.getString(READ_ON, null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        return RunSuggest.parse(prefs.getString(NUMBERS, null) ?: return null, prefs.getString(LONG_RUNS, null) ?: return null, today)?.let { it to readOn }
    }

    /** When the watch's data came in last, on the phone's clock. */
    private fun syncedAt(context: Context): LocalDateTime? = RunLogSync.doneAt(context)?.let { Instant.fromEpochMilliseconds(it).toLocalDateTime(TimeZone.currentSystemDefault()) }

    /** The runs of the last month and more; null when they are not known to be all: switched off, not read for a day, or a note that could not be. */
    private fun runs(context: Context, today: LocalDate) =
        (RunResults.notes(context, since = today.minusDays(31)) as? RunResults.Read.Ok)
            ?.takeIf { it.problem == null && System.currentTimeMillis() - (RunLogSync.doneAt(context) ?: 0L) < FRESH_MS }?.data?.runs
}
