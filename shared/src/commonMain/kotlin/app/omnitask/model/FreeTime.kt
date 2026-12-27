package app.omnitask.model

import app.omnitask.notify.CalendarEvent
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import app.omnitask.time.*

/**
 * The owner's free time (owner, 2026-12-22: "how much free time I have and when"), for the home screen widget and the
 * panel on top of the secretary page, so both always say the same. Each day starts from the day plan's own frame
 * ([DayFill.frame]: the day job, the shifts, the events), but not from its wake and bedtime: free time runs from
 * [BAR_FROM] to midnight and no bedtime is told (owner, 2026-12-24, "You still guess my sleep time"). It adds what only
 * this view needs: the sleep after a night shift as the watch recorded it, and which days the shift calendar has not reached. It only reads; nothing is written to the calendar or the notes.
 */
object FreeTime {

    /**
     * What a stretch of the day is. [REST]: not told as free, being too short or next to something. [NIGHT]: before
     * [BAR_FROM], which is told as neither free nor sleep. [PAST] is only in a bar of today.
     */
    enum class Kind { FREE, JOB, SHIFT, EVENT, NAP, REST, NIGHT, PAST }

    /** What is told beside a day's free time. */
    enum class Fit { DAY_OFF, UNKNOWN }

    /** A stretch in minutes from the day's start. */
    data class Span(val from: Int, val to: Int) {
        val len: Int get() = to - from
    }

    data class Piece(val from: Int, val to: Int, val kind: Kind)

    /** Something that takes the owner's time, as the day view lists it; [from] can be before the day and [to] after it. */
    data class Block(val from: Int, val to: Int, val kind: Kind, val title: String, val allDay: Boolean = false)

    /**
     * An all-day entry of the partner's. [takes]: whether it takes their time; null while that is not known, and then
     * nothing of the day is said to be free for both. [asked]: its name does not say, so the owner is asked.
     * [shift]: it takes only the hours of a shift, not the whole day.
     */
    data class Theirs(val title: String, val takes: Boolean?, val asked: Boolean = false, val shift: Boolean = false)

    /** A question for the owner: is the partner busy with [title], first on [date] and on [more] days after it? [answer] is what was said, if anything. */
    data class Ask(val title: String, val date: LocalDate, val answer: Boolean?, val more: Int = 0)

    data class Day(
        val date: LocalDate,
        /** The whole day from 00:00 to 24:00, in order, with no holes. */
        val pieces: List<Piece>,
        val blocks: List<Block>,
        /** Free stretches of [MIN_FREE] minutes or more, and only what is left of them on a day cut by [from]. */
        val free: List<Span>,
        val nap: Span?,
        /** A night shift ran into this morning. */
        val afterNight: Boolean,
        /** Nothing takes the owner's time all day. */
        val dayOff: Boolean,
        /** Leave or a trip that takes the whole day: its title. */
        val away: String?,
        /** The shifts are posted this far; when not, the free time is without shifts that may still come. */
        val posted: Boolean,
        /** Minutes of the day already gone (today only). */
        val gone: Int = 0,
        /** The parts of [free] in which the partner has nothing either, [MIN_FREE] minutes or more ([withPartner]). */
        val both: List<Span> = emptyList(),
        /** The partner's all-day entries. */
        val theirs: List<Theirs> = emptyList(),
    ) {
        val total: Int get() = free.sumOf { it.len }
        val bothTotal: Int get() = both.sumOf { it.len }
        /** Something of the partner's that day still waits for the owner's answer, and nothing else takes the whole day. */
        val unsure: Boolean get() = theirs.any { it.takes == null } && theirs.none { it.takes == true && !it.shift }

        /** This day from minute [now] on: what is past is gone from [free] and grey in the bars. */
        fun from(now: Int): Day = copy(gone = now, free = free.after(now), both = both.after(now).filter { it.len >= MIN_FREE })

        private fun List<Span>.after(now: Int) = mapNotNull { s -> Span(maxOf(s.from, now), s.to).takeIf { it.len > 0 } }
    }

    /** A free stretch shorter than this is not worth telling. */
    const val MIN_FREE = 60
    /** Hours of a shift with no times in the calendar, and of a day away. */
    private const val UNTIMED_FROM = 8 * 60 + 30
    /** The partner's shift with no times: as the one that had them, 12 December 2026. */
    private const val THEIR_SHIFT_FROM = 8 * 60 + 30
    private const val THEIR_SHIFT_TO = 16 * 60 + 30
    private const val UNTIMED_TO = 21 * 60 + 30
    /** A sleep that starts later than this after a night shift is the next night's. */
    private const val CATCH_UP_BY = 18 * 60
    private const val SHIFT_END = 8 * 60 + 30
    /** The hours that can be free, and the bars of the day and week views. */
    const val BAR_FROM = 8 * 60
    const val BAR_TO = 24 * 60
    /** Days in a row without a full day off that the month view points out. */
    private const val LONG_RUN = 7
    private const val DAY = 24 * 60
    private const val NEXT_NOON = DAY + 12 * 60

    /** The days from [from] to [to], both counted. [inp]'s watch sleeps only fill the mornings after a night shift. */
    fun days(inp: DayFill.Input, from: LocalDate, to: LocalDate): List<Day> {
        val plain = DayFill.Input(emptyList(), inp.events, inp.profile, inp.facts, inp.now, inp.memory)
        val posted = RealDay.posted(inp.events.filter { !it.allDay || untimedShift(it, inp) }, inp.profile, inp.facts)
        // A shift calendar with nothing in it was not read, or has nothing posted yet: not a month without shifts.
        val nothingPosted = posted.last == null && (inp.facts.shiftCalendars - inp.facts.othersCalendars).isNotEmpty()
        return generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }.map { day(it, plain, inp.sleeps.orEmpty(), !nothingPosted && posted.covers(it)) }.toList()
    }

    /**
     * A shift with no hours in the calendar: any all-day event of a shift calendar, elsewhere only one whose title
     * starts with the shift word (a note such as "ตารางเวรออก" is not a shift).
     */
    private fun untimedShift(e: CalendarEvent, inp: DayFill.Input) = e.allDay && !inp.facts.isOthers(e) &&
        (e.calendarId in inp.facts.shiftCalendars || inp.profile.shiftWords.any { it.isNotBlank() && e.title.trim().startsWith(it, ignoreCase = true) })

    private fun day(date: LocalDate, inp: DayFill.Input, sleeps: List<SleepSession>, posted: Boolean): Day {
        val fr = DayFill.frame(date, inp)
        val afterNight = fr.mode == DayFill.Mode.AFTER_NIGHT
        val away = if (LookAhead.away(date, inp)) fr.allDay.firstOrNull { RealDay.isDayAway(it, inp.facts) }?.title?.trim() ?: tr("ไม่อยู่บ้าน", "Away") else null
        val taking = fr.timed.filter { DayFill.freeKey(it) !in fr.freed }
        val blocks = buildList {
            if (away != null) add(Block(UNTIMED_FROM, UNTIMED_TO, Kind.EVENT, away, allDay = true))
            fr.allDay.filter { untimedShift(it, inp) }.forEach { add(Block(UNTIMED_FROM, UNTIMED_TO, Kind.SHIFT, RealDay.nameOf(it, inp.profile, inp.facts), allDay = true)) }
            taking.forEach { e ->
                val kind = when {
                    e.id < 0 && e.title == RealDay.jobTitle -> Kind.JOB
                    RealDay.isShift(e, inp.profile, inp.facts) -> Kind.SHIFT
                    else -> Kind.EVENT
                }
                add(Block(DayFill.minutesOf(e.begin, date), DayFill.minutesOf(e.end, date), kind, if (kind == Kind.SHIFT) RealDay.nameOf(e, inp.profile, inp.facts) else e.title))
            }
        }
        val slept = if (!afterNight || away != null) emptyList() else {
            // The night shift that ended this morning; one with no hours is taken to end when รอบ 3 does.
            val ended = taking.filter { RealDay.isNight(it, inp.profile, inp.facts) && it.begin < date.atTime(RealDay.NIGHT_END) && it.end.date == date }
                .maxOfOrNull { DayFill.minutesOf(it.end, date) } ?: SHIFT_END
            sleeps.map { Span(DayFill.minutesOf(it.start, date), DayFill.minutesOf(it.end, date)) }
                .filter { it.to > ended && it.from < CATCH_UP_BY && it.len > 0 }
        }

        val at = Array(DAY) { m -> if (m < BAR_FROM) Kind.NIGHT else Kind.REST }
        fun fill(from: Int, to: Int, kind: Kind) { for (m in maxOf(0, from) until minOf(DAY, to)) at[m] = kind }
        if (away == null) {
            // The morning before the day job is getting ready, not free time.
            val start = maxOf(BAR_FROM, if (fr.job) DayFill.minutesOf(date.atTime(inp.facts.job!!.from), date) else 0)
            fill(start, BAR_TO, Kind.FREE)
            fr.busy.forEach { (a, b) -> clear(at, a, b) }
            // A shift with no hours could be any of them: none of the day is told as free.
            if (blocks.any { it.allDay }) clear(at, 0, DAY)
        }
        slept.forEach { fill(it.from, it.to, Kind.NAP) }
        listOf(Kind.JOB, Kind.EVENT, Kind.SHIFT).forEach { k -> blocks.filter { it.kind == k }.forEach { fill(it.from, it.to, k) } }

        val pieces = runs(at).map { if (it.kind == Kind.FREE && it.to - it.from < MIN_FREE) it.copy(kind = Kind.REST) else it }
        return Day(
            date, join(pieces), blocks.sortedBy { it.from }, pieces.filter { it.kind == Kind.FREE }.map { Span(it.from, it.to) },
            pieces.filter { it.kind == Kind.NAP }.maxByOrNull { it.to - it.from }?.let { Span(it.from, it.to) },
            afterNight, dayOff = blocks.isEmpty() && !afterNight, away = away, posted = posted,
        )
    }

    private fun clear(at: Array<Kind>, from: Int, to: Int) {
        for (m in maxOf(0, from) until minOf(DAY, to)) if (at[m] == Kind.FREE) at[m] = Kind.REST
    }

    private fun runs(at: Array<Kind>): List<Piece> {
        val out = ArrayList<Piece>()
        var from = 0
        for (m in 1..at.size) if (m == at.size || at[m] != at[from]) { out += Piece(from, m, at[from]); from = m }
        return out
    }

    private fun join(pieces: List<Piece>): List<Piece> = pieces.fold(emptyList()) { done, p ->
        val last = done.lastOrNull()
        if (last != null && last.kind == p.kind && last.to == p.from) done.dropLast(1) + last.copy(to = p.to) else done + p
    }

    // ---- Free together with the partner (owner, 2026-12-23) ----

    /** Words in a calendar's label that say it is the partner's. */
    private val PARTNER_WORDS = listOf("แฟน", "partner", "girlfriend", "boyfriend")

    /**
     * Whether [label] says so. Only for a calendar labelled before the switch "ปฏิทินของแฟน": now the owner's switch
     * says whose it is, as a label can be any name (owner, 2026-12-23).
     */
    fun labelSaysPartner(label: String): Boolean = PARTNER_WORDS.any { label.contains(it, ignoreCase = true) }

    /** What the name of an all-day entry of the partner's says (owner, 2026-12-23: "let me tick yes or no if not sure"). */
    enum class Whole { DAY, SHIFT, NOTHING, ASK }

    private val PAYING = listOf("จ่าย", "ชำระ", "ตัดรอบ", "ค่างวด")
    private val AWAY = listOf("กลับบ้าน", "ทริป", "เที่ยว", "ต่างจังหวัด", "ต่างประเทศ", "ลางาน", "ลาพัก", "ลาป่วย", "ลากิจ", "วันลา", "พักร้อน")
    private val AWAY_ENGLISH = Regex("""\b(trip|vacation|leave)\b""", RegexOption.IGNORE_CASE)
    /** Beside "เวร" these can mean there is none, only something about it, or other hours than a day's. */
    private val NO_DAY_SHIFT = listOf("หยุด", "ไม่มี", "แลก", "ขาย", "ตาราง", "ค่า", "เงิน", "ดึก", "บ่าย", "เย็น")

    fun whole(title: String): Whole = when {
        "เวร" in title -> if (NO_DAY_SHIFT.any { it in title }) Whole.ASK else Whole.SHIFT
        // Dispensing medicine is work, not a payment.
        "จ่ายยา" in title -> Whole.ASK
        PAYING.any { it in title } -> Whole.NOTHING
        title == "ลา" || title.startsWith("ลา ") || AWAY.any { it in title } || AWAY_ENGLISH.containsMatchIn(title) -> Whole.DAY
        "วันหยุด" in title -> Whole.NOTHING
        else -> Whole.ASK
    }

    /** An entry's name as the owner's answers are kept, so the same name later is not asked again. */
    fun askKey(title: String): String = title.trim().lowercase()

    /** What to ask about [days], each name once, on the days it touches time the owner has free; answered ones too. */
    fun asks(days: List<Day>): List<Ask> = days.filter { it.free.isNotEmpty() }
        .flatMap { d -> d.theirs.filter { it.asked && (it.takes != null || d.unsure) }.map { Ask(it.title, d.date, it.takes) } }
        .groupBy { askKey(it.title) }.values.map { it.first().copy(more = it.size - 1) }

    /**
     * [days] with what is free for the partner too, whose calendars hold [events]. A timed entry takes its time. An
     * all-day one takes what its name says, a shift the hours of the day job, or else what the owner said in [answers]
     * (by [askKey]: true for busy that whole day).
     */
    fun withPartner(days: List<Day>, events: List<CalendarEvent>, answers: Map<String, Boolean> = emptyMap()): List<Day> = days.map { d ->
        val on = events.filter { it.begin < d.date.plusDays(1).atStartOfDay() && it.end > d.date.atStartOfDay() }
        val named = on.filter { it.allDay }.map { it.title.trim() }.distinct().map { it to whole(it) }
        val theirs = named.map { (title, says) ->
            when (says) {
                Whole.DAY -> Theirs(title, true)
                Whole.SHIFT -> Theirs(title, true, shift = true)
                Whole.NOTHING -> Theirs(title, false)
                Whole.ASK -> Theirs(title, answers[askKey(title)], asked = true)
            }
        }
        val allDay = theirs.any { it.takes != false && !it.shift }
        val taken = taken(d.date, on, theirs)
        val both = if (allDay) emptyList() else taken.fold(d.free) { left, t ->
            left.flatMap { s -> listOf(Span(s.from, minOf(s.to, t.from)), Span(maxOf(s.from, t.to), s.to)).filter { it.len > 0 } }
        }
        d.copy(both = both.filter { it.len >= MIN_FREE }, theirs = theirs)
    }

    /** What the timed ones of [events] and the all-day shifts among [theirs] take of [date]. */
    internal fun taken(date: LocalDate, events: List<CalendarEvent>, theirs: List<Theirs>): List<Span> =
        events.filter { !it.allDay && it.end > it.begin }.map { Span(DayFill.minutesOf(it.begin, date), DayFill.minutesOf(it.end, date)) } +
            if (theirs.any { it.shift }) listOf(Span(THEIR_SHIFT_FROM, THEIR_SHIFT_TO)) else emptyList()

    /** The days with time together, the most first; a day whose shifts are not posted may still fill up, so it is left out. */
    fun togetherDays(days: List<Day>): List<Day> = days.filter { it.posted && it.both.isNotEmpty() }.sortedByDescending { it.bothTotal }

    /** What is drawn of [day] between [from] and [to]: the past in one grey, and the night in the colour of rest. */
    fun bar(day: Day, from: Int = BAR_FROM, to: Int = BAR_TO): List<Piece> = join(
        day.pieces.flatMap { p ->
            val a = maxOf(p.from, from)
            val b = minOf(p.to, to)
            val kind = if (p.kind == Kind.NIGHT) Kind.REST else p.kind
            if (b <= a) emptyList()
            else if (day.gone <= a) listOf(Piece(a, b, kind))
            else if (day.gone >= b) listOf(Piece(a, b, Kind.PAST))
            else listOf(Piece(a, day.gone, Kind.PAST), Piece(day.gone, b, kind))
        },
    )

    /**
     * The fact told beside [day]'s free time, if there is one. What the time suits is the owner's to judge (2026-12-24,
     * "ก"): no word for deep or light work.
     */
    fun fit(day: Day): Fit? = when {
        !day.posted -> Fit.UNKNOWN
        day.dayOff -> Fit.DAY_OFF
        else -> null
    }

    // ---- Now ----

    /** A free stretch on one of the days. */
    data class Slot(val day: Day, val span: Span)

    /** What is going on at minute [at] of [day], and the next free stretch when it is not free. */
    data class Now(val day: Day, val at: Int, val piece: Piece, val next: Slot?, private val tomorrow: Day? = null) {
        val free: Boolean get() = piece.kind == Kind.FREE
        val left: Int get() = piece.to - at

        /** The bar under it: from now to midnight. */
        val bar: List<Piece> get() = bar(day.from(at), at, DAY)

        /** When this may stop being true, in minutes of the day: at midnight at the latest, when the day is a new one. */
        val until: Int get() = piece.to

        /** The shift, job or event going on; one with hours before one without, and the one that ends last when they overlap. */
        val block: Block? get() = day.blocks.filter { it.kind == piece.kind && at >= it.from && at < it.to }.maxWithOrNull(compareBy({ !it.allDay }, { it.to }))

        /** When it ends for the owner, past midnight too (more than 1440): with one of its kind right after it, that one's end. */
        val ends: Int get() {
            var end = block?.to ?: return piece.to
            val all = day.blocks + tomorrow?.blocks.orEmpty().map { it.copy(from = it.from + DAY, to = it.to + DAY) }
            while (true) end = all.filter { it.kind == piece.kind && !it.allDay && it.from <= end && it.to > end }.maxOfOrNull { it.to } ?: return end
        }
    }

    /** [days] starts today; null when it does not. */
    fun now(days: List<Day>, now: LocalDateTime): Now? {
        val today = days.firstOrNull { it.date == now.date } ?: return null
        val at = now.hour * 60 + now.minute
        val piece = today.pieces.first { at >= it.from && at < it.to }
        val next = if (piece.kind == Kind.FREE) null else days.filter { it.date >= now.date }.firstNotNullOfOrNull { d ->
            (if (d === today) d.from(at) else d).free.firstOrNull()?.let { Slot(d, it) }
        }
        return Now(today, at, piece, next, days.firstOrNull { it.date == now.date.plusDays(1) })
    }

    fun headline(n: Now): String {
        // The clock alone would read as today's or tonight's.
        val to = (if (n.ends > NEXT_NOON || n.ends - n.at > DAY) dayName(n.day.date.plusDays((n.ends / DAY).toLong()), n.day.date) + " " else "") + hm(n.ends)
        n.day.away?.let { if (n.piece.kind == Kind.EVENT) return it }
        // A shift with no hours in the calendar has no end to tell.
        if (n.piece.kind == Kind.SHIFT && n.block?.allDay == true) return tr("มีเวรวันนี้ ไม่ระบุเวลา", "A shift today, no hours given")
        return when (n.piece.kind) {
            Kind.FREE -> tr("ว่างถึง $to", "Free until $to")
            Kind.JOB -> tr("ทำงานถึง $to", "At work until $to")
            Kind.SHIFT -> tr("อยู่เวรถึง $to", "On shift until $to")
            Kind.EVENT -> tr("มีนัดถึง $to", "Busy until $to")
            Kind.NAP -> tr("นอนถึง $to", "Asleep until $to")
            // With no time: what comes next can be the job or an event, and [detail] says when it is free.
            Kind.NIGHT, Kind.REST, Kind.PAST -> tr("ยังไม่ว่าง", "Not free yet")
        }
    }

    fun detail(n: Now): String {
        fun posted(d: Day) = if (d.posted) "" else tr(" (ยังไม่รวมเวร)", " (shifts not posted)")
        if (n.free) return tr("เหลือ ${dur(n.left)}", "${dur(n.left)} left") + posted(n.day)
        val s = n.next ?: return tr("ยังไม่เห็นช่วงว่างข้างหน้า", "No free time in sight")
        val whenText = dayName(s.day.date, n.day.date) + " " + hm(s.span.from)
        return tr("ว่างอีกที $whenText นาน ${dur(s.span.len)}", "Free again $whenText for ${dur(s.span.len)}") + posted(s.day)
    }

    /**
     * [detail] cut into the short lines that sit beside the headline (owner's pick ก, 2026-12-24): [lead] with the clock
     * time [time] it is free again (null while free now), [under] how long, and [note] when the shifts of that day are
     * not posted. Today goes unsaid beside the headline.
     */
    data class Side(val lead: String, val time: String?, val under: String, val note: String?)

    /** Null when no free time is in sight: that sentence has no time to set apart, and stays under the headline. */
    fun side(n: Now): Side? {
        fun note(d: Day) = if (d.posted) null else tr("ยังไม่รวมเวร", "shifts not posted")
        if (n.free) return Side(tr("เหลืออีก", "Left"), null, dur(n.left), note(n.day))
        val s = n.next ?: return null
        val day = if (s.day.date == n.day.date) "" else " " + dayName(s.day.date, n.day.date)
        return Side(tr("ว่างอีกที", "Free again") + day, hm(s.span.from), tr("นาน ${dur(s.span.len)}", "for ${dur(s.span.len)}"), note(s.day))
    }

    // ---- Week and month ----

    /** The days with free time and their shifts known, the most first. */
    fun freest(days: List<Day>): List<Day> = days.filter { it.posted && it.total > 0 }.sortedByDescending { it.total }

    data class Month(
        val off: List<Day>,
        /** The longest run of days without a full day off, when it is a week or more. */
        val run: List<Day>,
        /** The day in [run] with the most free time. */
        val freestInRun: Day?,
        /** Night shifts still to come: mornings after one, today's left out once the morning has come. */
        val nights: Int,
        /** The first day the shifts are not posted for. */
        val unknownFrom: LocalDate?,
    )

    /** [days] of one month. Days the shifts are not posted for count for nothing here. */
    fun month(days: List<Day>): Month {
        val known = days.filter { it.posted }
        var run = emptyList<Day>()
        var cur = emptyList<Day>()
        known.forEach { d ->
            cur = if (d.dayOff || d.away != null) emptyList() else cur + d
            if (cur.size > run.size) run = cur
        }
        if (run.size < LONG_RUN) run = emptyList()
        return Month(known.filter { it.dayOff }, run, run.maxByOrNull { it.total }?.takeIf { it.total > 0 }, days.count { it.afterNight && it.gone < 6 * 60 }, days.firstOrNull { !it.posted }?.date)
    }

    // ---- Words, the same on the widget and in the panel ----

    /** The clock time of minute [m]; the end of the day is 24:00, not the 00:00 it started with. */
    fun hm(m: Int): String = if (m == DAY) "24:00" else DayFill.hm(m)

    fun name(kind: Kind): String = when (kind) {
        Kind.FREE -> tr("ว่าง", "Free")
        Kind.JOB -> tr("งานประจำ", "Day job")
        Kind.SHIFT -> tr("เวร", "Shift")
        Kind.EVENT -> tr("นัด", "Event")
        Kind.NAP -> tr("นอนชดเชย", "Catch-up sleep")
        Kind.REST, Kind.NIGHT -> tr("ไม่นับว่าง", "Not counted as free")
        Kind.PAST -> tr("ผ่านแล้ว", "Past")
    }

    /** The word inside a bar, short enough for its stretch. */
    fun short(kind: Kind): String = when (kind) {
        Kind.JOB -> tr("งาน", "Job")
        Kind.NAP -> tr("นอน", "Sleep")
        Kind.REST, Kind.NIGHT, Kind.PAST -> ""
        else -> name(kind)
    }

    fun name(fit: Fit): String = when (fit) {
        Fit.DAY_OFF -> tr("หยุดเต็มวัน", "Full day off")
        Fit.UNKNOWN -> tr("ยังไม่รวมเวร", "Shifts not posted")
    }

    /** "3 ชม. 30 น.", as in the mock the owner picked. */
    fun dur(m: Int): String = listOfNotNull(
        (m / 60).takeIf { it > 0 }?.let { tr("$it ชม.", "$it h") },
        (m % 60).takeIf { it > 0 || m < 60 }?.let { tr("$it น.", "$it min") },
    ).joinToString(" ")

    fun dayName(d: LocalDate, today: LocalDate): String = when (d) {
        today -> tr("วันนี้", "Today")
        today.plusDays(1) -> tr("พรุ่งนี้", "Tomorrow")
        else -> Profile.dayName(d.dayOfWeek)
    }

    /** "22 ธ.ค." */
    fun dateName(d: LocalDate): String = "${d.dayOfMonth} ${Countdown.monthShort(d)}"
}
