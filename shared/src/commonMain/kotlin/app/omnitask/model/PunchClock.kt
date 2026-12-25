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
 * Punch in rings [NotifySettings.punchLeadMinutes] before the start (a night round its own lead, [leadFor]), punch out
 * [NotifySettings.punchOutDelayMinutes] after the end, and each rings again after
 * a snooze until the owner taps that it is logged. What was logged, shown and snoozed is kept on the phone ([State]).
 */
object PunchClock {

    const val DEFAULT_LEAD = 60
    const val DEFAULT_SNOOZE = 10
    /** The lead chips in the settings (minutes); any other lead can be typed. */
    val LEAD_PRESETS = listOf(30, 45, 60, 90, 120)
    val SNOOZE_PRESETS = listOf(5, 10, 15, 30)
    /** The punch out delay chips (minutes after the end, 0 is on time); any other delay can be typed. */
    val OUT_DELAY_PRESETS = listOf(0, 10, 15, 30, 60)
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

    /** A day of the job said to be off ([off]), or taken back, at [at], held on the reminder [id]. */
    data class Off(val off: Boolean, val at: LocalDateTime, val id: String? = null) {
        fun render(day: LocalDate): String = "${if (off) "off" else "on"} $day $at" + (id?.let { " $it" } ?: "")
    }

    /**
     * The day of the job that "วันนี้หยุด" on the reminder of [block] means at [now]: today when the round has the job
     * today, else its next day of the job (a night shift's reminder the evening before), else its last (a punch out
     * tapped after midnight). Null for a round of shifts only, which has no such button. [known]: the days the round's
     * job pieces are on, where the calendars were read; without them every weekday the round covers, holidays included.
     */
    fun offDay(block: Block, now: LocalDateTime, known: List<LocalDate> = emptyList(), job: RealDay.Job = RealDay.Job.WEEKDAYS): LocalDate? {
        if (!block.hasJob) return null
        val days = known.sorted().ifEmpty {
            generateSequence(block.start.date) { it.plusDays(1) }.takeWhile { it <= block.end.date }
                .filter { it.dayOfWeek in job.days && it.atTime(job.from) < block.end && it.atTime(job.to) > block.start }.toList()
        }
        return days.firstOrNull { it >= now.date } ?: days.lastOrNull()
    }

    /**
     * Whether [block] is more than the day job, so a shift of it still rings with the job off: it does not run the
     * job's own hours, or a shift ends it or has its end asked.
     */
    fun shiftStays(block: Block, job: RealDay.Job = RealDay.Job.WEEKDAYS): Boolean =
        block.askDay != null || block.endsWithShift || block.start.time != job.from || block.end != block.start.date.atTime(job.to)

    fun offLabel(): String = tr("กดค้าง วันนี้หยุด", "Hold: day off")
    fun offDone(): String = tr("หยุดงานประจำแล้ว", "Day job off")
    fun offShiftStays(): String = tr("เวรยังเตือน", "Shifts still ring")
    fun offUndo(): String = tr("กดผิด เอาเตือนคืน", "Undo, remind me")

    /** What the phone keeps: alarms logged, when each last showed, pending snoozes, and the ends picked for all-day shifts. */
    data class State(
        val done: Set<String> = emptySet(),
        val shown: Map<String, LocalDateTime> = emptyMap(),
        val snoozed: Map<String, LocalDateTime> = emptyMap(),
        val ends: Map<LocalDate, LocalTime> = emptyMap(),
        /** Punch ins said to be logged well before work, asked about again when their snooze ends ([punched]). */
        val claimed: Set<String> = emptySet(),
        /** "วันนี้หยุด" held, or taken back, for a day of the job; the later tap holds. */
        val off: Map<LocalDate, Off> = emptyMap(),
    ) {
        fun offDays(): Set<LocalDate> = off.filterValues { it.off }.keys

        /** "วันนี้หยุด" ([isOff]) or its undo for [day], tapped at [at]; one older than what is kept changes nothing. */
        fun dayOff(day: LocalDate, isOff: Boolean, at: LocalDateTime, id: String? = null): State =
            if (off[day]?.let { it.at >= at } == true) this else copy(off = off + (day to Off(isOff, at, id)))

        /** Alarm [id] as never shown or snoozed, so it rings as soon as it is due. */
        fun anew(id: String) = copy(shown = shown - id, snoozed = snoozed - id)

        fun logged(id: String) = copy(done = done + id, snoozed = snoozed - id, claimed = claimed - id)

        /** "ลงเวลาแล้ว" at [at]: logged for good, or for a punch in still to be asked about ([askAt]), quiet until then. */
        fun punched(id: String, at: LocalDateTime): State = askAt(id, at)?.let { claim(id, it) } ?: logged(id)

        fun claim(id: String, until: LocalDateTime) = copy(snoozed = snoozed + (id to until), claimed = claimed + id)
        fun showedAt(id: String, at: LocalDateTime) = copy(shown = shown + (id to at))
        fun snooze(id: String, until: LocalDateTime) = copy(snoozed = snoozed + (id to until), claimed = claimed - id)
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
            return State(done.filter(::keep).toSet(), shown.filterKeys(::keep), snoozed.filterKeys(::keep), ends.filterKeys(::keepEnd), claimed.filter(::keep).toSet(), off.filterKeys { it >= cut.date })
        }

        /** One entry a line: "done ID", "shown ID TIME", "snooze ID TIME", "end DAY HH:MM", "claim ID". */
        fun render(): String = buildList {
            done.sorted().forEach { add("done $it") }
            shown.forEach { (id, at) -> add("shown $id $at") }
            snoozed.forEach { (id, at) -> add("snooze $id $at") }
            ends.forEach { (d, t) -> add("end $d ${hhmm(t.hour, t.minute)}") }
            claimed.sorted().forEach { add("claim $it") }
            off.forEach { (d, o) -> add(o.render(d)) }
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
                            f.size == 2 && f[0] == "claim" -> s = s.copy(claimed = s.claimed + f[1])
                            (f.size == 3 || f.size == 4) && (f[0] == "off" || f[0] == "on") -> s = s.dayOff(LocalDate.parse(f[1]), f[0] == "off", LocalDateTime.parse(f[2]), f.getOrNull(3))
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

    /** A punch in said to be logged is asked about again this many minutes before the round starts (owner, 2026-12-22, "Both"). */
    val ASK_AGAIN_MINUTES = listOf(30L, 10L)

    /** When to ask again about alarm [id], tapped as logged at [at]; null for a punch out, a try, or one tapped close to the start. */
    fun askAt(id: String, at: LocalDateTime): LocalDateTime? {
        if (!id.startsWith("punch-in-")) return null
        val start = startOf(id) ?: return null
        return ASK_AGAIN_MINUTES.map { start.minusMinutes(it) }.firstOrNull { it > at.plusMinutes(1) }
    }

    /**
     * When alarm [id], shown at [shown] and not tapped, rings again: [snoozeMinutes] later, or for one [claimed] at its
     * next [askAt] if that is sooner.
     */
    fun againAt(id: String, shown: LocalDateTime, claimed: Boolean, snoozeMinutes: Int): LocalDateTime {
        val again = shown.plusMinutes(snoozeMinutes.toLong())
        return if (claimed) minOf(again, askAt(id, shown) ?: again) else again
    }

    /**
     * Whether alarm [kind] of round [b] counts as logged in [state]: its own id, or for a punch in, the logged punch in
     * of a smaller round whose start lies inside [b] (a shift synced late and the round grew around it). The owner
     * (2026-12-21, "ไม่เตือน ถือว่าเข้าแล้ว"): punch in is not asked again; punch out is asked as usual.
     */
    fun isLogged(b: Block, kind: Kind, state: State): Boolean {
        if (b.id(kind) in state.done) return true
        if (kind == Kind.OUT) return false
        val prefix = "punch-${Kind.IN.name.lowercase()}-"
        return (state.done + (state.claimed - b.id(kind))).any { id -> id.startsWith(prefix) && startOf(id)?.let { it >= b.start && it < b.end } == true }
    }

    /** A lead or snooze the owner set: one from 1 to [MAX_MINUTES], or [default] for anything else (0, below 0, blank). */
    fun minutes(value: Int?, default: Int): Int = value?.takeIf { it in 1..MAX_MINUTES } ?: default

    fun lead(settings: NotifySettings): Int = minutes(settings.punchLeadMinutes, DEFAULT_LEAD)

    fun nightLead(settings: NotifySettings): Int = minutes(settings.punchNightLeadMinutes, DEFAULT_LEAD)

    /**
     * Whether a round starting at [time] is a night one (owner, 2026-12-24, "Let me set": the owner sets the span). The
     * start alone decides, so an evening shift that ends after midnight is not. A span whose two ends are the same
     * is no night at all, so a span half set never moves the day job's reminder.
     */
    fun isNightStart(time: LocalTime, settings: NotifySettings): Boolean {
        val from = settings.punchNightFrom
        val to = settings.punchNightTo
        return when {
            from == to -> false
            from < to -> time >= from && time < to
            else -> time >= from || time < to
        }
    }

    /** The lead of a round that starts at [start]: the night one when that is on and the round starts in the night. */
    fun leadFor(start: LocalDateTime, settings: NotifySettings): Int =
        if (settings.punchNightOn && isNightStart(start.time, settings)) nightLead(settings) else lead(settings)

    /** When the punch in of a round that starts at [start] rings. */
    private fun inAt(start: LocalDateTime, settings: NotifySettings): LocalDateTime = start.minusMinutes(leadFor(start, settings).toLong())

    /** How long after a round's end its punch out rings: 0 to [MAX_MINUTES], on time for anything else. */
    fun outDelay(settings: NotifySettings): Int = settings.punchOutDelayMinutes.takeIf { it in 0..MAX_MINUTES } ?: 0

    /** When the punch out of [b] first rings: its end plus the delay the owner set (2026-12-23, ก). */
    private fun outAt(b: Block, settings: NotifySettings): LocalDateTime = b.end.plusMinutes(outDelay(settings).toLong())

    /** One piece of work: a day of the job ([event] null) or a shift from [event]. */
    private class Piece(val start: LocalDateTime, val end: LocalDateTime, val shift: Boolean, val askDay: LocalDate?, val event: CalendarEvent? = null)

    /** A round with the pieces it was merged from, oldest first. */
    private class Round(val block: Block, val pieces: List<Piece>)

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
    ): List<Block> = roundsFrom(from, to, events, profile, facts, ends).map { it.block }

    /** [blocks] with the pieces of each round, for the settings' look ahead ([preview]) to say where each comes from. */
    private fun roundsFrom(
        from: LocalDate, to: LocalDate, events: List<CalendarEvent>, profile: Profile, facts: RealDay.Facts,
        ends: Map<LocalDate, LocalTime>,
    ): List<Round> {
        val rangeStart = from.atStartOfDay()
        val rangeEnd = to.plusDays(1).atStartOfDay()
        val shifts = events.filter { RealDay.isShift(it, profile, facts) && !facts.isOthers(it) }
        // An all-day event ends at the next midnight.
        fun lastDay(e: CalendarEvent) = maxOf(e.begin.date, e.end.minusNanos(1).date)
        fun reaches(e: CalendarEvent, lo: LocalDateTime, hi: LocalDateTime) =
            if (e.allDay) lastDay(e) >= lo.date && e.begin.date < hi.date else e.end > e.begin && e.end > lo && e.begin < hi
        fun inRange(r: Round) = r.block.end > rangeStart && r.block.start < rangeEnd
        fun build(first: LocalDate): List<Round> {
            val lo = first.atStartOfDay()
            val days = generateSequence(first) { it.plusDays(1) }.takeWhile { it <= to }.toList()
            val pieces = ArrayList<Piece>()
            facts.job?.let { job ->
                days.filter { RealDay.jobOn(it, events, facts) }.forEach { d -> pieces += Piece(d.atTime(job.from), d.atTime(job.to), false, null) }
            }
            shifts.filter { reaches(it, lo, rangeEnd) }.forEach { e ->
                if (!e.allDay) {
                    pieces += Piece(e.begin, e.end, true, null, e)
                    return@forEach
                }
                days.filter { it >= e.begin.date && it <= lastDay(e) }.forEach { d ->
                    val start = d.atTime(ALL_DAY_START)
                    var end = d.atTime(ends[d] ?: DEFAULT_END)
                    // An end at or before the start is the night after (00:30).
                    if (end <= start) end = end.plusDays(1)
                    pieces += Piece(start, end, true, d, e)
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
            if (head == null || head.block.start.date > first || first <= floor) return merged.filter(::inRange)
            first = first.minusDays(1)
        }
    }

    /** Pieces that touch or overlap (no gap) are one round. */
    private fun merge(pieces: List<Piece>): List<Round> {
        val out = ArrayList<Round>()
        var group = ArrayList<Piece>()
        fun close() {
            if (group.isEmpty()) return
            val end = group.maxOf { it.end }
            val block = Block(
                start = group.minOf { it.start }, end = end, askDay = group.firstNotNullOfOrNull { it.askDay },
                hasJob = group.any { !it.shift },
                // The day job ending at the same time makes it "เลิกงานแล้ว"; only a shift alone at the end is "เลิกเวรแล้ว".
                endsWithShift = group.any { it.shift && it.end == end } && group.none { !it.shift && it.end == end },
            )
            out += Round(block, group)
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
     * start and its punch out the delay after its end; one that was logged is left out, one that is snoozed rings at the snooze,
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
        val again = minutes(snoozeMinutes, DEFAULT_SNOOZE)
        val horizon = now.plusHours(HORIZON_HOURS)
        return rounds(settings, events, profile, facts, state, now).flatMap { b ->
            Kind.entries.mapNotNull { kind ->
                val id = b.id(kind)
                if (isLogged(b, kind, state)) return@mapNotNull null
                val stale = if (kind == Kind.IN) b.end else b.end.plusHours(LATE_OUT_HOURS)
                if (now >= stale) return@mapNotNull null
                val set = state.snoozed[id] ?: if (kind == Kind.IN) inAt(b.start, settings) else outAt(b, settings)
                // Shown for this time and not tapped since: it rings again a snooze length after it showed.
                val due = state.shown[id]?.takeIf { it >= set }?.let { againAt(id, it, id in state.claimed, again) } ?: set
                val at = if (due > now) due else now
                if (at > horizon || at >= stale) null else Alarm(kind, b, at)
            }
        }.sortedBy { it.at }
    }

    /**
     * The card in the notification shade (owner's pick ก, 2026-12-21): the next punch not logged, with the time to count
     * down to ([target]: the round's start for a punch in, its end for a punch out) and when its alarm rings ([ringAt]:
     * the snooze if there is one, else the lead before the start, or the delay after the end). One whose round is over ([plan]'s
     * stale rule) is left out, and so is a punch out whose end is still to be asked on the punch-in screen (no time to
     * count to). The earliest target first, so a round whose punch in is not logged shows that, then its punch out.
     * Null when the switch is off or nothing is ahead.
     */
    data class Next(val kind: Kind, val block: Block, val target: LocalDateTime, val ringAt: LocalDateTime) {
        val id: String get() = block.id(kind)
    }

    fun next(
        settings: NotifySettings, events: List<CalendarEvent>, profile: Profile, facts: RealDay.Facts, state: State, now: LocalDateTime,
    ): Next? {
        if (!settings.punchOn) return null
        return ahead(settings, rounds(settings, events, profile, facts, state, now), state, now).firstOrNull()
    }

    /** Every punch of [blocks] still to be logged and with a time to count to, the earliest first. */
    private fun ahead(settings: NotifySettings, blocks: List<Block>, state: State, now: LocalDateTime): List<Next> {
        return blocks.flatMap { b ->
            Kind.entries.mapNotNull { kind ->
                if (isLogged(b, kind, state)) return@mapNotNull null
                // Said to be logged, and not asked about yet: the card goes on to the next punch.
                if (b.id(kind) in state.claimed && state.snoozed[b.id(kind)]?.let { it > now } == true) return@mapNotNull null
                if (kind == Kind.OUT && b.askDay != null && b.askDay !in state.ends) return@mapNotNull null
                val stale = if (kind == Kind.IN) b.end else b.end.plusHours(LATE_OUT_HOURS)
                if (now >= stale) return@mapNotNull null
                val target = if (kind == Kind.IN) b.start else b.end
                val ringAt = state.snoozed[b.id(kind)]?.takeIf { it > now } ?: if (kind == Kind.IN) inAt(b.start, settings) else outAt(b, settings)
                Next(kind, b, target, ringAt)
            }
        }.sortedBy { it.target }
    }

    /**
     * The punch after the card's one [n] (owner's pick ค, 2026-12-22), looked for [days] ahead, further than the alarms
     * so a Friday shows Monday. Null when there is none, or when it is the punch out of [n]'s own round and that end is
     * still to be asked: a later round would read as the next punch.
     */
    fun after(
        n: Next, settings: NotifySettings, events: List<CalendarEvent>, profile: Profile, facts: RealDay.Facts, state: State,
        now: LocalDateTime, days: Long,
    ): Next? {
        val ask = n.block.askDay
        if (n.kind == Kind.IN && ask != null && ask !in state.ends) return null
        val blocks = blocks(now.date.minusDays(1), now.date.plusDays(days), events, profile, facts, state.ends)
        return ahead(settings, blocks, state, now).firstOrNull { it.id != n.id && it.target >= n.target }
    }

    /** The card's title: "ทาบบัตรเข้างาน 08:00" or "ทาบบัตรออก 16:30". */
    fun nextTitle(n: Next): String = title(n.kind) + " " + hm(n.target)

    /** The card's second line: "ต่อไป: เข้า พรุ่งนี้ 08:30", the day left out for today and named after tomorrow. */
    fun nextAfter(n: Next, now: LocalDateTime): String {
        val kind = if (n.kind == Kind.IN) tr("เข้า", "in") else tr("ออก", "out")
        val day = when (n.target.date) {
            now.date -> ""
            now.date.plusDays(1) -> tr("พรุ่งนี้ ", "tomorrow ")
            now.date.minusDays(1) -> tr("เมื่อวาน ", "yesterday ")
            else -> {
                val i = n.target.date.dayOfWeek.ordinal
                tr(THAI_DAYS[i], n.target.date.dayOfWeek.name.take(3).lowercase().replaceFirstChar { it.uppercase() }) + " "
            }
        }
        return tr("ต่อไป: $kind $day${hm(n.target)}", "Next: $kind $day${hm(n.target)}")
    }

    private val THAI_DAYS = listOf("จันทร์", "อังคาร", "พุธ", "พฤหัส", "ศุกร์", "เสาร์", "อาทิตย์")

    /**
     * The rounds [plan] looks at, at [now]: from yesterday, for a round still running or a punch out still due, and far
     * enough ahead for the longest lead. [State.pruned] keeps what these need.
     */
    fun rounds(settings: NotifySettings, events: List<CalendarEvent>, profile: Profile, facts: RealDay.Facts, state: State, now: LocalDateTime): List<Block> =
        blocks(now.date.minusDays(1), now.plusHours(HORIZON_HOURS).plusMinutes(maxOf(lead(settings), if (settings.punchNightOn) nightLead(settings) else 0).toLong()).date, events, profile, facts, state.ends)

    /**
     * The switch was turned on at [onAt] and the calendars are read at [now]: the punch in of a round that had already
     * started, and a punch out whose time had already passed, are counted as done. Everything else rings, a punch in
     * whose lead has passed but whose round has not started included. [settings] has the switch on.
     */
    fun switchedOn(
        settings: NotifySettings, events: List<CalendarEvent>, profile: Profile, facts: RealDay.Facts, state: State, now: LocalDateTime,
        onAt: LocalDateTime = now,
    ): State = plan(settings, events, profile, facts, state, now)
        .filter { if (it.kind == Kind.IN) it.block.start <= onAt else outAt(it.block, settings) < onAt }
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
     * for the first plan that reads the calendars. Read, a round whose punch in counts as logged through a smaller
     * round inside it ([isLogged]) gets its own punch in id logged too, so the mark lives as long as the round does.
     */
    fun planning(
        settings: NotifySettings, events: List<CalendarEvent>, profile: Profile, facts: RealDay.Facts, state: State, now: LocalDateTime,
        onAt: LocalDateTime?, read: Boolean,
    ): Planning {
        if (read) {
            val on = if (onAt != null) switchedOn(settings, events, profile, facts, state, now, onAt) else state
            val seen = rounds(settings, events, profile, facts, on, now)
            val carried = seen.filter { it.id(Kind.IN) !in on.done && isLogged(it, Kind.IN, on) }
                .fold(on) { s, b -> s.copy(done = s.done + b.id(Kind.IN)) }
            val keep = carried.pruned(now, seen)
            return Planning(keep, keep, settled = onAt != null)
        }
        val keep = state.pruned(now, emptyList())
        val ringBy = if (onAt != null) switchedOn(settings, events, profile, facts, keep, now, onAt) else keep
        return Planning(keep, ringBy, settled = false)
    }

    /** How many days the settings look ahead ([preview]), today included. */
    const val PREVIEW_DAYS = 7L
    /** How many days after today the calendars are read for [preview]: a round of the last day can run into the next. */
    const val PREVIEW_READ_DAYS = PREVIEW_DAYS + 2

    /** What a piece of a round is, for the small line under it in the look ahead. */
    enum class SourceKind { JOB, SHIFT, NIGHT, ALL_DAY }

    /**
     * One piece of a round: the day job, or a shift from the calendar named [calendar] (null when the phone has no name
     * for it), with its event's [title].
     */
    data class Source(val kind: SourceKind, val start: LocalDateTime, val end: LocalDateTime, val calendar: String? = null, val title: String? = null)

    /**
     * One round in the look ahead: punch in at [inAt] (the lead before the start, the time its alarm is set for), punch
     * out at [outAt], which is null while the end of an all-day shift is still to be asked on the punch-in screen.
     */
    data class PreviewRow(val block: Block, val inAt: LocalDateTime, val outAt: LocalDateTime?, val sources: List<Source>)

    /**
     * The settings' look ahead (owner's pick ก, 2026-12-21): the names of the shift calendars, how many shifts they and
     * the profile's shift words gave for the next [PREVIEW_DAYS] days, and the rounds whose reminders are still ahead.
     */
    data class Preview(val shiftCalendars: List<String>, val shifts: Int, val rows: List<PreviewRow>)

    /**
     * What the punch clock will remind of in the next [PREVIEW_DAYS] days, from the rounds [plan] sets its alarms by
     * ([blocks], the same events, facts and picked ends). A round is listed when its punch in alarm rings today or in
     * the six days after, and one of its two reminders is still ahead and not logged. Shifts are counted when they are
     * not over yet and start before the look ahead ends and are in a shift calendar (a shift word in any other calendar
     * is still a row, but is not counted: the count proves the shift calendar itself was read). With the switch
     * off nothing is listed, as nothing rings.
     */
    fun preview(
        settings: NotifySettings, events: List<CalendarEvent>, profile: Profile, facts: RealDay.Facts, state: State, now: LocalDateTime,
    ): Preview {
        val end = now.date.plusDays(PREVIEW_DAYS)
        val names = facts.shiftCalendars.mapNotNull { facts.calendarNames[it] }.distinct().sorted()
        val shifts = events.count { it.calendarId in facts.shiftCalendars && RealDay.isShift(it, profile, facts) && !facts.isOthers(it) && it.end > now && it.begin < end.atStartOfDay() }
        if (!settings.punchOn) return Preview(names, shifts, emptyList())
        val rows = roundsFrom(now.date.minusDays(1), end.plusDays(1), events, profile, facts, state.ends).mapNotNull { r ->
            val b = r.block
            val inAt = inAt(b.start, settings)
            if (inAt.date >= end) return@mapNotNull null
            fun ahead(kind: Kind) = !isLogged(b, kind, state) && (if (kind == Kind.IN) inAt else outAt(b, settings)) > now
            if (Kind.entries.none(::ahead)) return@mapNotNull null
            val out = if (b.askDay != null && b.askDay !in state.ends) null else outAt(b, settings)
            PreviewRow(b, inAt, out, r.pieces.map { source(it, profile, facts) })
        }
        return Preview(names, shifts, rows)
    }

    private fun source(p: Piece, profile: Profile, facts: RealDay.Facts): Source {
        val e = p.event ?: return Source(SourceKind.JOB, p.start, p.end)
        val kind = when {
            e.allDay -> SourceKind.ALL_DAY
            RealDay.isNight(e, profile, facts) -> SourceKind.NIGHT
            else -> SourceKind.SHIFT
        }
        return Source(kind, p.start, p.end, facts.calendarNames[e.calendarId], e.title.trim().ifEmpty { null })
    }

    /**
     * The pieces of work [block] is made of, oldest first, for the box on the full-screen reminder (owner's mock of
     * 2026-12-21, "And why no details of work?"): the round [blocks] builds from the same events, facts and picked
     * [ends] that starts when [block] does. Empty when none does (the calendar changed since the alarm was set).
     */
    fun work(
        block: Block, events: List<CalendarEvent>, profile: Profile, facts: RealDay.Facts, ends: Map<LocalDate, LocalTime> = emptyMap(),
    ): List<Source> =
        roundsFrom(block.start.date, maxOf(block.start.date, block.end.date), events, profile, facts, ends)
            .firstOrNull { it.block.start == block.start }?.pieces?.map { source(it, profile, facts) }.orEmpty()

    /** A line of the reminder's box, on the left: the event's name ("O11 รอบ 3 จาก เพลง"), or "งานประจำ" for the day job. */
    fun workName(s: Source): String = when (s.kind) {
        SourceKind.JOB -> RealDay.jobTitle
        // A shift with no name says what kind it is, as the look ahead does.
        SourceKind.SHIFT -> s.title ?: tr("เวร", "Shift")
        SourceKind.NIGHT -> s.title ?: tr("เวรดึก", "Night shift")
        SourceKind.ALL_DAY -> s.title ?: tr("เวรทั้งวัน", "All-day shift")
    }

    /** On the right: "02:30 ถึง 08:30". */
    fun workHours(s: Source): String = workHours(s.start, s.end)
    fun workHours(start: LocalDateTime, end: LocalDateTime): String = "${hm(start)} " + tr("ถึง", "to") + " ${hm(end)}"

    /** The small line under a shift: "เวรจาก SiRxShift"; none for the day job or a calendar the phone has no name for. */
    fun workFrom(s: Source): String? =
        if (s.kind == SourceKind.JOB) null else s.calendar?.let { tr("เวรจาก $it", "Shift from $it") }

    /**
     * The reminder "ลองเตือนตอนนี้" shows: the next one [plan] sets (the switch taken as on), or, when it sets none in
     * its [HORIZON_HOURS], the first row of the look ahead ([preview]: its punch in, or its punch out when the punch in
     * is past), and when that has none either, the punch in of the next day job round whose alarm is still ahead (a holiday or a day away
     * skipped, as [RealDay.jobOn] does). [Alarm.at] is [now].
     */
    fun sample(
        settings: NotifySettings, events: List<CalendarEvent>, profile: Profile, facts: RealDay.Facts, state: State, now: LocalDateTime,
        snoozeMinutes: Int = DEFAULT_SNOOZE,
    ): Alarm {
        plan(settings.copy(punchOn = true), events, profile, facts, state, now, snoozeMinutes).firstOrNull()?.let { return it.copy(at = now) }
        preview(settings.copy(punchOn = true), events, profile, facts, state, now).rows.firstOrNull()?.let { r ->
            val kind = if (!isLogged(r.block, Kind.IN, state) && r.inAt > now) Kind.IN else Kind.OUT
            return Alarm(kind, r.block, now)
        }
        val job = facts.job ?: RealDay.Job.WEEKDAYS
        val days = generateSequence(now.date) { it.plusDays(1) }.take(31).toList()
        val day = days.firstOrNull { RealDay.jobOn(it, events, facts.copy(job = job)) && inAt(it.atTime(job.from), settings) > now }
            ?: days.firstOrNull { it > now.date && it.dayOfWeek in job.days }
            ?: now.date.plusDays(1)
        return Alarm(Kind.IN, Block(day.atTime(job.from), day.atTime(job.to), hasJob = true), now)
    }

    // What the settings' look ahead says (the owner's mock of 2026-12-21, look ก).

    /** "อ่านปฏิทินเวร SiRxShift เจอ 3 เวรใน 7 วันข้างหน้า", or that no shift calendar was found. */
    fun foundLine(p: Preview): String {
        if (p.shiftCalendars.isEmpty()) return tr("ไม่พบปฏิทินเวรในเครื่อง", "No shift calendar on this phone")
        val names = p.shiftCalendars.joinToString(", ")
        return tr("อ่านปฏิทินเวร $names เจอ ${p.shifts} เวรใน $PREVIEW_DAYS วันข้างหน้า", "Read the shift calendar $names: ${p.shifts} shifts in the next $PREVIEW_DAYS days")
    }

    fun previewCaption(): String = tr("รอบที่จะเตือน $PREVIEW_DAYS วันข้างหน้า", "Reminders in the next $PREVIEW_DAYS days")

    fun previewEmpty(): String = tr("ไม่มีรอบที่จะเตือน", "No reminders")

    /** "พฤ. 25 ธ.ค.": the day the punch in alarm rings. */
    fun rowDay(r: PreviewRow): String = Countdown.day(r.inAt.date)

    /** "เข้า 07:30": when the punch in alarm rings. */
    fun rowIn(r: PreviewRow): String = tr("เข้า ${hm(r.inAt)}", "In ${hm(r.inAt)}")

    /** "ออก 16:30", "ออก 16:30 (ศ.)" when it is on a later day than [rowDay], or "ออก ถามตอนเช้า" while the end is asked. */
    fun rowOut(r: PreviewRow): String {
        val out = r.outAt ?: return tr("ออก ถามตอนเช้า", "Out: asked in the morning")
        val day = if (out.date > r.inAt.date) " (${Countdown.weekdayShort(out.date)})" else ""
        return tr("ออก ${hm(out)}$day", "Out ${hm(out)}$day")
    }

    /** Whether [r]'s punch out rings later than work ends, by the delay the owner set. */
    fun delayed(r: PreviewRow): Boolean = r.outAt != null && r.outAt != r.block.end

    /**
     * "งานประจำ + เวร 16:30 ถึง 20:30 จาก SiRxShift": the pieces of the round, in order. With a delayed punch out,
     * "เลิก 16:30" follows, so the later time in the row does not read as the end of work (owner's mock ก).
     */
    fun rowSources(r: PreviewRow): String {
        val pieces = r.sources.map(::sourceText).distinct().joinToString(" + ")
        return if (delayed(r)) pieces + tr(" เลิก ${hm(r.block.end)}", ", ends ${hm(r.block.end)}") else pieces
    }

    private fun sourceText(s: Source): String {
        val from = s.calendar?.let { tr(" จาก $it", " from $it") }.orEmpty()
        val hours = "${hm(s.start)} " + tr("ถึง", "to") + " ${hm(s.end)}"
        return when (s.kind) {
            SourceKind.JOB -> RealDay.jobTitle
            SourceKind.SHIFT -> tr("เวร $hours", "Shift $hours") + from
            SourceKind.NIGHT -> tr("เวรดึก $hours", "Night shift $hours") + from
            SourceKind.ALL_DAY -> tr("เวรทั้งวัน", "All-day shift") + from
        }
    }

    // What the full-screen reminder says (the owner's mock, version 5).

    fun title(kind: Kind): String = if (kind == Kind.IN) tr("ทาบบัตรเข้างาน", "Punch in") else tr("ทาบบัตรออก", "Punch out")

    /** The reminder's title and its two buttons, which [ask] whether a punch in said to be logged really was. */
    fun title(kind: Kind, ask: Boolean): String = if (ask) tr("ทาบบัตรแล้วใช่ไหม", "Did you punch in?") else title(kind)
    fun doneLabel(ask: Boolean): String = if (ask) tr("ทาบแล้ว", "Yes, punched") else tr("ลงเวลาแล้ว", "Logged")
    fun laterLabel(ask: Boolean, minutes: Int): String = if (ask) tr("ยังไม่ได้ทาบ", "Not yet") else snoozeLabel(minutes)

    /** The orange button counts only after being held this long, so a sleepy tap does not. */
    const val HOLD_MS = 3000L
    fun holdHint(): String = tr("กดค้าง 3 วิ", "Hold 3 s")
    fun holdToSnoozeHint(): String = tr("กดค้าง 3 วิ เลื่อน", "Hold 3 s to snooze")

    /** When the reminder of a round is over whatever happens: a punch in with the round, a punch out some hours after. */
    fun overAt(kind: Kind, block: Block): LocalDateTime = if (kind == Kind.IN) block.end else block.end.plusHours(LATE_OUT_HOURS)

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

    fun outDelayLabel(minutes: Int): String = if (minutes == 0) tr("ตรงเวลา", "On time") else leadLabel(minutes)

    /** A lead chip in the settings: "60 นาที", and "2 ชม." for two hours, as in the mock. */
    fun leadLabel(minutes: Int): String = if (minutes == 120) tr("2 ชม.", "2 hr") else tr("$minutes นาที", "$minutes min")

    private fun hm(t: LocalDateTime) = hhmm(t.hour, t.minute)
}
