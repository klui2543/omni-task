package app.omnitask.model

import app.omnitask.time.*
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * When to train next (Klui, 2026-12-26 "recommend that I can run or exercise", look ข), from the free time view's days
 * and the plan's numbers in the vault, so a changed plan needs no new app. Placement follows the plan's own note
 * ("03 Shift placement rules"). What is left of the week is placed from now on; a session that was suggested and
 * missed is gone and not made up for. It only suggests; nothing is written to the calendar.
 */
object RunSuggest {
    /** The numbers written for Omni; the kilometres stay in [RunPlan.PATH]. */
    const val PATH = "📁 Folder/Projects/Run/10 Omni run numbers.md"

    enum class Kind { LONG, EASY, SPEED, STRENGTH }

    private val Kind.hard get() = this != Kind.EASY
    private val Kind.run get() = this != Kind.STRENGTH

    /** What a week asks for. [easy] counts the long run, as the plan does. [minutes]: easy runs told in minutes. */
    data class Quota(val easy: Int, val speed: Int, val strength: Int, val long: LongRun = LongRun.YES, val minutes: IntRange? = null) {
        val runs: Int get() = easy + speed
    }

    enum class LongRun { YES, NO, IF_SLEPT }

    data class Phase(val from: LocalDate, val to: LocalDate, val quota: Quota, val byNights: Boolean)

    data class Plan(
        val longAt: Int, val easyAt: Int, val eveningAt: Int, val speedAt: Int,
        val pace: Double, val strengthMinutes: Int, val speedMinutes: Int,
        val phases: List<Phase>,
        /** By the night shifts a week has from the number on. */
        val nights: Map<Int, Quota>,
        val longKm: Map<LocalDate, Double>, val weekKm: Map<LocalDate, Double>,
    ) {
        fun phase(week: LocalDate): Phase? = phases.firstOrNull { week >= it.from && week <= it.to }
        fun quota(phase: Phase, nights: Int): Quota =
            if (phase.byNights) this.nights.filterKeys { it <= nights }.maxByOrNull { it.key }?.value ?: phase.quota else phase.quota
    }

    /** The plan from its two notes; null when a number is missing or is none, so a half-read plan is never used. */
    fun parse(numbers: String, longRuns: String, today: LocalDate): Plan? {
        val set = RunPlan.table(numbers, "Setting", "Value").associate { (k, v) -> k.lowercase() to v }
        fun clock(key: String): Int? = Regex("^(\\d{1,2}):(\\d\\d)$").find(set[key].orEmpty())?.destructured?.let { (h, m) -> (h.toInt() * 60 + m.toInt()).takeIf { h.toInt() < 24 && m.toInt() < 60 } }
        fun count(key: String): Int? = set[key]?.toIntOrNull()?.takeIf { it > 0 }
        fun whole(cell: String): Int? = cell.toIntOrNull()?.takeIf { it in 0..7 }
        fun date(cell: String): LocalDate? = runCatching { LocalDate.parse(cell) }.getOrNull()
        fun told(rows: List<List<String>>) = rows.filterNot { r -> r.all { c -> c.all { it == '-' || it == ':' } } }

        val phases = told(RunPlan.table(numbers, "From", "To", "Easy", "Speed", "Strength", "By nights")).map { r ->
            val by = when (r[5].lowercase()) { "yes" -> true; "no" -> false; else -> return null }
            Phase(date(r[0]) ?: return null, date(r[1]) ?: return null, Quota(whole(r[2]) ?: return null, whole(r[3]) ?: return null, whole(r[4]) ?: return null), by)
        }
        val nights = told(RunPlan.table(numbers, "Nights from", "Easy", "Speed", "Strength", "Long run", "Easy minutes")).associate { r ->
            val long = when (r[4].lowercase()) { "yes" -> LongRun.YES; "no" -> LongRun.NO; "7h" -> LongRun.IF_SLEPT; else -> return null }
            val minutes = if (r[5].isEmpty()) null else Regex("^(\\d+)-(\\d+)$").find(r[5])?.destructured?.let { (a, b) -> a.toInt()..b.toInt() } ?: return null
            (whole(r[0]) ?: return null) to Quota(whole(r[1]) ?: return null, whole(r[2]) ?: return null, whole(r[3]) ?: return null, long, minutes)
        }
        val long = RunPlan.parse(longRuns, today, "Long km")
        val week = RunPlan.parse(longRuns, today)
        if (phases.isEmpty() || nights.isEmpty()) return null
        // Every week shown now and soon needs both its numbers: a cell that is no number must not read as "nothing to do".
        val soon = (0L..NEEDED_WEEKS).map { RunPlan.weekOf(today).plusWeeks(it) }.filter { w -> phases.any { w >= it.from && w <= it.to } }
        if (soon.any { it !in long || it !in week }) return null
        return Plan(
            clock("long run starts") ?: return null, clock("easy run starts") ?: return null, clock("evening starts") ?: return null, clock("speed day starts") ?: return null,
            set["minutes per km"]?.toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() } ?: return null, count("strength minutes") ?: return null, count("speed minutes") ?: return null,
            phases, nights, long, week,
        )
    }

    private const val NEEDED_WEEKS = 4L

    // ---- Placing a week ----

    /** Why a session is where it is, in the plan's own terms. */
    enum class Why { MORNING, BEFORE_NIGHT, AFTER_NIGHT, AFTER_JOB, AFTER_SHIFT, EVENING }

    data class Session(
        val date: LocalDate, val from: Int, val minutes: Int, val kind: Kind, val why: Why,
        val km: Double? = null,
        /** An easy run told in minutes. */
        val span: IntRange? = null,
        /** The plan's kilometres when [km] is less, and why it is. */
        val planned: Double? = null, val cut: Cut? = null,
        /** Only after 7 hours of sleep, or else a short easy run. */
        val ifSlept: Boolean = false,
        /** A speed day with light leg strength right after it, the one pair of hard work the plan allows in a day. */
        val light: Boolean = false,
        /** The shifts of the day, or of the night after it, are not posted yet. */
        val posted: Boolean = true,
    )

    /** What makes a run shorter than planned. [LONGEST]: more than a tenth over the longest of 30 days; [UNKNOWN]: whether it is can't be told. */
    enum class Cut { LONGEST, BREAK, SLEPT_LESS, SLEPT_LITTLE, UNKNOWN }

    private fun Session.begun(now: LocalDateTime) = date < now.date || date == now.date && from <= now.hour * 60 + now.minute

    private fun Session.over(now: LocalDateTime) = date < now.date || date == now.date && from + minutes <= now.hour * 60 + now.minute

    /** A week placed: what it asks for, what was and is suggested in it, and what found no place. [posted]: all its shifts are out. */
    data class Week(val start: LocalDate, val quota: Quota, val nights: Int, val sessions: List<Session>, val missing: List<Kind>, val posted: Boolean)

    private const val AROUND = 30
    /** Before a night shift: done by then, and a speed day earlier still. */
    private const val DONE_BEFORE_NIGHT = 18 * 60 + 30
    private const val SPEED_DONE_BEFORE_NIGHT = 18 * 60
    private const val LAST_END = 21 * 60
    private const val NOON = 12 * 60
    /** Light leg strength after a speed day. */
    private const val LIGHT = 30
    /** The most a run just after a night shift takes. */
    private val SHORT = 20..30

    /** A session the owner put in the calendar already: it must not push the suggestion off its own time. */
    private fun isTraining(b: FreeTime.Block) = b.kind == FreeTime.Kind.EVENT && TRAINING.containsMatchIn(b.title.trim())
    /** Whole words only: "เวทีเสวนา" and "วิ่งธุระ" are appointments. */
    private val TRAINING = Regex("^((ซ้อม)?วิ่ง(ยาว|เบา|เร็ว|เร็วในลู่)?|เวท|easy run|long run)(\\s|\\d|$)", RegexOption.IGNORE_CASE)

    private fun workMorning(d: FreeTime.Day) = d.blocks.any { (it.kind == FreeTime.Kind.JOB || it.kind == FreeTime.Kind.SHIFT) && it.from < NOON && it.to > 0 }

    /** A place for [kind] of [minutes] on [d], as start and why; null when the rules or the day leave none. [next] is the day after. */
    private fun place(kind: Kind, minutes: Int, d: FreeTime.Day, next: FreeTime.Day, plan: Plan): Pair<Int, Why>? {
        // A day away, or a shift with no hours: nothing is known to be free.
        if (d.away != null || d.blocks.any { it.allDay }) return null
        if (d.afterNight && kind != Kind.EASY) return null
        val before = next.afterNight
        if (kind == Kind.LONG && before) return null
        fun open(from: Int, to: Int) = d.blocks.none { it.from < to + AROUND && it.to > from - AROUND && !isTraining(it) }
        val morning = when (kind) { Kind.LONG -> plan.longAt; Kind.EASY -> plan.easyAt; else -> null }
        if (morning != null && !d.afterNight && !workMorning(d) && open(morning, morning + minutes)) return morning to (if (before) Why.BEFORE_NIGHT else Why.MORNING)
        val weekday = d.date.dayOfWeek != DayOfWeek.SATURDAY && d.date.dayOfWeek != DayOfWeek.SUNDAY
        if (!weekday && (kind == Kind.LONG || kind == Kind.SPEED)) return null
        val end = if (!before) LAST_END else if (kind == Kind.SPEED) SPEED_DONE_BEFORE_NIGHT else DONE_BEFORE_NIGHT
        val at = generateSequence(if (kind == Kind.SPEED) plan.speedAt else plan.eveningAt) { it + 30 }.takeWhile { it + minutes <= end }.firstOrNull { open(it, it + minutes) } ?: return null
        val why = when {
            before -> Why.BEFORE_NIGHT
            d.afterNight -> Why.AFTER_NIGHT
            d.blocks.any { it.kind == FreeTime.Kind.SHIFT && it.to in 1..at } -> Why.AFTER_SHIFT
            d.blocks.any { it.kind == FreeTime.Kind.JOB } -> Why.AFTER_JOB
            else -> Why.EVENING
        }
        return at to why
    }

    private fun round5(minutes: Double) = (ceil(minutes / 5) * 5).toInt()

    /** What the week already holds, before anything is placed: what is over ([past]) and what the watch recorded. */
    private class Held(
        /** Sessions suggested earlier whose time has come: done or missed, they are not placed again. */
        val past: List<Session>,
        /** Sessions suggested earlier and still to come: they keep their place unless something moved. */
        val coming: List<Session>,
        /** Runs recorded in the week that stand for one of its runs; null when not known. */
        val ran: Int?, val ranLong: Boolean,
        /** Days with a hard session done or suggested. */
        val hard: Set<LocalDate>,
        /** Days off that come right after a block of night shifts. */
        val rest: Set<LocalDate>,
        /** The first day that can still be given something. */
        val from: LocalDate,
    )

    /** The plan gives the long run and the week; the other runs of a full week share the rest. */
    private fun easyKm(plan: Plan, week: LocalDate): Double? {
        val rest = (plan.weekKm[week] ?: return null) - (plan.longKm[week] ?: return null)
        return maxOf(1, (rest / maxOf(1, (plan.phase(week) ?: return null).quota.runs - 1)).roundToInt()).toDouble()
    }

    /** Places what is left of the week that starts on [start]; null when the plan has nothing for it. */
    private fun week(start: LocalDate, on: Map<LocalDate, FreeTime.Day>, nights: Int, plan: Plan, held: Held, now: LocalDateTime): Week? {
        val phase = plan.phase(start) ?: return null
        val longKm = plan.longKm[start] ?: return null
        val quota = plan.quota(phase, nights)
        val easyKm = easyKm(plan, start) ?: return null
        val days = (0L..6L).map { on[start.plusDays(it)] ?: return null }
        val after = on[start.plusDays(7)] ?: return null

        val speedUsed = held.past.count { it.kind == Kind.SPEED }
        val strengthUsed = held.past.count { it.kind == Kind.STRENGTH || it.light }
        val easyUsed = maxOf(held.past.count { it.kind == Kind.LONG || it.kind == Kind.EASY }, (held.ran ?: 0) - speedUsed)
        val longUsed = held.ranLong || held.past.any { it.kind == Kind.LONG }
        val easyLeft = maxOf(0, quota.easy - easyUsed)
        val speedLeft = maxOf(0, quota.speed - speedUsed)
        val strengthLeft = maxOf(0, quota.strength - strengthUsed)

        val all = days.mapIndexed { i, d ->
            val next = days.getOrElse(i + 1) { after }
            if (d.date < held.from) emptyList() else Kind.entries.mapNotNull { kind ->
                val span = if (kind != Kind.EASY) null else if (d.afterNight) quota.minutes ?: SHORT else quota.minutes
                val km = when { span != null -> null; kind == Kind.LONG -> longKm; kind == Kind.EASY -> easyKm; else -> null }
                val minutes = when (kind) { Kind.SPEED -> plan.speedMinutes; Kind.STRENGTH -> plan.strengthMinutes; else -> span?.last ?: round5(km!! * plan.pace) }
                if (kind == Kind.LONG && (quota.long == LongRun.NO || longUsed)) return@mapNotNull null
                if (kind.hard && (d.date in held.rest || d.date in held.hard || d.date.minusDays(1) in held.hard || d.date.plusDays(1) in held.hard)) return@mapNotNull null
                place(kind, minutes, d, next, plan)?.let { (at, why) ->
                    Session(d.date, at, minutes, kind, why, km, span, ifSlept = kind == Kind.LONG && quota.long == LongRun.IF_SLEPT, posted = d.posted && next.posted)
                }?.takeUnless { it.over(now) }
            }
        }
        // An evening is for the long run only when no morning of the week takes it.
        val morning = all.any { l -> l.any { it.kind == Kind.LONG && it.from < NOON } }
        val options = if (morning) all.map { l -> l.filterNot { it.kind == Kind.LONG && it.from >= NOON } } else all

        // No two hard days in a row leaves room for three a week: the second strength day goes after the speed day.
        fun withLight(l: List<Session>): List<Session> {
            if (l.count { it.kind == Kind.STRENGTH } >= strengthLeft) return l
            val i = l.indexOfFirst { s -> s.kind == Kind.SPEED && place(Kind.SPEED, s.minutes + LIGHT, on[s.date]!!, on[s.date.plusDays(1)]!!, plan)?.first == s.from }
            return if (i < 0) l else l.mapIndexed { n, s -> if (n == i) s.copy(minutes = s.minutes + LIGHT, light = true) else s }
        }

        var best = emptyList<Session>()
        var bestWorth = Int.MIN_VALUE
        fun worth(taken: List<Session>): Int {
            // With what is past, so that a session does not change its worth, and the plan with it, by being over.
            val l = held.past + taken
            fun of(kind: Kind, vararg each: Int) = each.take(l.count { it.kind == kind }).sum() + maxOf(0, l.count { it.kind == kind } - each.size) * 100
            // The plan's smallest week that counts first: the long run, an easy run, a strength day.
            return of(Kind.LONG, 1000) + of(Kind.EASY, 400, 150) + of(Kind.STRENGTH, 300, 120) + of(Kind.SPEED, 140) + (if (l.any { it.light }) 110 else 0) -
                l.sumOf { s ->
                    (if (s.why == Why.AFTER_NIGHT || (s.why == Why.BEFORE_NIGHT && on[s.date]!!.afterNight)) 60 else 0) + (if (s.why == Why.BEFORE_NIGHT) 6 else 0) +
                        (if (s.from >= NOON) 2 else 0)
                } - l.zipWithNext().count { (a, b) -> a.date.plusDays(1) == b.date } * 3 +
                // Worth more than any better hour, less than any session more: what was suggested stays while it can.
                taken.count { s -> held.coming.any { it.date == s.date && it.kind == s.kind } } * 70
        }
        fun go(i: Int, taken: List<Session>, hard: Boolean) {
            if (i == 7) {
                val whole = withLight(taken)
                val w = worth(whole)
                if (w > bestWorth) { bestWorth = w; best = whole }
                return
            }
            for (s in options[i]) {
                if (s.kind.hard && hard) continue
                val room = when (s.kind) {
                    Kind.LONG -> taken.none { it.kind == Kind.LONG } && taken.count { it.kind == Kind.EASY } < easyLeft
                    Kind.EASY -> taken.count { it.kind == Kind.EASY || it.kind == Kind.LONG } < easyLeft
                    Kind.SPEED -> taken.count { it.kind == Kind.SPEED } < speedLeft
                    Kind.STRENGTH -> taken.count { it.kind == Kind.STRENGTH } < strengthLeft
                }
                if (room) go(i + 1, taken + s, s.kind.hard)
            }
            go(i + 1, taken, false)
        }
        go(0, emptyList(), false)

        val missing = buildList {
            val noLong = quota.long == LongRun.YES && !longUsed && best.none { it.kind == Kind.LONG }
            if (noLong) add(Kind.LONG)
            repeat(easyLeft - best.count { it.kind == Kind.LONG || it.kind == Kind.EASY } - (if (noLong) 1 else 0)) { add(Kind.EASY) }
            repeat(speedLeft - best.count { it.kind == Kind.SPEED }) { add(Kind.SPEED) }
            repeat(strengthLeft - best.count { it.kind == Kind.STRENGTH || it.light }) { add(Kind.STRENGTH) }
        }
        return Week(start, quota, nights, held.past + best, missing, posted = days.all { it.posted })
    }

    // ---- What is next ----

    /**
     * [next] first, then what follows it to the end of next week. [week] is this one, null when the plan has nothing for it.
     * [done]: runs the watch recorded in it, null when that is not known. [ends]: the plan's last day, when it has no week after this one.
     * [keep]: what to give back to [advise] the next time.
     */
    data class Advice(val week: Week?, val sessions: List<Session>, val done: Int?, val slept: Int? = null, val ends: LocalDate? = null, val keep: List<Session> = emptyList()) {
        val next: Session? get() = sessions.firstOrNull()

        /** As it stands at [now], for a page left open: a session whose time has gone is no longer next. */
        fun from(now: LocalDateTime): Advice = copy(sessions = sessions.filterNot { it.over(now) })
    }

    /** Where the free time view's days have to start and end for [advise]: the days before this week, for a block of nights, to the Sunday after next week. */
    fun span(today: LocalDate): ClosedRange<LocalDate> = RunPlan.weekOf(today).let { it.minusDays(BLOCK + 1L)..it.plusDays(14) }

    /** This many night shifts in a row are a block: hard work waits for the second day off after it. */
    private const val BLOCK = 3
    /** Recordings closer than this are one outing. */
    private const val SAME_OUTING = 60 * 60

    /** Runs with a break of less than an hour between them as one. */
    private fun outings(runs: List<RunLog.Run>): List<RunLog.Run> = runs.sortedBy { it.start }.fold(emptyList()) { l, r ->
        val last = l.lastOrNull()
        if (last == null || r.start > last.start.plusSeconds((last.seconds + SAME_OUTING).toLong())) l + r
        else l.dropLast(1) + last.copy(
            seconds = ((r.start.date.toEpochDays() - last.start.date.toEpochDays()) * 86_400 + r.start.time.toSecondOfDay() - last.start.time.toSecondOfDay()) + r.seconds,
            km = if (last.km == null && r.km == null) null else (last.km ?: 0.0) + (r.km ?: 0.0),
        )
    }

    /**
     * [days] cover [span], whole days that nothing past is cut from. [nights] counts a week's night shifts
     * ([RunPlan.nights]). [runs]: what the watch recorded in the last 30 days at least, null when not known. [synced]:
     * up to when [runs] are known; a session after it may have been done. [kept]: what was suggested before
     * ([Advice.keep]): of it, what is past stays as it was, so a missed session is not made up for, while the rest is
     * placed again from now, so a new shift moves a session instead of losing it.
     */
    fun advise(
        days: List<FreeTime.Day>, now: LocalDateTime, plan: Plan, nights: (LocalDate) -> Int, runs: List<RunLog.Run>?,
        sleeps: List<WatchSleep> = emptyList(), kept: List<Session> = emptyList(), synced: LocalDateTime = now,
    ): Advice {
        val on = days.associateBy { it.date }
        val today = now.date
        val sunday = RunPlan.weekOf(today)
        val ran = runs?.let(::outings)?.filter { it.start <= now }
        val inWeek = ran?.filter { it.start.date >= sunday }
        val ranToday = ran.orEmpty().any { it.start.date == today }
        // A run of today's stands for the one suggested, earlier or later than it was.
        fun gone(s: Session) = s.begun(now) || ranToday && s.date == today && s.kind.run
        val past = kept.filter { it.date >= sunday && gone(it) }
        val coming = kept.filterNot(::gone)
        // A short run in a strength day's place, as after little sleep, is no run of the week's.
        val counted = inWeek?.count { r -> r.seconds > SHORT.last * 60 || past.none { it.date == r.start.date && !it.kind.run } }

        /** A run counts as the long one from nine tenths of it, or of what the last 30 days allowed, when that is more than an easy one. */
        fun long(r: RunLog.Run): Boolean {
            val of = RunPlan.weekOf(r.start.date)
            val km = plan.longKm[of] ?: return false
            val easy = easyKm(plan, of) ?: return false
            val allowed = allowed(km, r.start, ran.orEmpty().filter { it.start < r.start })?.first ?: km
            return (r.km ?: 0.0) >= allowed * 0.9 && (r.km ?: 0.0) > easy * 1.2
        }
        val hard = buildSet {
            ran?.filter(::long)?.forEach { add(it.start.date) }
            // A hard run that was suggested and is known not to have been run is no hard day; with [synced] before its end it is not known.
            kept.filter { gone(it) && it.kind.hard && !(it.kind.run && ran != null && it.date.atStartOfDay().plusMinutes((it.from + it.minutes).toLong()) <= synced && ran.none { r -> r.start.date == it.date }) }.forEach { add(it.date) }
        }
        // The day after a block of nights is the first day off: no hard work on it, whatever is next to it.
        val rest = days.map { it.date }.filter { d -> on[d]?.afterNight == false && (1L..BLOCK).all { on[d.minusDays(it)]?.afterNight == true } }.toSet()

        val from = if (ranToday || past.any { it.date == today }) today.plusDays(1) else today
        val week = week(sunday, on, nights(sunday), plan, Held(past, coming, counted, inWeek.orEmpty().any(::long), hard, rest, from), now)
        val eve = week?.sessions.orEmpty().filter { it.kind.hard && it.date == sunday.plusDays(6) }.map { it.date }
        val later = week(sunday.plusDays(7), on, nights(sunday.plusDays(7)), plan, Held(emptyList(), coming, null, false, hard + eve, rest, sunday.plusDays(7)), now)

        var sessions = (week?.sessions.orEmpty().filterNot { it.over(now) || ranToday && it.date == today && it.kind.run } + later?.sessions.orEmpty()).map { held(it, now, ran) }
        val slept = sessions.firstOrNull()?.takeIf { it.date == today }?.let { sleptBefore(it, now, sleeps) }
        if (slept != null) sessions = listOf(rested(sessions.first(), slept)) + sessions.drop(1)
        return Advice(week, sessions, inWeek?.size, slept, plan.phases.maxOf { it.to }.takeIf { it < sunday.plusDays(7) },
            // Last Saturday too: whether it was hard decides about Sunday.
            keep = kept.filter { it.date == sunday.minusDays(1) } + week?.sessions.orEmpty() + later?.sessions.orEmpty(),
        )
    }

    private fun half(km: Double) = maxOf(1.0, floor(km * 2 + 1e-9) / 2)

    /** The most of [km] that [runs] allow at [at], when that is less, and why: 110% of the longest in 30 days, half after two weeks without. */
    private fun allowed(km: Double, at: LocalDateTime, runs: List<RunLog.Run>): Pair<Double, Cut>? {
        val lately = runs.filter { it.start > at.minusDays(30) }
        val rest = lately.none { it.start > at.minusDays(14) }
        val longest = lately.mapNotNull { it.km }.maxOrNull()
        return listOfNotNull((km * 0.5 to Cut.BREAK).takeIf { rest }, longest?.let { it * 1.1 to Cut.LONGEST }).minByOrNull { it.first }?.takeIf { it.first < km }?.let { half(it.first) to it.second }
    }

    /** [s] with the kilometres the last 30 days allow; a long run whose last 30 days are not known says so. */
    private fun held(s: Session, now: LocalDateTime, runs: List<RunLog.Run>?): Session {
        val km = s.km ?: return s
        if (runs == null) return if (s.kind == Kind.LONG) s.copy(cut = Cut.UNKNOWN) else s
        val (most, why) = allowed(km, now, runs) ?: return s
        return s.copy(km = most, planned = km, cut = why)
    }

    /** Minutes the watch recorded in the 24 hours before [s], told only close to it and once a sleep of today is in: before that more is still to come. */
    private fun sleptBefore(s: Session, now: LocalDateTime, sleeps: List<WatchSleep>): Int? {
        if (now.hour * 60 + now.minute < s.from - 4 * 60 || sleeps.none { it.end.date == s.date && it.end <= now }) return null
        return RunLog.sleepBefore(sleeps, s.date.atTime(s.from / 60, s.from % 60))
    }

    /** The plan's rule for a short night: under 7 hours a third less; under 6, or 7 when the long run waits on it, easy work only. */
    private fun rested(s: Session, slept: Int): Session = when {
        slept >= 7 * 60 -> s.copy(ifSlept = false)
        slept < 6 * 60 && s.kind.hard || s.ifSlept -> s.copy(kind = Kind.EASY, minutes = SHORT.last, km = null, span = SHORT, planned = null, cut = Cut.SLEPT_LITTLE, ifSlept = false, light = false)
        s.km == null -> s.copy(cut = Cut.SLEPT_LESS)
        else -> half(s.km * 0.7).let { s.copy(km = it, planned = s.planned ?: s.km, cut = Cut.SLEPT_LESS) }
    }

    // ---- Kept between reads ----

    /** Sessions as text of [Advice.keep] to be kept on the phone, and back; a line that can't be read is left out. */
    fun encode(sessions: List<Session>): String = sessions.joinToString("\n") { "${it.date} ${it.from} ${it.minutes} ${it.kind} ${it.why} ${it.light}" }

    fun decode(text: String): List<Session> = text.lines().mapNotNull { l ->
        val p = l.split(' ')
        if (p.size != 6) return@mapNotNull null
        val kind = Kind.entries.firstOrNull { it.name == p[3] } ?: return@mapNotNull null
        val why = Why.entries.firstOrNull { it.name == p[4] } ?: return@mapNotNull null
        val date = runCatching { LocalDate.parse(p[0]) }.getOrNull() ?: return@mapNotNull null
        Session(date, p[1].toIntOrNull() ?: return@mapNotNull null, p[2].toIntOrNull() ?: return@mapNotNull null, kind, why, light = p[5] == "true")
    }

    // ---- Words ----

    fun name(kind: Kind): String = when (kind) {
        Kind.LONG -> tr("วิ่งยาว", "Long run")
        Kind.EASY -> tr("วิ่งเบา", "Easy run")
        Kind.SPEED -> tr("วิ่งเร็วในลู่", "Speed on the track")
        Kind.STRENGTH -> tr("เวท", "Strength")
    }

    fun lead(s: Session): String = if (s.kind.run) tr("วิ่งครั้งต่อไป", "Next run") else tr("ซ้อมครั้งต่อไป", "Next session")

    private fun km(x: Double) = if (x == floor(x)) x.toInt().toString() else ((x * 10).roundToInt() / 10.0).toString()

    /** "วิ่งยาว 11 กม." */
    fun what(s: Session): String = name(s.kind) + when {
        s.light -> tr(" ต่อด้วยเวทขาเบาๆ", ", then light leg strength")
        s.km != null -> tr(" ${km(s.km)} กม.", " ${km(s.km)} km")
        s.span != null -> tr(" ${s.span.first} ถึง ${s.span.last} นาที", ", ${s.span.first} to ${s.span.last} min")
        else -> ""
    }

    fun whenText(s: Session, today: LocalDate): String = FreeTime.dayName(s.date, today) + " " + FreeTime.dateName(s.date) + " " + FreeTime.hm(s.from)

    /** "พฤ 31 06:00", for the sessions after the next. */
    fun shortWhen(s: Session): String = Planner.SHORT_DAYS[s.date.dayOfWeek.ordinal] + " ${s.date.dayOfMonth} " + FreeTime.hm(s.from)

    fun why(s: Session): String {
        val by = FreeTime.hm(if (s.kind == Kind.SPEED) SPEED_DONE_BEFORE_NIGHT else DONE_BEFORE_NIGHT)
        val calm = if (s.kind == Kind.LONG && s.posted) tr(" และคืนนั้นไม่มีเวรดึก", ", with no night shift after it") else ""
        return when (s.why) {
            Why.MORNING -> (if (s.posted) tr("เช้าว่าง ไม่มีงานและเวร", "No job or shift that morning") else tr("เช้าว่างตามปฏิทินตอนนี้", "That morning is free in the calendar so far")) + calm
            Why.BEFORE_NIGHT -> if (s.from < NOON) tr("ตอนเช้า ก่อนเวรดึกคืนนั้น", "In the morning, before that night's shift") else tr("ก่อนเวรดึกคืนนั้น เสร็จก่อน $by", "Before that night's shift, done by $by")
            Why.AFTER_NIGHT -> tr("วันลงเวรดึก วิ่งสั้นและเบาพอ", "After a night shift, so short and easy")
            Why.AFTER_JOB -> tr("หลังเลิกงาน ไม่ติดนัด", "After work, nothing else on") + calm
            Why.AFTER_SHIFT -> tr("หลังลงเวร ไม่ติดนัด", "After the shift, nothing else on") + calm
            Why.EVENING -> tr("เย็นว่าง ไม่ติดนัด", "Nothing on that evening") + calm
        }
    }

    /** What to know about the next session besides its place; null when nothing. */
    fun care(s: Session, slept: Int?): String? {
        val asleep = if (s.ifSlept) tr("วิ่งยาวเมื่อนอนมา 7 ชม. ขึ้นไป ไม่ถึงให้วิ่งเบา 20 ถึง 30 นาที", "Only after 7 h of sleep, or else an easy 20 to 30 min") else null
        return listOfNotNull(asleep, cut(s, slept)).joinToString("\n").ifEmpty { null }
    }

    private fun cut(s: Session, slept: Int?): String? = when {
        s.cut == Cut.SLEPT_LITTLE -> tr("นาฬิกาบันทึกนอน ${FreeTime.dur(slept ?: 0)} จึงเปลี่ยนเป็นวิ่งเบา", "The watch recorded ${FreeTime.dur(slept ?: 0)} of sleep, so an easy run instead")
        s.cut == Cut.SLEPT_LESS && s.planned == null -> tr("นาฬิกาบันทึกนอน ${FreeTime.dur(slept ?: 0)} ให้ลดลงราว 1 ใน 3", "The watch recorded ${FreeTime.dur(slept ?: 0)} of sleep, so do about a third less")
        s.cut == Cut.SLEPT_LESS -> tr("นาฬิกาบันทึกนอน ${FreeTime.dur(slept ?: 0)} จึงลดจาก ${km(s.planned!!)} กม.", "The watch recorded ${FreeTime.dur(slept ?: 0)} of sleep, so less than ${km(s.planned)} km")
        s.cut == Cut.UNKNOWN -> tr("ไม่รู้ระยะวิ่งล่าสุด อย่าเกินครั้งไกลสุดใน 30 วันเกิน 10%", "The latest runs are not known: stay within 10% over the longest of 30 days")
        s.cut == Cut.LONGEST -> tr("แผนตั้งไว้ ${km(s.planned!!)} กม. ลดลงเพราะไม่ควรเกินครั้งไกลสุดใน 30 วันเกิน 10%", "The plan says ${km(s.planned)} km; held to 10% over the longest run of 30 days")
        s.cut == Cut.BREAK -> tr("แผนตั้งไว้ ${km(s.planned!!)} กม. ลดเหลือครึ่งเพราะไม่มีวิ่งที่บันทึกใน 14 วัน", "The plan says ${km(s.planned)} km; half, with no run recorded in 14 days")
        else -> null
    }

    /** This week's target, by its night shifts, and what the watch recorded of it. */
    fun target(a: Advice): String? {
        val w = a.week ?: return null
        val strength = if (w.quota.strength > 0) tr(" เวท ${w.quota.strength} ครั้ง", ", strength ${w.quota.strength}") else ""
        val done = if (a.done != null) tr(" วิ่งแล้ว ${a.done} ครั้ง", ". Runs done: ${a.done}") else ""
        val soFar = if (w.posted) "" else tr("เท่าที่ออกแล้ว ", " so far")
        return tr("สัปดาห์นี้เวรดึก ${w.nights} คืน ${soFar}เป้าวิ่ง ${w.quota.runs} ครั้ง", "Night shifts this week$soFar: ${w.nights}. Target: runs ${w.quota.runs}") + strength + done
    }

    /** What of this week found no place, or null. */
    fun missing(a: Advice): String? {
        val m = a.week?.missing.orEmpty()
        if (m.isEmpty()) return null
        val told = m.groupingBy { it }.eachCount().entries.joinToString(", ") { (k, n) -> name(k) + if (n > 1) tr(" $n ครั้ง", " x$n") else "" }
        return tr("สัปดาห์นี้ที่เหลือหาช่วงลงไม่ได้: $told", "No room left this week for: $told")
    }

    /** Said in place of the next session when there is none. */
    fun nothing(a: Advice, today: LocalDate): String = when {
        a.ends == null -> tr("ยังไม่มีช่วงซ้อมถึงสิ้นสัปดาห์หน้า", "No session fits up to the end of next week")
        a.ends < today -> tr("แผนในโน้ตจบแล้วเมื่อ ${FreeTime.dateName(a.ends)}", "The plan in the note ended on ${FreeTime.dateName(a.ends)}")
        else -> tr("ไม่มีครั้งซ้อมเหลือแล้ว แผนในโน้ตมีถึง ${FreeTime.dateName(a.ends)}", "No session left: the plan in the note goes to ${FreeTime.dateName(a.ends)}")
    }
}
