package app.omnitask.model

import app.omnitask.notify.CalendarEvent
import app.omnitask.notify.NotifySettings
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import app.omnitask.time.*

/**
 * Full-screen reminders to punch the time clock in and out (owner, 2026-12-21): the day job Monday to Friday 08:30 to
 * 16:30 when it runs ([RealDay.jobOn] skips public holidays and days away), and every shift, even on a holiday.
 * Work that touches or overlaps is one round: punch in at its first start, out at its last end. A shift with no hours
 * (all day) starts at 08:30 and its end is asked on the punch-in screen; until the owner picks, it ends at 16:30.
 * Punch in rings [NotifySettings.punchLeadMinutes] before the start, punch out at the end, and each rings again after
 * a snooze until the owner taps that it is logged. What was logged, shown and snoozed is kept on the phone ([State]).
 */
object PunchClock {

    const val DEFAULT_LEAD = 60
    const val DEFAULT_SNOOZE = 10
    /** The lead chips in the settings (minutes); any other lead can be typed. */
    val LEAD_PRESETS = listOf(30, 45, 60, 90, 120)
    val SNOOZE_PRESETS = listOf(5, 10, 15, 30)
    /** The longest lead or snooze that can be typed, as in the settings field. */
    const val MAX_MINUTES = 600

    /** An all-day shift starts here; its end is asked, and is [DEFAULT_END] until the owner picks one. */
    val ALL_DAY_START: LocalTime = LocalTime.of(8, 30)
    val DEFAULT_END: LocalTime = LocalTime.of(16, 30)
    /** The ends offered on the punch-in screen; 00:30 is the night after. */
    val END_CHOICES: List<LocalTime> = listOf(LocalTime.of(16, 30), LocalTime.of(20, 30), LocalTime.of(0, 30))

    /** Alarms are set this far ahead; every rescan sets the later ones. */
    const val HORIZON_HOURS = 48L
    /** A punch out nobody tapped still rings (after a reboot, say) for this long after the round ended. */
    const val LATE_OUT_HOURS = 12L
    /**
     * A round running into the planned days is looked for this many days back at most: a chain of shifts and day jobs
     * longer than this starts (and takes its ids from) the cut.
     */
    const val MAX_BACK_DAYS = 7L
    /** The calendars are read this many days before today, enough for the plan's yesterday and [MAX_BACK_DAYS] before it. */
    const val READ_BACK_DAYS = MAX_BACK_DAYS + 2
    /**
     * What is kept for a round the plan no longer sees (a calendar that could not be read, a round moved) is dropped
     * once the round started this many days ago, past any round a plan can still reach ([READ_BACK_DAYS]).
     */
    const val KEEP_DAYS = READ_BACK_DAYS + 1

    enum class Kind { IN, OUT }

    /** One round of work, from the first punch in to the last punch out. */
    data class Block(
        val start: LocalDateTime,
        val end: LocalDateTime,
        /** The day of an all-day shift in this round, whose end the punch-in screen asks; null when every end is known. */
        val askDay: LocalDate? = null,
        /** Whether the day job is part of this round. */
        val hasJob: Boolean = false,
        /** Whether a shift alone ends the round (the day job does not end with it): the punch-out screen says "เลิกเวรแล้ว", not "เลิกงานแล้ว". */
        val endsWithShift: Boolean = false,
    ) {
        val askEnd: Boolean get() = askDay != null

        /** Stable for the same round across rescans: "punch-in-2026-12-21T08:30". */
        fun id(kind: Kind): String = "punch-${kind.name.lowercase()}-$start"

        /** For an intent extra: "start|end|askDay or -|1 or 0|1 or 0". */
        fun encode(): String = listOf(start, end, askDay ?: "-", if (hasJob) "1" else "0", if (endsWithShift) "1" else "0").joinToString("|")

        companion object {
            fun decode(s: String?): Block? {
                val f = s?.split('|')?.takeIf { it.size == 5 } ?: return null
                return runCatching {
                    Block(LocalDateTime.parse(f[0]), LocalDateTime.parse(f[1]), f[2].takeIf { it != "-" }?.let(LocalDate::parse), f[3] == "1", f[4] == "1")
                }.getOrNull()
            }
        }
    }

    /** One alarm to set: [at] is when it rings, which is now for one that is late. */
    data class Alarm(val kind: Kind, val block: Block, val at: LocalDateTime) {
        val id: String get() = block.id(kind)
    }

    /** What the phone keeps: alarms logged, when each last showed, pending snoozes, and the ends picked for all-day shifts. */
    data class State(
        val done: Set<String> = emptySet(),
        val shown: Map<String, LocalDateTime> = emptyMap(),
        val snoozed: Map<String, LocalDateTime> = emptyMap(),
        val ends: Map<LocalDate, LocalTime> = emptyMap(),
    ) {
        fun logged(id: String) = copy(done = done + id, snoozed = snoozed - id)
        fun showedAt(id: String, at: LocalDateTime) = copy(shown = shown + (id to at))
        fun snooze(id: String, until: LocalDateTime) = copy(snoozed = snoozed + (id to until))
        fun endOn(day: LocalDate, time: LocalTime) = copy(ends = ends + (day to time))

        /**
         * Without what no plan needs any more, so the store stays small. An entry of a round in [rounds] (the rounds the
         * plan sees now, [PunchClock.rounds]) is kept until the round is stale (its end plus [LATE_OUT_HOURS]), however
         * long ago it started; an entry of any other round once it started [KEEP_DAYS] ago. The end picked for a day is
         * kept while a round in [rounds] covers that day, or for [KEEP_DAYS].
         */
        fun pruned(now: LocalDateTime, rounds: List<Block>): State {
            val cut = now.minusDays(KEEP_DAYS)
            val byStart = rounds.associateBy { it.start }
            fun keep(id: String): Boolean {
                val start = startOf(id) ?: return false
                val round = byStart[start] ?: return start >= cut
                return now < round.end.plusHours(LATE_OUT_HOURS)
            }
            fun keepEnd(d: LocalDate) = d >= cut.date || rounds.any { d >= it.start.date && d <= it.end.date }
            return State(done.filter(::keep).toSet(), shown.filterKeys(::keep), snoozed.filterKeys(::keep), ends.filterKeys(::keepEnd))
        }

        /** One entry a line: "done ID", "shown ID TIME", "snooze ID TIME", "end DAY HH:MM". */
        fun render(): String = buildList {
            done.sorted().forEach { add("done $it") }
            shown.forEach { (id, at) -> add("shown $id $at") }
            snoozed.forEach { (id, at) -> add("snooze $id $at") }
            ends.forEach { (d, t) -> add("end $d ${hhmm(t.hour, t.minute)}") }
        }.joinToString("\n")

        companion object {
            /** Reads [render]'s lines; a line it cannot read is left out. */
            fun parse(text: String?): State {
                var s = State()
                text.orEmpty().lines().forEach { line ->
                    val f = line.trim().split(' ')
                    runCatching {
                        when {
                            f.size == 2 && f[0] == "done" -> s = s.copy(done = s.done + f[1])
                            f.size == 3 && f[0] == "shown" -> s = s.showedAt(f[1], LocalDateTime.parse(f[2]))
                            f.size == 3 && f[0] == "snooze" -> s = s.snooze(f[1], LocalDateTime.parse(f[2]))
                            f.size == 3 && f[0] == "end" -> s = s.endOn(LocalDate.parse(f[1]), LocalTime.parse(f[2]))
                        }
                    }
                }
                return s
            }
        }
    }

    /** When the round of alarm [id] starts, read from the id; null for an id that is not a punch alarm. */
    fun startOf(id: String): LocalDateTime? =
        Kind.entries.firstNotNullOfOrNull { k -> id.removePrefix("punch-${k.name.lowercase()}-").takeIf { it != id } }
            ?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }

    /** A lead or snooze the owner set: one from 1 to [MAX_MINUTES], or [default] for anything else (0, below 0, blank). */
    fun minutes(value: Int?, default: Int): Int = value?.takeIf { it in 1..MAX_MINUTES } ?: default

    fun lead(settings: NotifySettings): Int = minutes(settings.punchLeadMinutes, DEFAULT_LEAD)

    private class Piece(val start: LocalDateTime, val end: LocalDateTime, val shift: Boolean, val askDay: LocalDate?)

    /**
     * The rounds that have any part from [from] to [to] (both days included). Events of calendars labelled as someone
     * else's are left out. [ends]: the end the owner picked for the all-day shift of each day.
     * The pieces are built from a day before the earliest shift that reaches into the range, and further back a day
     * at a time while the first round still starts on the first day built (up to [MAX_BACK_DAYS] before [from]), so a
     * round that began before [from] (the job, a night shift, all-day shifts, the job again) keeps its first start, and
     * its ids, whatever day it is planned on.
     */
    fun blocks(
        from: LocalDate, to: LocalDate, events: List<CalendarEvent>, profile: Profile, facts: RealDay.Facts,
        ends: Map<LocalDate, LocalTime> = emptyMap(),
    ): List<Block> {
        val rangeStart = from.atStartOfDay()
        val rangeEnd = to.plusDays(1).atStartOfDay()
        val shifts = events.filter { RealDay.isShift(it, profile, facts) && !facts.isOthers(it) }
        // An all-day event ends at the next midnight.
        fun lastDay(e: CalendarEvent) = maxOf(e.begin.date, e.end.minusNanos(1).date)
        fun reaches(e: CalendarEvent, lo: LocalDateTime, hi: LocalDateTime) =
            if (e.allDay) lastDay(e) >= lo.date && e.begin.date < hi.date else e.end > e.begin && e.end > lo && e.begin < hi
        fun inRange(b: Block) = b.end > rangeStart && b.start < rangeEnd
        fun build(first: LocalDate): List<Block> {
            val lo = first.atStartOfDay()
            val days = generateSequence(first) { it.plusDays(1) }.takeWhile { it <= to }.toList()
            val pieces = ArrayList<Piece>()
            facts.job?.let { job ->
                days.filter { RealDay.jobOn(it, events, facts) }.forEach { d -> pieces += Piece(d.atTime(job.from), d.atTime(job.to), false, null) }
            }
            shifts.filter { reaches(it, lo, rangeEnd) }.forEach { e ->
                if (!e.allDay) {
                    pieces += Piece(e.begin, e.end, true, null)
                    return@forEach
                }
                days.filter { it >= e.begin.date && it <= lastDay(e) }.forEach { d ->
                    val start = d.atTime(ALL_DAY_START)
                    var end = d.atTime(ends[d] ?: DEFAULT_END)
                    // An end at or before the start is the night after (00:30).
                    if (end <= start) end = end.plusDays(1)
                    pieces += Piece(start, end, true, d)
                }
            }
            return merge(pieces)
        }
        val earliest = shifts.filter { reaches(it, rangeStart, rangeEnd) }.minOfOrNull { it.begin.date }
        val floor = from.minusDays(MAX_BACK_DAYS)
        var first = minOf(from, earliest ?: from).minusDays(1)
        while (true) {
            val merged = build(first)
            // Only the first round can run on from a day before the ones built; once it starts after the first day,
            // nothing earlier joins it.
            val head = merged.firstOrNull(::inRange)
            if (head == null || head.start.date > first || first <= floor) return merged.filter(::inRange)
            first = first.minusDays(1)
        }
    }

    /** Pieces that touch or overlap (no gap) are one round. */
    private fun merge(pieces: List<Piece>): List<Block> {
        val out = ArrayList<Block>()
        var group = ArrayList<Piece>()
        fun close() {
            if (group.isEmpty()) return
            val end = group.maxOf { it.end }
            out += Block(
                start = group.minOf { it.start }, end = end, askDay = group.firstNotNullOfOrNull { it.askDay },
                hasJob = group.any { !it.shift },
                // The day job ending at the same time makes it "เลิกงานแล้ว"; only a shift alone at the end is "เลิกเวรแล้ว".
                endsWithShift = group.any { it.shift && it.end == end } && group.none { !it.shift && it.end == end },
            )
            group = ArrayList()
        }
        pieces.sortedBy { it.start }.forEach { p ->
            if (group.isNotEmpty() && p.start > group.maxOf { it.end }) close()
            group += p
        }
        close()
        return out
    }

    /**
     * The punch alarms to set at [now]: none when the switch is off. Each round's punch in rings the lead before its
     * start and its punch out at its end; one that was logged is left out, one that is snoozed rings at the snooze,
     * and one whose time has passed without being shown (the phone was off) rings now. One that was shown and not
     * tapped since rings again [snoozeMinutes] after it showed, and every [snoozeMinutes] after that, so it never goes
     * quiet for good before "ลงเวลาแล้ว" or "เลื่อน" (the shade opened, the notification taken down by an update,
     * notifications not allowed). A punch in stops once its round is over; a punch out [LATE_OUT_HOURS] after.
     */
    fun plan(
        settings: NotifySettings, events: List<CalendarEvent>, profile: Profile, facts: RealDay.Facts, state: State, now: LocalDateTime,
        snoozeMinutes: Int = DEFAULT_SNOOZE,
    ): List<Alarm> {
        if (!settings.punchOn) return emptyList()
        val lead = lead(settings).toLong()
        val again = minutes(snoozeMinutes, DEFAULT_SNOOZE).toLong()
        val horizon = now.plusHours(HORIZON_HOURS)
        return rounds(settings, events, profile, facts, state, now).flatMap { b ->
            Kind.entries.mapNotNull { kind ->
                val id = b.id(kind)
                if (id in state.done) return@mapNotNull null
                val stale = if (kind == Kind.IN) b.end else b.end.plusHours(LATE_OUT_HOURS)
                if (now >= stale) return@mapNotNull null
                val set = state.snoozed[id] ?: if (kind == Kind.IN) b.start.minusMinutes(lead) else b.end
                // Shown for this time and not tapped since: it rings again a snooze length after it showed.
                val due = state.shown[id]?.takeIf { it >= set }?.plusMinutes(again) ?: set
                val at = if (due > now) due else now
                if (at > horizon || at >= stale) null else Alarm(kind, b, at)
            }
        }.sortedBy { it.at }
    }

    /**
     * The rounds [plan] looks at, at [now]: from yesterday, for a round still running or a punch out still due, and far
     * enough ahead for the lead. [State.pruned] keeps what these need.
     */
    fun rounds(settings: NotifySettings, events: List<CalendarEvent>, profile: Profile, facts: RealDay.Facts, state: State, now: LocalDateTime): List<Block> =
        blocks(now.date.minusDays(1), now.plusHours(HORIZON_HOURS).plusMinutes(lead(settings).toLong()).date, events, profile, facts, state.ends)

    /**
     * The switch was turned on at [onAt] and the calendars are read at [now]: the punch in of a round that had already
     * started, and a punch out whose time had already passed, are counted as done. Everything else rings, a punch in
     * whose lead has passed but whose round has not started included. [settings] has the switch on.
     */
    fun switchedOn(
        settings: NotifySettings, events: List<CalendarEvent>, profile: Profile, facts: RealDay.Facts, state: State, now: LocalDateTime,
        onAt: LocalDateTime = now,
    ): State = plan(settings, events, profile, facts, state, now)
        .filter { if (it.kind == Kind.IN) it.block.start <= onAt else it.block.end < onAt }
        .fold(state) { s, a -> s.logged(a.id) }

    /**
     * What a plan keeps ([keep]) and rings by ([ringBy]), and whether the switch-on time is [settled] (to be cleared).
     * [ringBy] is [keep] unless the calendars were not read.
     */
    class Planning(val keep: State, val ringBy: State, val settled: Boolean)

    /**
     * Decides [Planning] for a plan at [now] from the kept [state], the switch-on time [onAt] not settled yet (null when
     * none) and whether the calendars were [read]. Read: what was due at [onAt] counts as done ([switchedOn]) and is
     * kept, [onAt] is settled, and what no plan needs is dropped by the rounds seen ([State.pruned]). Not read: the
     * rounds seen are the day job's only, so only entries over [KEEP_DAYS] old go, and the skip at [onAt] holds for this
     * plan only and is not kept, as a shift after the job keeps the job's punch out id with a later end; [onAt] stays
     * for the first plan that reads the calendars.
     */
    fun planning(
        settings: NotifySettings, events: List<CalendarEvent>, profile: Profile, facts: RealDay.Facts, state: State, now: LocalDateTime,
        onAt: LocalDateTime?, read: Boolean,
    ): Planning {
        if (read) {
            val on = if (onAt != null) switchedOn(settings, events, profile, facts, state, now, onAt) else state
            val keep = on.pruned(now, rounds(settings, events, profile, facts, on, now))
            return Planning(keep, keep, settled = onAt != null)
        }
        val keep = state.pruned(now, emptyList())
        val ringBy = if (onAt != null) switchedOn(settings, events, profile, facts, keep, now, onAt) else keep
        return Planning(keep, ringBy, settled = false)
    }

    // What the full-screen reminder says (the owner's mock, version 5).

    fun title(kind: Kind): String = if (kind == Kind.IN) tr("ทาบบัตรเข้างาน", "Punch in") else tr("ทาบบัตรออก", "Punch out")

    /** The orange line: "เริ่ม 08:30 อีก 60 นาที" (just "เริ่ม 08:30" once it has started), or "เลิกงานแล้ว" / "เลิกเวรแล้ว". */
    fun mainLine(kind: Kind, block: Block, now: LocalDateTime): String {
        if (kind == Kind.OUT) return if (block.endsWithShift) tr("เลิกเวรแล้ว", "Shift over") else tr("เลิกงานแล้ว", "Work over")
        val start = hm(block.start)
        val seconds = ChronoUnit.SECONDS.between(now, block.start)
        if (seconds <= 0) return tr("เริ่ม $start", "Starts $start")
        val left = (seconds + 59) / 60
        return tr("เริ่ม $start อีก $left นาที", "Starts $start, in $left min")
    }

    /**
     * The grey line: on punch in, when the round ends ("วันนี้เลิก 20:30 (มีเวรต่อ)" when a shift follows the job), or
     * null when the screen asks for the end; on punch out, "ยังไม่ได้ลงเวลาออก".
     */
    fun subLine(kind: Kind, block: Block): String? {
        if (kind == Kind.OUT) return tr("ยังไม่ได้ลงเวลาออก", "Not punched out yet")
        if (block.askEnd) return null
        val end = hm(block.end)
        return if (block.hasJob && block.endsWithShift) tr("วันนี้เลิก $end (มีเวรต่อ)", "Ends $end today (a shift follows)")
        else tr("วันนี้เลิก $end", "Ends $end today")
    }

    fun snoozeLabel(minutes: Int): String = tr("เลื่อน $minutes นาที", "Snooze $minutes min")

    /** A lead chip in the settings: "60 นาที", and "2 ชม." for two hours, as in the mock. */
    fun leadLabel(minutes: Int): String = if (minutes == 120) tr("2 ชม.", "2 hr") else tr("$minutes นาที", "$minutes min")

    private fun hm(t: LocalDateTime) = hhmm(t.hour, t.minute)
}
