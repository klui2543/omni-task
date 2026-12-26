package app.omnitask.model

import app.omnitask.time.*
import kotlinx.datetime.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Whether the owner's running gets better, and what goes with it, from the notes of [RunLog] (Klui's pick from the mock,
 * 2026-12-27). Only easy runs are weighed, each at the pace it would have at a heart rate of [AT_HR]: a faster run with
 * a faster heart says nothing about fitness. The limits here (2%, 3 and 12 runs) are a first guess of ours, to be looked
 * at again once there are 6 to 8 weeks of runs.
 */
object RunStats {
    /** The plan's easy run: an average heart rate no higher than this. */
    const val EASY_HR = 135
    private const val AT_HR = 130
    /** Shorter than this says too little about pace. */
    private const val EASY_KM = 1.0
    /** Less of a difference than this is none. */
    private const val SAME = 0.02
    private const val NOW_DAYS = 14L
    private const val BEFORE_DAYS = 28L
    /** Easy runs each side of the verdict needs. */
    private const val SIDE = 3
    /** Easy runs before anything is said of what goes together, and how far back they are taken from. */
    const val LINK_RUNS = 12
    const val LINK_WEEKS = 12
    const val WEEKS = 6
    private const val EXPORT_DAYS = 28L
    /** A weighing stands for the runs of this many days after it. */
    private const val WEIGHT_DAYS = 7L

    enum class Kind { BETTER, SAME, WORSE, UNKNOWN }

    /** [why]: what it rests on. [note]: what else changed and may be part of it. */
    data class Verdict(val kind: Kind, val why: String, val note: String? = null)

    enum class Topic { SPEED, DISTANCE, SLEEP, RESTING, WEIGHT, FAT }

    enum class Factor { SLEEP, TRAINING, WEIGHT }

    /** One easy run: its pace at the same heart rate, and the factor's value. */
    data class Dot(val day: LocalDate, val x: Double, val pace: Double)

    /** The runs of one side of a comparison, and their pace. */
    data class Side(val name: String, val runs: Int, val pace: Double)

    /** [good]: true when more of it goes with faster runs, false with slower, null when nothing is said. [unsure]: something else moved with it. */
    data class Link(val title: String, val why: String, val dots: List<Dot>, val more: Side? = null, val less: Side? = null, val good: Boolean? = null, val unsure: Boolean = false)

    /** Everything known, from any number of months. [unread]: months ("2026-12") whose note is there but could not be read. [lost]: not even the folder could. */
    class Data(runs: List<RunLog.Run>, days: List<RunLog.Day>, val unread: Set<String> = emptySet(), val lost: Boolean = false) {
        val runs = runs.sortedBy { it.start }
        val days = days.sortedBy { it.date }
        /** The first day anything is known of. */
        val since: LocalDate? = listOfNotNull(this.runs.firstOrNull()?.start?.date, this.days.firstOrNull()?.date).minOrNull()
        val isEmpty get() = runs.isEmpty() && days.isEmpty()

        internal val easy = this.runs.mapNotNull { r -> evened(r)?.let { r to it } }

        /** Months not read that have a day between [from] and [to]. */
        internal fun unreadIn(from: LocalDate, to: LocalDate) =
            unread.filter { m -> m >= RunLog.month(from) && m <= RunLog.month(to) }.sorted()

        /** Why the days from [from] to [to] cannot be weighed, null when all their notes were read. */
        internal fun gap(from: LocalDate, to: LocalDate): String? = when {
            lost -> tr("อ่านโน้ตการวิ่งไม่ได้ จึงยังเทียบไม่ได้", "The run notes could not be read, so there is nothing to compare")
            else -> unreadIn(from, to).takeIf { it.isNotEmpty() }?.joinToString(", ")?.let { tr("อ่านโน้ตของเดือน $it ไม่ได้ จึงยังเทียบไม่ได้", "The notes of $it could not be read, so there is nothing to compare") }
        }

        /** Whether the watch told anything at all between [from] and [to]: with nothing, "no run" is not known either. */
        internal fun told(from: LocalDate, to: LocalDate) = this.runs.any { it.start.date in from..to } || this.days.any { it.date in from..to }

        /** Kilometres run from [from] to [to]; null when a part of it is not known. */
        internal fun km(from: LocalDate, to: LocalDate): Double? {
            val inside = this.runs.filter { it.start.date in from..to }
            return if (unreadIn(from, to).isNotEmpty() || inside.any { it.km == null }) null else inside.sumOf { it.km ?: 0.0 }
        }

        internal fun weightAt(day: LocalDate): Double? =
            this.days.lastOrNull { it.weight != null && it.date <= day && it.date >= day.minusDays(WEIGHT_DAYS) }?.weight
    }

    /** Seconds a kilometre. */
    fun pace(r: RunLog.Run): Double? = r.km?.takeIf { it > 0 }?.let { r.seconds / it }

    /** The pace of an easy run at a heart rate of [AT_HR]; null for any other run. */
    private fun evened(r: RunLog.Run): Double? {
        val hr = r.avgHr?.takeIf { it in 1..EASY_HR } ?: return null
        if ((r.km ?: 0.0) < EASY_KM) return null
        return pace(r)?.let { it * hr / AT_HR }
    }

    fun verdict(d: Data, today: LocalDate): Verdict {
        val cut = today.minusDays(NOW_DAYS)
        val first = cut.minusDays(BEFORE_DAYS)
        fun late(day: LocalDate) = day > cut && day <= today
        fun early(day: LocalDate) = day > first && day <= cut
        d.gap(first.plusDays(1), today)?.let { return Verdict(Kind.UNKNOWN, it) }
        val now = d.easy.filter { late(it.first.start.date) }
        val before = d.easy.filter { early(it.first.start.date) }
        if (now.size < SIDE || before.size < SIDE) return Verdict(
            Kind.UNKNOWN,
            tr(
                "ต้องมีวิ่งเบา (ชีพจรเฉลี่ยไม่เกิน $EASY_HR และยาว 1 กม. ขึ้นไป) ช่วงละ $SIDE ครั้ง ตอนนี้ 2 สัปดาห์ล่าสุดมี ${now.size} ครั้ง 4 สัปดาห์ก่อนหน้ามี ${before.size} ครั้ง",
                "Needs $SIDE easy runs (average heart rate up to $EASY_HR, 1 km or longer) on each side: ${now.size} in the last 2 weeks, ${before.size} in the 4 before",
            ),
        )
        val was = before.map { it.second }.average()
        val gain = was - now.map { it.second }.average()
        val kind = if (abs(gain) / was < SAME) Kind.SAME else if (gain > 0) Kind.BETTER else Kind.WORSE
        val seconds = abs(gain).roundToInt()
        val why = when (kind) {
            Kind.BETTER -> tr("วิ่งเบาเร็วขึ้น $seconds วินาทีต่อกม. ที่ชีพจรเท่าเดิม", "Easy runs are $seconds s a km faster at the same heart rate")
            Kind.WORSE -> tr("วิ่งเบาช้าลง $seconds วินาทีต่อกม. ที่ชีพจรเท่าเดิม", "Easy runs are $seconds s a km slower at the same heart rate")
            else -> tr("ความเร็วที่ชีพจรเท่าเดิมต่างไม่ถึง 2%", "Pace at the same heart rate changed by less than 2%")
        }
        val lost = both(d.days.filter { early(it.date) }.mapNotNull { it.weight }, d.days.filter { late(it.date) }.mapNotNull { it.weight })
        val shorter = both(before.mapNotNull { it.first.slept?.toDouble() }, now.mapNotNull { it.first.slept?.toDouble() })
        val note = when {
            kind == Kind.BETTER && lost != null && lost >= 0.3 -> tr("น้ำหนักลดด้วย ${one(lost)} กก. ส่วนหนึ่งอาจมาจากตัวเบาลง", "Weight is down ${one(lost)} kg too: part of it may be from being lighter")
            kind != Kind.BETTER && shorter != null && shorter >= 30 -> shorter.roundToInt().let {
                tr("ช่วงนี้นอนก่อนวิ่งน้อยลงเฉลี่ย ${FreeTime.dur(it)} อาจยังล้าอยู่", "Sleep before runs is ${FreeTime.dur(it)} shorter lately: still tired, maybe")
            }
            else -> null
        }
        return Verdict(kind, why, note)
    }

    /** How much lower the second average is than the first; null when either has nothing. */
    private fun both(first: List<Double>, second: List<Double>) = if (first.isEmpty() || second.isEmpty()) null else first.average() - second.average()

    /** The Sundays of the last [WEEKS] weeks, this one last. */
    fun weeks(today: LocalDate): List<LocalDate> = RunPlan.weekOf(today).let { w -> (WEEKS - 1 downTo 0).map { w.minusWeeks(it.toLong()) } }

    /** One value for the week that starts on [week], null when it is not known. */
    fun value(d: Data, topic: Topic, week: LocalDate, today: LocalDate): Double? {
        val end = week.plusDays(6)
        fun <T> mean(from: List<T>, of: (T) -> Double?) = from.mapNotNull(of).takeIf { it.isNotEmpty() }?.average()
        val runs = d.runs.filter { it.start.date in week..end }
        val days = d.days.filter { it.date in week..end }
        return when (topic) {
            Topic.SPEED -> mean(d.easy.filter { it.first.start.date in week..end }) { it.second }
            // A week without a run is 0 km only when the watch told something else in it; on its first two days the week just begun may lean on the one before.
            Topic.DISTANCE -> if (d.told(if (today in week..week.plusDays(1)) week.minusDays(7) else week, end)) d.km(week, end) else null
            Topic.SLEEP -> mean(runs) { it.slept?.toDouble() }
            Topic.RESTING -> mean(days) { it.restingHr?.toDouble() }
            Topic.WEIGHT -> mean(days) { it.weight }
            Topic.FAT -> mean(days) { it.fat }
        }
    }

    fun link(d: Data, f: Factor, today: LocalDate): Link {
        val from = today.minusWeeks(LINK_WEEKS.toLong())
        val easy = d.easy.filter { it.first.start.date > from && it.first.start.date <= today }
        // The seven days before a run are only known from a week after the first thing recorded, and when the watch told something in them.
        fun training(day: LocalDate): Double? = day.minusDays(7).let { a -> if (d.since == null || a < d.since || !d.told(a, day.minusDays(1))) null else d.km(a, day.minusDays(1)) }
        fun x(r: RunLog.Run, f: Factor): Double? = when (f) {
            Factor.SLEEP -> r.slept?.toDouble()
            Factor.TRAINING -> training(r.start.date)
            Factor.WEIGHT -> d.weightAt(r.start.date)
        }
        val dots = easy.mapNotNull { (r, p) -> x(r, f)?.let { Dot(r.start.date, it, p) } }
        d.gap(from.plusDays(1), today)?.let { return Link(tr("ยังสรุปไม่ได้", "Nothing to say yet"), it, dots) }
        if (dots.size < LINK_RUNS) return Link(
            tr("รออีก ${LINK_RUNS - dots.size} ครั้ง", "${LINK_RUNS - dots.size} more runs to go"),
            tr("ต้องมีวิ่งเบาที่มีข้อมูลนี้ครบ $LINK_RUNS ครั้งก่อนจึงสรุป", "Needs $LINK_RUNS easy runs with this known before it says anything"), dots,
        )
        val sorted = dots.sortedBy { it.x }
        // The top and the bottom third by value: equal values stay on one side.
        val third = dots.size / 3
        val low = sorted[third - 1].x
        val high = sorted[dots.size - third].x
        val (more, less) = if (f == Factor.SLEEP) dots.filter { it.x >= 7 * 60 } to dots.filter { it.x < 6 * 60 } else dots.filter { it.x >= high } to dots.filter { it.x <= low }
        if (more.size < SIDE || less.size < SIDE) return Link(
            tr("ยังเทียบไม่ได้", "Not enough to compare"),
            tr(
                "ต้องมีฝั่งละ $SIDE ครั้ง ตอนนี้นอน 7 ชม. ขึ้นไป ${more.size} ครั้ง ไม่ถึง 6 ชม. ${less.size} ครั้ง",
                "Needs $SIDE runs on each side: ${more.size} after 7 h of sleep or more, ${less.size} after less than 6 h",
            ),
            dots,
        )
        val spread = sorted.last().x - sorted.first().x
        if (f == Factor.WEIGHT && spread < 0.5) return Link(tr("ยังดูไม่ได้", "Nothing to see yet"), tr("น้ำหนักแทบไม่เปลี่ยนในช่วงนี้", "Weight hardly changed in this time"), dots)
        if (f == Factor.TRAINING && spread < 2) return Link(tr("ยังดูไม่ได้", "Nothing to see yet"), tr("ระยะซ้อมแทบไม่เปลี่ยนในช่วงนี้", "Training distance hardly changed in this time"), dots)

        if (f != Factor.SLEEP && low == high) return Link(tr("ยังเทียบไม่ได้", "Not enough to compare"), tr("ค่าส่วนใหญ่เท่ากัน จึงแบ่งเป็นสองฝั่งไม่ได้", "Most values are the same, so there are no two sides to compare"), dots)
        val a = Side(sideName(f, true), more.size, more.map { it.pace }.average())
        val b = Side(sideName(f, false), less.size, less.map { it.pace }.average())
        if (abs(a.pace - b.pace) / b.pace < SAME) return Link(tr("ยังไม่เห็นว่าเกี่ยวกัน", "No link seen so far"), tr("ต่างกันไม่ถึง 2%", "Less than 2% apart"), dots, a, b)
        // Whether the other one moved with it is not known with too few weighings: said, not passed over.
        var open = ""
        if (f != Factor.SLEEP) {
            val pairs = easy.mapNotNull { (r, _) -> (x(r, Factor.TRAINING) ?: return@mapNotNull null) to (x(r, Factor.WEIGHT) ?: return@mapNotNull null) }
            if (pairs.size < LINK_RUNS) open = if (f == Factor.WEIGHT) tr(" และยังไม่รู้ว่าระยะซ้อมเปลี่ยนไปพร้อมกันไหม", ", and whether training changed with it is not known") else tr(" และยังไม่รู้ว่าน้ำหนักเปลี่ยนไปพร้อมกันไหม", ", and whether weight changed with it is not known")
            val together = if (pairs.size < LINK_RUNS) 0.0 else correlation(pairs)
            if (abs(together) > 0.6) return Link(
                tr("ยังแยกไม่ออก", "Cannot be told apart yet"),
                if (together < 0) tr("น้ำหนักกับระยะซ้อมเปลี่ยนสวนทางกัน จึงบอกไม่ได้ว่าอะไรเกี่ยวกับความเร็ว", "Weight and training moved in opposite ways, so which of them goes with pace is not known")
                else tr("น้ำหนักกับระยะซ้อมขึ้นลงพร้อมกัน จึงบอกไม่ได้ว่าอะไรเกี่ยวกับความเร็ว", "Weight and training went up and down together, so which of them goes with pace is not known"),
                dots, a, b, unsure = true,
            )
        }
        val good = a.pace < b.pace
        val what = when (f) {
            Factor.SLEEP -> tr("นอนมากกว่า", "More sleep")
            Factor.TRAINING -> tr("ซ้อมมากกว่า", "More training")
            Factor.WEIGHT -> tr("น้ำหนักมากกว่า", "More weight")
        }
        return Link(
            what + if (good) tr(" มักวิ่งเร็วกว่า", ": often faster") else tr(" มักวิ่งช้ากว่า", ": often slower"),
            tr("แปลว่าไปด้วยกัน ยังไม่ยืนยันว่าเป็นสาเหตุ", "They go together; that does not make it the cause") + open, dots, a, b, good,
        )
    }

    private fun sideName(f: Factor, more: Boolean) = when (f) {
        Factor.SLEEP -> if (more) tr("นอน 7 ชม. ขึ้นไป", "7 h of sleep or more") else tr("นอนไม่ถึง 6 ชม.", "Less than 6 h of sleep")
        Factor.TRAINING -> if (more) tr("ซ้อม 7 วันก่อนหน้ามาก", "Most training in the 7 days before") else tr("ซ้อม 7 วันก่อนหน้าน้อย", "Least training in the 7 days before")
        Factor.WEIGHT -> if (more) tr("ช่วงน้ำหนักมาก", "Heaviest") else tr("ช่วงน้ำหนักน้อย", "Lightest")
    }

    private fun correlation(pairs: List<Pair<Double, Double>>): Double {
        val x = pairs.map { it.first }.average()
        val y = pairs.map { it.second }.average()
        val up = pairs.sumOf { (it.first - x) * (it.second - y) }
        val u = pairs.sumOf { (it.first - x) * (it.first - x) }
        val v = pairs.sumOf { (it.second - y) * (it.second - y) }
        return if (u > 0 && v > 0) up / sqrt(u * v) else 0.0
    }

    fun name(k: Kind): String = when (k) {
        Kind.BETTER -> tr("ดีขึ้น", "Better")
        Kind.SAME -> tr("คงที่", "Steady")
        Kind.WORSE -> tr("แย่ลง", "Worse")
        Kind.UNKNOWN -> tr("ข้อมูลไม่พอ", "Not enough data")
    }

    fun name(t: Topic): String = when (t) {
        Topic.SPEED -> tr("ความเร็ว", "Pace")
        Topic.DISTANCE -> tr("ระยะ", "Distance")
        Topic.SLEEP -> tr("การนอน", "Sleep")
        Topic.RESTING -> tr("ชีพจรพัก", "Resting HR")
        Topic.WEIGHT -> tr("น้ำหนัก", "Weight")
        Topic.FAT -> tr("ไขมัน", "Body fat")
    }

    fun name(f: Factor): String = when (f) {
        Factor.SLEEP -> tr("การนอน", "Sleep")
        Factor.TRAINING -> tr("ระยะซ้อม", "Training")
        Factor.WEIGHT -> tr("น้ำหนัก", "Weight")
    }

    /** 7:41 */
    fun clock(seconds: Double): String = seconds.roundToInt().let { "${it / 60}:${pad2(it % 60)}" }

    fun one(x: Double): String = (x * 10).roundToInt().let { "${it / 10}.${it % 10}" }

    /** 18, or 8.4 */
    fun km(x: Double): String = one(x).removeSuffix(".0")

    fun say(t: Topic, x: Double): String = when (t) {
        Topic.SPEED -> clock(x) + tr(" ต่อกม.", " a km")
        Topic.DISTANCE -> km(x) + tr(" กม.", " km")
        Topic.SLEEP -> FreeTime.dur(x.roundToInt())
        Topic.RESTING -> "${x.roundToInt()}" + tr(" ครั้งต่อนาที", " bpm")
        Topic.WEIGHT -> one(x) + tr(" กก.", " kg")
        Topic.FAT -> tr("ราว ", "About ") + one(x) + "%"
    }

    fun say(f: Factor, x: Double): String = when (f) {
        Factor.SLEEP -> FreeTime.dur(x.roundToInt())
        Factor.TRAINING -> km(x) + tr(" กม.", " km")
        Factor.WEIGHT -> one(x) + tr(" กก.", " kg")
    }

    /** What the owner hands to an AI: the verdict, what could not be read ([problem]), every run of the last four weeks (or [all]), what goes with pace, and the question. */
    fun markdown(d: Data, today: LocalDate, all: Boolean, problem: String? = null): String = buildString {
        val v = verdict(d, today)
        append(tr("# ผลการวิ่ง ", "# Running results ")).append(today).append("\n")
        append(tr("สรุป: ", "Verdict: ")).append(name(v.kind)).append(". ").append(v.why)
        v.note?.let { append(". ").append(it) }
        problem?.let { append(tr("\nข้อควรระวัง: ", "\nNote: ")).append(it) }
        append("\n").append(tr("วิธีเทียบ: วิ่งเบา (ชีพจรเฉลี่ยไม่เกิน $EASY_HR ยาว 1 กม. ขึ้นไป) คิด pace ที่ชีพจร $AT_HR 2 สัปดาห์ล่าสุดเทียบ 4 สัปดาห์ก่อนหน้า", "Compared: easy runs (average heart rate up to $EASY_HR, 1 km or longer), pace at a heart rate of $AT_HR, the last 2 weeks with the 4 before")).append("\n")
        append(tr("\n## วิ่ง\n| วันที่ | กม. | pace | HR | นอน 24 ชม. ก่อนวิ่ง | น้ำหนัก กก. |\n", "\n## Runs\n| Date | km | pace | HR | Sleep in the 24 h before | Weight kg |\n")).append("|---|---|---|---|---|---|\n")
        for (r in d.runs) {
            val day = r.start.date
            if (!all && day <= today.minusDays(EXPORT_DAYS)) continue
            val cells = listOf(
                "$day ${pad2(r.start.hour)}:${pad2(r.start.minute)}", r.km?.let(RunLog::two), pace(r)?.let(::clock), r.avgHr?.toString(),
                r.slept?.let { FreeTime.dur(it) }, d.weightAt(day)?.let(::one),
            )
            append("| ").append(cells.joinToString(" | ") { it ?: tr("ไม่มีข้อมูล", "no data") }).append(" |\n")
        }
        val weeks = weeks(today)
        append(tr("\n## รายสัปดาห์ (เริ่มวันอาทิตย์)\n| สัปดาห์ | ", "\n## By week (from Sunday)\n| Week | ")).append(Topic.entries.joinToString(" | ") { name(it) }).append(" |\n|").append("---|".repeat(1 + Topic.entries.size)).append("\n")
        for (w in weeks) append("| ").append(w).append(" | ").append(Topic.entries.joinToString(" | ") { t -> value(d, t, w, today)?.let { say(t, it) } ?: tr("ไม่มีข้อมูล", "no data") }).append(" |\n")
        append(tr("\n## ความเกี่ยวข้องกับความเร็ว\n", "\n## What goes with pace\n"))
        for (f in Factor.entries) link(d, f, today).let { append("- ").append(name(f)).append(": ").append(it.title).append(". ").append(it.why).append("\n") }
        append(tr("\n## คำถาม\nฉันดีขึ้นไหม อะไรถ่วงอยู่ และสัปดาห์หน้าควรปรับอะไร 1 อย่าง\n", "\n## Question\nAm I getting better, what holds me back, and what one thing should I change next week?\n"))
    }
}
