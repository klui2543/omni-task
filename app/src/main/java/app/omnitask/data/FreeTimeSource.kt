package app.omnitask.data

import android.content.Context
import android.util.Log
import app.omnitask.model.DayFill
import app.omnitask.model.FreeTime
import app.omnitask.model.Profile
import app.omnitask.model.RealDay
import app.omnitask.notify.CalendarEvent
import app.omnitask.notify.PunchStore
import app.omnitask.notify.Scheduler
import app.omnitask.time.*
import app.omnitask.ui.CalendarStyles
import app.omnitask.ui.DayFillMode
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

/**
 * Reads what the free time view is made from ([FreeTime]), the one way for the home screen widget and the secretary
 * page's panel, so both say the same: the calendars as the punch clock reads them ([Scheduler.readPunch], shift
 * calendars included even when switched off in Omni's list), the profile note, and the sleeps the watch
 * recorded ([RunLogSync.sleeps]).
 */
object FreeTimeSource {
    private const val TAG = "FreeTime"
    private const val PREFS = "omni-freetime"
    private const val PROFILE = "profile"

    sealed interface Read {
        /**
         * Today and every day to the end of next month. [noHolidays]: the phone has no holiday calendar, so the day job is
         * counted on them. [theirs]: the partner's events when they were read.
         */
        data class Ok(val days: List<FreeTime.Day>, val noHolidays: Boolean, val partner: Partner = Partner.NONE, val theirs: List<CalendarEvent> = emptyList()) : Read
        /** The calendars could not be read: nothing is known, so nothing is said to be free. */
        data object NoCalendar : Read
    }

    /** The partner's calendar: not known which it is, known but not read, or read into [FreeTime.Day.both]. */
    enum class Partner { NONE, UNREAD, READ }

    /** The calendars, the profile and the watch's sleeps, as the free time is counted from. */
    internal data class Calendar(val input: DayFill.Input, val facts: RealDay.Facts, val last: LocalDate, val warning: PunchStore.Warning?)

    /** Reads them from [back] or the start of this month, whichever is earlier, to the end of next month ([Calendar.last]); null when the calendars could not be read. */
    internal fun calendar(context: Context, now: LocalDateTime, back: LocalDate): Calendar? {
        val today = now.date
        val month = LocalDate(today.year, today.monthNumber, 1)
        val last = month.plusMonths(2).minusDays(1)
        // From the start of this month at least: a shift early in it says the month is posted.
        val from = minOf(month, back)
        // Two days past the last one: a shift there tells that the days before it are posted.
        val input = Scheduler.readPunch(context, now, (last.toEpochDays() - today.toEpochDays()) + 2L, from, strict = true)
        if (!input.read) return null
        val memory = DayFill.decode(context.getSharedPreferences(DayFillMode.PREFS, Context.MODE_PRIVATE).getString(DayFillMode.MEMORY, null)) ?: DayFill.Memory()
        val inp = DayFill.Input(emptyList(), input.events, profile(context, input.profile), input.facts, now, memory, sleeps = RunLogSync.sleeps(context))
        return Calendar(inp, input.facts, last, input.warning)
    }

    /** Reads the calendars and the vault: not on the main thread. [partner]: with the time the partner is free too, for the panel and the widget. */
    fun load(context: Context, now: LocalDateTime, partner: Boolean = false): Read {
        val today = now.date
        val (inp, facts, last, warning) = calendar(context, now, today.minusDays(BACK_DAYS)) ?: return Read.NoCalendar
        val days = FreeTime.days(inp, today, last)
        val noHolidays = warning == PunchStore.Warning.NO_HOLIDAYS
        if (!partner) return Read.Ok(days, noHolidays)
        val theirs = facts.othersCalendars.filter(CalendarStyles::isPartner).toSet()
        if (partnerMissing(context)) return Read.Ok(days, noHolidays, Partner.UNREAD)
        if (theirs.isEmpty()) return Read.Ok(days, noHolidays)
        val events = partnerEvents(context, theirs, today, last) ?: return Read.Ok(days, noHolidays, Partner.UNREAD)
        return Read.Ok(FreeTime.withPartner(days, events, PartnerAnswers.all(context)), noHolidays, Partner.READ, events)
    }

    /**
     * Whether a calendar switched on as the partner's can't be seen just now: one read from Google directly (its id is
     * below zero) while that reading is switched off. Without it their time would look free. With the reading on, one that
     * Google's list no longer has is gone (or the phone shows it now, under another id), so it holds nothing back.
     */
    internal fun partnerMissing(context: Context): Boolean =
        !GoogleReadMode.isOn(context) && CalendarStyles.partners().any { it < 0 }

    /**
     * The events of the partner's calendars, switched off in Omni's list or not. Null when they could not be read or
     * the phone does not keep them (hidden or not synced): an empty answer would read as free all day. A calendar read
     * from Google directly that has no event at all counts as not read, as its copy looks the same when Google never answered.
     */
    private fun partnerEvents(context: Context, ids: Set<Long>, from: LocalDate, to: LocalDate): List<CalendarEvent>? {
        val found = CalendarReader.calendars(context).filter { it.id in ids }
        val kept = found.all { c -> if (c.direct) GoogleOnlyCalendars.events(context).any { it.calendarId == c.id } else c.visible && (c.sync || c.source == null) }
        if (!kept || found.map { it.id }.toSet() != ids) return null
        return runCatching { CalendarReader.events(context, from.atStartOfDay(), to.plusDays(1).atStartOfDay(), calendars = ids, strict = true) }
            .onFailure { Log.w(TAG, "the partner's calendar was not read", it) }.getOrNull()
    }

    private const val BACK_DAYS = 3L

    /** The profile note; when the vault cannot be read just now, as it was read last, and before that [otherwise]. */
    internal fun profile(context: Context, otherwise: Profile): Profile {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val text = runCatching { Scheduler.readVaultFile(context, Profile.PATH) ?: Scheduler.readVaultFile(context, Profile.LEGACY_PATH) }
            .onFailure { Log.w(TAG, "profile not read, the last one stays", it) }.getOrNull()
        if (text != null) prefs.edit().putString(PROFILE, text).apply()
        val known = text ?: prefs.getString(PROFILE, null) ?: return otherwise
        return Profile.parse(known)
    }
}
