package app.omnitask.model

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import app.omnitask.time.*

/**
 * The punch clock reminder on the watch (owner, 2026-12-22, "ส่งเวลาล่วงหน้า นาฬิกาตั้งปลุกเอง"): the phone sends the
 * alarms it has set ([Plan]), the watch sets them itself and so rings with the phone out of reach, and what is tapped on
 * one goes to the other. The phone sends its [Plan] again after every tap and every plan, so an alarm that is not in it
 * is over; the watch sends its [Tap]s, which wait for the phone when it is out of reach.
 */
object PunchWatch {

    /** Where the phone writes its [Plan], and the watch its [Tap]s, each as text under [KEY_TEXT]. */
    const val TO_WATCH = "/punch/plan"
    const val TO_PHONE = "/punch/taps"

    /** The phone asks here whether the watch is ringing the reminder whose id it sends and can show its screen; the answer is [YES] or empty. */
    const val ASK_RINGING = "/punch/ringing"
    const val YES = "yes"
    const val KEY_TEXT = "text"

    /** One ring on the watch buzzes this long at most. */
    const val RING_MINUTES = 10L

    /** Out of the phone's reach, the watch goes on about a punch in until this long after the round starts. */
    const val GO_ON_MINUTES = 60L

    /** The two clocks may differ by this much and still mean the same ring. */
    const val SKEW_SECONDS = 20L

    private const val TEST = "punch-test-"

    /**
     * One alarm. [at]: when the phone rings it next. [shown]: when the phone rang it, while it waits for a tap there.
     * It is over at [until] whatever happens. [claimed]: said to be logged, and now asked about again. [work]: the pieces
     * of the round, oldest first; empty when the phone could not tell.
     */
    data class Item(
        val id: String, val at: LocalDateTime, val until: LocalDateTime, val shown: LocalDateTime?, val block: PunchClock.Block,
        val claimed: Boolean = false, val work: List<Work> = emptyList(),
    ) {
        val kind: PunchClock.Kind get() = if (id.startsWith("punch-in-") || id == "${TEST}in") PunchClock.Kind.IN else PunchClock.Kind.OUT

        /** Whether a shift of this round still rings with the job off: by its hours, or by the pieces the phone named. */
        val shiftStays: Boolean get() = PunchClock.shiftStays(block) || work.size > 1

        /** The piece this punch is for: the first to start on the way in, the last to end on the way out. */
        val now: Work? get() = if (kind == PunchClock.Kind.IN) work.minByOrNull { it.start } else work.maxByOrNull { it.end }

        fun render(): String = "alarm $id $at $until ${shown ?: "-"} ${block.encode()}"
    }

    /** One piece of a round as the watch names it: "O11 รอบ 3", [hours] "02:30 ถึง 08:30" (owner, 2026-12-24). */
    data class Work(val name: String, val start: LocalDateTime, val end: LocalDateTime) {
        val hours: String get() = PunchClock.workHours(start, end)

        /** Whether this piece is the day job: its name, in either language the phone may use, and its hours. */
        val isJob: Boolean
            get() = (name == "งานประจำ" || name == "Day job") &&
                start.time == RealDay.Job.WEEKDAYS.from && end == start.date.atTime(RealDay.Job.WEEKDAYS.to)
    }

    /** [PunchClock.work] in the words of the phone's own reminder. */
    fun work(sources: List<PunchClock.Source>): List<Work> =
        sources.map { Work(PunchClock.workName(it).split(Regex("\\s+")).joinToString(" "), it.start, it.end) }

    // Its own line, which a watch app from before it leaves out; the name holds spaces and comes last.
    private fun workLines(i: Item): List<String> = i.work.map { "work ${i.id} ${it.start} ${it.end} ${it.name}" }

    /** A snooze length picked on the watch at [at] (tapped "เลื่อน", owner 2026-12-24), for the phone to take over. */
    data class Pick(val minutes: Int, val at: LocalDateTime) {
        fun render(): String = "pick $minutes $at"
    }

    fun parsePick(text: String?): Pick? = text.orEmpty().lines().firstNotNullOfOrNull { line ->
        val f = line.trim().split(' ')
        if (f.size != 3 || f[0] != "pick") return@firstNotNullOfOrNull null
        val minutes = f[1].toIntOrNull()?.takeIf { it in 1..PunchClock.MAX_MINUTES } ?: return@firstNotNullOfOrNull null
        runCatching { Pick(minutes, LocalDateTime.parse(f[2])) }.getOrNull()
    }

    /** A punch clock time that can also be set on the watch (owner, 2026-12-25), and the least it takes. */
    enum class Field(val min: Int) {
        /** Minutes before the start to remind to punch in. */
        LEAD(1),
        /** The same for a night round. */
        NIGHT_LEAD(1),
        /** Minutes after the end to remind to punch out; 0 is on time. */
        OUT_DELAY(0),
        ;

        val range: IntRange get() = min..PunchClock.MAX_MINUTES

        /** The next multiple of [STEP] up or down from [minutes], kept in [range]: what − and + do on the watch. */
        fun step(minutes: Int, up: Boolean): Int =
            (if (up) (minutes / STEP + 1) * STEP else ((minutes + STEP - 1) / STEP - 1) * STEP).coerceIn(range)
    }

    const val STEP = 5

    /**
     * The phone's times as the watch shows them. [on]: the reminder is switched on there; [nightOn]: night rounds have
     * their own lead. [changed]: when each was last changed, on either device; missing when never.
     */
    data class Times(
        val lead: Int, val nightLead: Int, val outDelay: Int, val on: Boolean, val nightOn: Boolean,
        val changed: Map<Field, LocalDateTime> = emptyMap(),
    ) {
        fun minutes(field: Field): Int = when (field) {
            Field.LEAD -> lead
            Field.NIGHT_LEAD -> nightLead
            Field.OUT_DELAY -> outDelay
        }

        fun lines(): List<String> = listOf("times $lead $nightLead $outDelay ${if (on) 1 else 0} ${if (nightOn) 1 else 0}") +
            changed.map { (field, at) -> "timesat ${field.name} $at" }

        companion object {
            fun parse(text: String?): Times? {
                var times: Times? = null
                val changed = HashMap<Field, LocalDateTime>()
                text.orEmpty().lines().forEach { line ->
                    val f = line.trim().split(' ')
                    if (f.size == 6 && f[0] == "times") {
                        val n = f.drop(1).map { it.toIntOrNull() ?: return@forEach }
                        times = Times(n[0], n[1], n[2], n[3] == 1, n[4] == 1)
                    } else if (f.size == 3 && f[0] == "timesat") {
                        val field = Field.entries.firstOrNull { it.name == f[1] } ?: return@forEach
                        runCatching { LocalDateTime.parse(f[2]) }.onSuccess { changed[field] = it }
                    }
                }
                return times?.copy(changed = changed)
            }
        }
    }

    /** A time set on the watch at [at], for the phone to take over. */
    data class Change(val field: Field, val minutes: Int, val at: LocalDateTime) {
        fun render(): String = "set ${field.name} $minutes $at"
    }

    fun parseChanges(text: String?): List<Change> = text.orEmpty().lines().mapNotNull { line ->
        val f = line.trim().split(' ')
        if (f.size != 4 || f[0] != "set") return@mapNotNull null
        val field = Field.entries.firstOrNull { it.name == f[1] } ?: return@mapNotNull null
        val minutes = f[2].toIntOrNull()?.takeIf { it in field.range } ?: return@mapNotNull null
        runCatching { Change(field, minutes, LocalDateTime.parse(f[3])) }.getOrNull()
    }

    /** [pickedAt]: when [snoozeMinutes] was last picked, on either device; null when never. */
    data class Plan(
        val items: List<Item> = emptyList(), val snoozeMinutes: Int = PunchClock.DEFAULT_SNOOZE, val pickedAt: LocalDateTime? = null,
        /** The phone's "วันนี้หยุด" days, so the watch knows its own has arrived. */
        val off: Map<LocalDate, PunchClock.Off> = emptyMap(),
        /** Null from a phone app that does not send them: the watch then offers no setting. */
        val times: Times? = null,
    ) {
        fun render(): String = (listOf("snooze $snoozeMinutes") + listOfNotNull(pickedAt?.let { "picked $it" }) + items.map { it.render() } + items.filter { it.claimed }.map { "claim ${it.id}" } + items.flatMap(::workLines) + off.map { (d, o) -> o.render(d) } + times?.lines().orEmpty()).joinToString("\n")

        /** These alarms as [state] has them now: without the logged ones, a snoozed one at its snooze, one that rang marked so. */
        fun with(state: PunchClock.State): Plan = copy(
            off = state.off,
            items = items.mapNotNull { i ->
                if (PunchClock.isLogged(i.block, i.kind, state)) return@mapNotNull null
                // Held "วันนี้หยุด": a round of the job alone is over before the next plan says so.
                if (!i.shiftStays && state.off.any { (day, o) -> o.off && PunchClock.offDay(i.block, o.at) == day }) return@mapNotNull null
                val snoozed = state.snoozed[i.id]
                val shown = state.shown[i.id]?.takeIf { snoozed == null || it >= snoozed }
                when {
                    shown != null -> i.copy(shown = shown, at = if (i.at > shown) i.at else PunchClock.againAt(i.id, shown, i.id in state.claimed, snoozeMinutes))
                    snoozed != null -> i.copy(shown = null, at = snoozed)
                    else -> i.copy(shown = null)
                }.copy(claimed = i.id in state.claimed)
            },
        )

        companion object {
            /**
             * The plan to send for the [alarms] the phone just set. When the calendars were not [read] those are the day
             * job's only, so the alarms of the [last] plan stay beside them. [work]: the pieces of each round.
             */
            fun of(
                alarms: List<PunchClock.Alarm>, state: PunchClock.State, snoozeMinutes: Int, last: Plan, read: Boolean, now: LocalDateTime,
                pickedAt: LocalDateTime? = null, work: Map<PunchClock.Block, List<Work>> = emptyMap(),
            ): Plan {
                val items = alarms.map { a ->
                    Item(a.id, a.at, PunchClock.overAt(a.kind, a.block), null, a.block, work = work[a.block].orEmpty())
                }
                val ids = items.map { it.id }.toSet()
                val kept = if (read) emptyList() else last.items.filter { it.id !in ids && it.until > now }
                return Plan(items + kept, snoozeMinutes, pickedAt).with(state)
            }

            /** Reads [render]'s lines; a line it cannot read is left out. */
            fun parse(text: String?): Plan {
                var snooze = PunchClock.DEFAULT_SNOOZE
                val items = ArrayList<Item>()
                val claimed = HashSet<String>()
                val work = HashMap<String, MutableList<Work>>()
                var pickedAt: LocalDateTime? = null
                val off = PunchClock.State.parse(text).off
                text.orEmpty().lines().forEach { line ->
                    val w = line.trim().split(' ', limit = 5)
                    if (w.size == 5 && w[0] == "work") {
                        runCatching { Work(w[4], LocalDateTime.parse(w[2]), LocalDateTime.parse(w[3])) }.onSuccess { work.getOrPut(w[1]) { ArrayList() } += it }
                        return@forEach
                    }
                    val f = line.trim().split(' ')
                    when {
                        f.size == 2 && f[0] == "snooze" -> snooze = PunchClock.minutes(f[1].toIntOrNull(), PunchClock.DEFAULT_SNOOZE)
                        f.size == 2 && f[0] == "claim" -> claimed += f[1]
                        f.size == 2 && f[0] == "picked" -> pickedAt = runCatching { LocalDateTime.parse(f[1]) }.getOrNull()
                        f.size == 6 && f[0] == "alarm" -> runCatching {
                            val block = PunchClock.Block.decode(f[5]) ?: return@runCatching
                            items += Item(f[1], LocalDateTime.parse(f[2]), LocalDateTime.parse(f[3]), f[4].takeIf { it != "-" }?.let(LocalDateTime::parse), block)
                        }
                    }
                }
                return Plan(items.map { it.copy(claimed = it.id in claimed, work = work[it.id].orEmpty()) }, snooze, pickedAt, off, Times.parse(text))
            }
        }
    }

    /** "วันนี้หยุด" held on the watch, or taken back ([off] false), for [day] on the reminder [id] at [at]. */
    data class DayOff(val day: LocalDate, val off: Boolean, val at: LocalDateTime, val id: String) {
        fun render(): String = "${if (off) "dayoff" else "dayon"} $day $at $id"
    }

    fun parseDaysOff(text: String?): List<DayOff> = text.orEmpty().lines().mapNotNull { line ->
        val f = line.trim().split(' ')
        if (f.size != 4 || f[0] != "dayoff" && f[0] != "dayon") return@mapNotNull null
        runCatching { DayOff(LocalDate.parse(f[1]), f[0] == "dayoff", LocalDateTime.parse(f[2]), f[3]) }.getOrNull()
    }

    /**
     * A button tapped on the watch at [at]: "เลื่อน" to [until], or "ลงเวลาแล้ว" when that is null. [claim]: "ลงเวลาแล้ว"
     * well before work, to be asked about again at [until].
     */
    data class Tap(val id: String, val at: LocalDateTime, val until: LocalDateTime? = null, val claim: Boolean = false) {
        fun render(): String = "tap $id $at ${until ?: "-"}" + if (claim) " claim" else ""
    }

    /** "ลงเวลาแล้ว" on the watch, as [PunchClock.State.punched] takes it on the phone. */
    fun punched(id: String, at: LocalDateTime): Tap = PunchClock.askAt(id, at).let { Tap(id, at, it, claim = it != null) }

    fun parseTaps(text: String?): List<Tap> = text.orEmpty().lines().mapNotNull { line ->
        val f = line.trim().split(' ')
        if (f[0] != "tap" || f.size != 4 && !(f.size == 5 && f[4] == "claim")) return@mapNotNull null
        runCatching { Tap(f[1], LocalDateTime.parse(f[2]), f[3].takeIf { it != "-" }?.let(LocalDateTime::parse), f.size == 5) }.getOrNull()
    }

    /**
     * The taps from the watch the phone has yet to act on. They come late and more than once, so one already logged is
     * left out, and a snooze that is over or not later than the phone's own. [test]: the try the phone has waiting, which
     * a tap from an earlier try leaves alone.
     */
    fun news(taps: List<Tap>, state: PunchClock.State, test: Item?, now: LocalDateTime): List<Tap> = taps.filter { t ->
        if (t.id.startsWith(TEST)) return@filter test != null && test.id == t.id && t.at >= test.at.minusSeconds(SKEW_SECONDS)
        if (PunchClock.startOf(t.id) == null || t.id in state.done) return@filter false
        val until = t.until ?: return@filter true
        until > now && state.snoozed[t.id].let { it == null || until > it }
    }

    /**
     * What the watch keeps: the phone's last [plan], when each alarm last [rang] here, and the [taps] and the snooze
     * length [pick]ed here that the phone may not have yet.
     */
    data class Watch(
        val plan: Plan = Plan(), val rang: Map<String, LocalDateTime> = emptyMap(), val taps: List<Tap> = emptyList(), val pick: Pick? = null,
        val daysOff: List<DayOff> = emptyList(),
        /** Times set here that the phone may not have yet, one a field. */
        val changes: List<Change> = emptyList(),
    ) {
        fun changed(field: Field, minutes: Int, at: LocalDateTime): Watch {
            // Set after seeing the phone's value, so it is the later one even if this clock is a little behind.
            val later = plan.times?.changed?.get(field)?.plusSeconds(1)?.takeIf { it > at } ?: at
            return copy(changes = changes.filter { it.field != field } + Change(field, minutes.coerceIn(field.range), later))
        }

        /** [field] as set here, else as the phone has it; null when the phone has not sent its times. */
        fun minutes(field: Field): Int? = plan.times?.let { t -> changes.firstOrNull { it.field == field }?.minutes ?: t.minutes(field) }

        /**
         * "วันนี้หยุด" or its undo tapped here. The undo lets the reminder ring again here even out of the phone's reach:
         * [back] are the alarms as they were when it was held, for a plan from the phone that has dropped them since.
         */
        fun dayOff(tap: DayOff, back: List<Item> = emptyList()): Watch = copy(
            daysOff = daysOff.filter { it.day != tap.day } + tap,
            rang = if (tap.off) rang else rang - tap.id,
            plan = if (tap.off) plan else plan.copy(items = plan.items + back.filter { b -> plan.items.none { it.id == b.id } }),
        )

        /**
         * Whether [i] is a round of the job alone on a day said to be off here. One with a shift in it is not: out of
         * the phone's reach it goes on ringing, as the shift still has to be punched.
         */
        private fun silenced(i: Item): Boolean =
            !i.shiftStays && daysOff.any { it.off && PunchClock.offDay(i.block, it.at) == it.day }


        /** The snooze length in force here. */
        val snoozeMinutes: Int get() = pick?.minutes ?: plan.snoozeMinutes

        fun picked(minutes: Int, at: LocalDateTime): Watch = copy(pick = Pick(minutes, at))

        /** What the phone has to hear. */
        fun outbox(): String = (taps.map { it.render() } + listOfNotNull(pick?.render()) + daysOff.map { it.render() } + changes.map { it.render() }).joinToString("\n")

        /**
         * When alarm [i] rings here next; null when it does not. The phone's ring now waiting for a tap, its next one and
         * the end of a snooze tapped here each ring once, so out of reach it rings for the time it knows and then stops. A punch in snoozed here or
         * asked about goes on, until [GO_ON_MINUTES] into the round.
         */
        /**
         * When [i], held at [at], comes again: a snooze later; but a punch in of a round the job began, with a shift
         * starting later, comes the same lead before that shift instead, as the job's punch is gone.
         */
        private fun heldAgain(i: Item, at: LocalDateTime): LocalDateTime {
            val snoozed = at.plusMinutes(snoozeMinutes.toLong())
            if (i.kind != PunchClock.Kind.IN) return snoozed
            val shift = i.work.filterNot { it.isJob }.minByOrNull { it.start }?.takeIf { it.start > i.block.start } ?: return snoozed
            val lead = ChronoUnit.MINUTES.between(i.at, i.block.start).coerceAtLeast(0)
            return maxOf(shift.start.minusMinutes(lead), snoozed)
        }

        private fun nextOf(i: Item): LocalDateTime? {
            if (silenced(i)) return null
            val tap = tapOn(i)
            if (tap != null && tap.until == null) return null
            // Snoozed on the phone to a later time than here: the phone's holds, as [news] has it there.
            val until = tap?.until?.takeUnless { i.shown == null && i.at > it }
            val last = rang[i.id]
            val moved = last != null && i.shown == null && i.at > last.plusSeconds(SKEW_SECONDS)
            val again = last?.takeIf { (asks(i) || tap != null) && !moved }?.let { PunchClock.againAt(i.id, it, asks(i), snoozeMinutes) }
                ?.takeIf { i.id.startsWith("punch-in-") && it < i.block.start.plusMinutes(GO_ON_MINUTES) }
            // "วันนี้หยุด" held on a round with a shift in it takes the job away, not the shift's punch: out of the
            // phone's reach it comes again like a snooze.
            val held = last?.let { l -> daysOff.firstOrNull { it.off && it.id == i.id && it.at >= l } }
                ?.takeIf { !moved }?.let { heldAgain(i, it.at) }
            return listOfNotNull(i.shown, i.at, until, again, held)
                .filter { until == null || it >= until }
                .filter { last == null || it > last.plusSeconds(SKEW_SECONDS) }
                .minOrNull()?.takeIf { it < i.until }
        }

        /** The tap here that holds for [i]; every try has the same id, so one tapped before this try was set does not. */
        private fun tapOn(i: Item): Tap? =
            taps.firstOrNull { it.id == i.id }?.takeIf { !i.id.startsWith(TEST) || it.at >= i.at.minusSeconds(SKEW_SECONDS) }

        /**
         * Whether [i] asks about a punch in said to be logged: as the last tap here says, until the phone's own time for
         * it is as late, which then knows better.
         */
        fun asks(i: Item): Boolean {
            val tap = tapOn(i)
            val until = tap?.until ?: return i.claimed
            return if ((i.shown ?: i.at) >= until) i.claimed else tap.claim
        }

        /** When to wake next, which is in the past for a ring that is late; null when nothing is ahead. */
        fun next(now: LocalDateTime): LocalDateTime? = plan.items.filter { it.until > now }.mapNotNull(::nextOf).minOrNull()

        /** The alarms to ring at [now]. */
        fun due(now: LocalDateTime): List<Item> = plan.items.filter { i -> i.until > now && nextOf(i)?.let { it <= now } == true }

        fun rangAt(ids: List<String>, now: LocalDateTime): Watch = copy(rang = rang + ids.associateWith { now })

        fun tapped(tap: Tap): Watch = copy(taps = taps.filter { it.id != tap.id } + tap)

        /** A new plan from the phone. A tap on an alarm it no longer has, or has as tapped, has done its work. */
        fun received(plan: Plan): Watch {
            val ids = plan.items.map { it.id }.toSet()
            return Watch(
                plan,
                rang.filterKeys { it in ids },
                taps.filter { t -> t.id in ids && plan.items.none { it.id == t.id && it.shown == null && it.at == t.until && it.claimed == t.claim } },
                // The phone has a pick as late as this one, so it has heard it, or picked again since.
                pick?.takeIf { p -> plan.pickedAt.let { it == null || p.at > it } },
                daysOff.filter { d -> plan.off[d.day].let { it == null || d.at > it.at } },
                changes.filter { c -> plan.times?.changed?.get(c.field).let { it == null || c.at > it } },
            )
        }

        /** Whether alarm [id], ringing here, is over: tapped here, or logged, snoozed or moved on the phone. */
        fun over(id: String, now: LocalDateTime): Boolean {
            val i = plan.items.firstOrNull { it.id == id } ?: return true
            val last = rang[id] ?: return true
            val tap = tapOn(i)
            if (i.until <= now || silenced(i) || tap != null && tap.at >= last) return true
            // The button was held on this very ring, which stops it whatever the round holds.
            if (daysOff.any { it.off && it.id == id && it.at >= last }) return true
            // Or on the phone, which says on which reminder.
            if (plan.off.values.any { it.off && it.id == id && it.at >= last }) return true
            return i.shown == null && i.at > last.plusSeconds(SKEW_SECONDS) && i.at > now
        }

        fun render(): String =
            (listOf(plan.render()) + rang.map { (id, at) -> "rang $id $at" } + taps.map { it.render() } + listOfNotNull(pick?.render()) + daysOff.map { it.render() } + changes.map { it.render() }).joinToString("\n")

        companion object {
            fun parse(text: String?): Watch {
                val rang = text.orEmpty().lines().mapNotNull { line ->
                    val f = line.trim().split(' ')
                    if (f.size != 3 || f[0] != "rang") null else runCatching { f[1] to LocalDateTime.parse(f[2]) }.getOrNull()
                }.toMap()
                return Watch(Plan.parse(text), rang, parseTaps(text), parsePick(text), parseDaysOff(text), parseChanges(text))
            }
        }
    }
}
