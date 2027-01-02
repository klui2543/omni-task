package app.omnitask.model

import app.omnitask.data.TaskLine
import app.omnitask.time.*
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Unfinished work asked about one card at a time (owner's pick ค, 2027-01-02, and "Ok" to the mock): tasks past
 * their day, links whose day went by unseen, then tasks with no day. Each answer leaves the card with a day, so the
 * pile gets smaller and what is left for today is short. Pure: the phone keeps the deck and writes the notes, the
 * watch shows the same one and sends back what was tapped.
 */
object NagDeck {
    /** The phone's deck for the watch, and the watch's answers for the phone: [render]'s text and [renderTaps]'s, under [KEY]. */
    const val TO_WATCH = "/nag/deck"
    const val TO_PHONE = "/nag/taps"
    const val KEY = "nag"

    /** A longer pile is not asked about in one go: the rest comes another day. */
    const val MAX_CARDS = 10
    const val MAX_UNDATED = 5
    /** Places kept for links and undated tasks when overdue tasks alone would fill the deck. */
    private const val KEEP_LINKS = 2
    private const val KEEP_UNDATED = 2
    private const val WEEK_DAYS = 6
    /** A day at work weighs as much as this many things already on a day, when a card is given a day of the week. */
    private const val WORK_WEIGHT = 2

    @Serializable
    enum class Kind { TASK, LINK }

    /**
     * NOW: starts it, the deck is over. TODAY, WEEK: given a day. DROP: not doing it. SKIP: the watch's "ไว้ก่อน", nothing
     * is written and it is asked another time.
     */
    @Serializable
    enum class Answer { NOW, TODAY, WEEK, DROP, SKIP }

    /** One question. [raw], [file] and [index] find its line; [late] is how many days past its day, 0 with no day. */
    @Serializable
    data class Card(
        val id: String, val kind: Kind, val title: String, val raw: String, val file: String, val index: Int = -1,
        val late: Int = 0, val sub: String = "", val url: String = "", val repeats: Boolean = false,
    )

    /** What was said to [card]; [day] is the day it got (days since 1970), null for DROP and SKIP. [turn]: how many answers to it were taken back before. */
    @Serializable
    data class Said(val card: String, val answer: Answer, val day: Int? = null, val turn: Int = 0)

    /** A day of the coming week, for [weekDay]: whether it is a day off, and how much is on it. */
    @Serializable
    data class Day(val day: Int, val off: Boolean, val load: Int)

    /**
     * One time the deck came up, at [at] (epoch millis). [rings]: the watch is to ring it too, which it does only when the
     * phone is not in use. [stopped]: "พอแค่นี้", or closed on the phone. [test]: a try, which writes nothing. [pile]: how many
     * things wait in all, those with no card here too. [undone]: a card for each answer taken back, so the other device's copy
     * of that answer is known to be old.
     */
    @Serializable
    data class Deck(
        val id: String, val at: Long, val today: Int, val cards: List<Card>, val week: List<Day> = emptyList(), val said: List<Said> = emptyList(),
        val rings: Boolean = false, val stopped: Boolean = false, val test: Boolean = false, val pile: Int = cards.size, val undone: List<String> = emptyList(),
    ) {
        fun answerOf(card: Card): Said? = said.firstOrNull { it.card == card.id }

        /** The card being asked about; null when the deck is over. */
        val current: Card? get() = if (stopped || said.any { it.answer == Answer.NOW }) null else cards.firstOrNull { answerOf(it) == null }
        val over: Boolean get() = current == null
        val number: Int get() = current?.let { cards.indexOf(it) + 1 } ?: cards.size
        val left: Int get() = if (over) 0 else cards.count { answerOf(it) == null }

        /** What waits besides the card being asked about, with or without a card here. */
        val more: Int get() = if (over) 0 else left - 1 + pile - cards.size

        /** Whether this counts as having looked at the pile today: a card was given an answer, or the owner said enough. */
        val answered: Boolean get() = stopped || said.any { it.answer != Answer.SKIP }

        fun cardsSaid(answer: Answer): List<Pair<Card, Said>> = cards.mapNotNull { c -> answerOf(c)?.takeIf { it.answer == answer }?.let { c to it } }

        /** The deck once [card] got [answer]. A card already answered keeps its answer, unless that was only put off. */
        fun say(card: String, answer: Answer): Deck {
            if (stopped || cards.none { it.id == card }) return this
            return put(card, answer)
        }

        private fun put(card: String, answer: Answer): Deck {
            val had = said.firstOrNull { it.card == card }
            if (had != null && (had.answer != Answer.SKIP || answer == Answer.SKIP)) return this
            val day = when (answer) {
                Answer.NOW, Answer.TODAY -> today
                Answer.WEEK -> weekDay()
                Answer.DROP, Answer.SKIP -> null
            }
            return copy(said = said.filter { it.card != card } + Said(card, answer, day, turn(card)))
        }

        private fun turn(card: String): Int = undone.count { it == card }

        /** [s], said on the other device. One taken back since is old; one given before this deck was stopped still counts. */
        fun hear(s: Said): Deck = if (s.turn < turn(s.card) || cards.none { it.id == s.card }) this else put(s.card, s.answer)

        /** Takes back the answer to [card]. */
        fun unsay(card: String): Deck = copy(said = said.filter { it.card != card }, undone = undone + card)

        /** The day a card put off to this week gets: a day off and a light one first, then the nearest, counting what this deck put there. */
        private fun weekDay(): Int = week.minByOrNull { d ->
            d.load + said.count { it.day == d.day } + if (d.off) 0 else WORK_WEIGHT
        }?.day ?: (today + 1)
    }

    /**
     * The deck of [now]'s day, empty when nothing waits. Overdue and undated work the owner paused on purpose ([Resting]) is
     * left out, as on every other screen, and so is undated work kept for the future. Work someone waits for (#รอ) is asked about.
     * [off]: whether a day has no work on it.
     */
    fun build(id: String, at: Long, today: LocalDate, tasks: List<Task>, links: List<Bookmarks.Link>, rings: Boolean, test: Boolean = false, off: (LocalDate) -> Boolean): Deck {
        val open = tasks.filter { it.isOpen && !it.todayCopy && it.title.isNotBlank() && !Resting.of(it, today) }
        fun dayOf(t: Task) = t.due ?: t.scheduled ?: t.start
        val late = open.filter { it.bucket(today) == DateBucket.OVERDUE }.sortedBy { dayOf(it) }.map { t ->
            card(t, ChronoUnit.DAYS.between(dayOf(t)!!, today).toInt(), today)
        }
        val seen = Bookmarks.overdue(links, today).map { l ->
            Card("", Kind.LINK, l.title, l.raw, l.file, l.index, ChronoUnit.DAYS.between(l.due!!, today).toInt(), l.site, l.url)
        }
        val noDay = open.filter { it.parent == null && it.bucket(today) == DateBucket.NO_DATE && !Focus.isFutureWork(it) }
            .sortedWith(compareBy<Task> { it.priority.ordinal }.thenBy { it.created?.toString() ?: "" }).map { card(it, 0, today) }
        val undated = noDay.take(MAX_UNDATED)
        val links = seen.take(maxOf(MAX_CARDS - late.size - undated.size, KEEP_LINKS))
        val dated = late.take(MAX_CARDS - links.size - minOf(undated.size, KEEP_UNDATED))
        val cards = (dated + links + undated).take(MAX_CARDS).mapIndexed { i, c -> c.copy(id = "c$i") }
        val week = (1..WEEK_DAYS).map { today.plusDays(it.toLong()) }.map { d ->
            Day(d.toEpochDays(), off(d), tasks.count { it.isOpen && (it.due ?: it.scheduled) == d })
        }
        return Deck(id, at, today.toEpochDays(), cards, week, rings = rings, test = test, pile = late.size + seen.size + noDay.size)
    }

    private fun card(t: Task, late: Int, today: LocalDate) =
        Card("", Kind.TASK, t.title, t.raw, t.fileUri, t.lineIndex, late, repeats = t.recurrence != null && TaskLine.advanceRecurring(t.raw, today, pastToday = true) != null)

    /** The line of [card] once [said] is written; null when nothing is to be written or the line cannot be read. */
    fun newLine(card: Card, said: Said, today: LocalDate): String? {
        if (said.answer == Answer.SKIP) return null
        val day = said.day?.let { LocalDate.fromEpochDays(it) }
        if (card.kind == Kind.LINK) return Bookmarks.parse(card.raw, card.file, card.index)?.let { Bookmarks.marked(it, due = day).raw }
        val task = TaskLine.parse(card.raw) ?: return null
        if (day == null) {
            return if (card.repeats) TaskLine.advanceRecurring(card.raw, today, pastToday = true)
            else TaskLine.setStatus(card.raw, Status.CANCELLED, today).trimEnd() + " ❌ " + today
        }
        // The date it has is the one that moves, so a reminder hung on it moves along.
        return TaskLine.setDate(card.raw, if (task.due == null && task.scheduled != null) TaskLine.DateField.SCHEDULED else TaskLine.DateField.DUE, day)
    }

    /**
     * What the watch sent for the deck [id] of the day [today]: its answers, the [cards] they are about, and the card to open
     * on the phone ([start], the end screen's "เริ่มงานแรก").
     */
    @Serializable
    data class Taps(val id: String, val today: Int, val said: List<Said> = emptyList(), val cards: List<Card> = emptyList(), val start: String? = null, val test: Boolean = false)

    fun tapsOf(deck: Deck, start: String? = null): Taps =
        Taps(deck.id, deck.today, deck.said, deck.cards.filter { deck.answerOf(it) != null || it.id == start }, start, deck.test)

    /** What the watch shows once the phone sent [fromPhone] while it held [mine]: the same deck keeps what was tapped here and not heard there yet. */
    fun onWatch(mine: Deck?, fromPhone: Deck): Deck = if (mine?.id != fromPhone.id) fromPhone else mine.said.fold(fromPhone) { d, s -> d.hear(s) }

    private val json = Json { ignoreUnknownKeys = true }
    fun render(deck: Deck): String = json.encodeToString(deck)
    fun parse(text: String?): Deck? = text?.let { runCatching { json.decodeFromString<Deck>(it) }.getOrNull() }
    fun renderTaps(taps: Taps): String = json.encodeToString(taps)
    fun parseTaps(text: String?): Taps? = text?.let { runCatching { json.decodeFromString<Taps>(it) }.getOrNull() }

    fun lateLine(card: Card): String = when {
        card.late > 0 -> tr("เลย ${card.late} วัน", if (card.late == 1) "1 day late" else "${card.late} days late")
        else -> tr("ไม่มีวัน", "No day")
    }

    /** "ลิงก์ เลย 1 วัน", for the watch, which has no room for the site. */
    fun shortLine(card: Card): String = if (card.kind == Kind.LINK) tr("ลิงก์ ", "Link, ") + lateLine(card) else lateLine(card)
    fun nowLabel(card: Card): String = if (card.kind == Kind.LINK) tr("เปิดดู", "Open it") else tr("ทำตอนนี้", "Do it now")
    fun todayLabel(): String = tr("วันนี้", "Today")
    fun weekLabel(): String = tr("สัปดาห์นี้", "This week")
    fun dropLabel(card: Card): String = if (card.repeats) tr("ข้ามรอบนี้", "Skip this one") else tr("ไม่ทำแล้ว", "Not doing it")
    fun enoughLabel(): String = tr("พอแค่นี้", "Enough")
    fun pileLine(deck: Deck): String = if (deck.pile > deck.cards.size) tr("งานยังค้าง ${deck.pile} อย่าง วันนี้ถามแค่ ${deck.cards.size}", "${deck.pile} things waiting, just ${deck.cards.size} today")
    else tr("งานยังค้าง ${deck.cards.size} อย่าง ตอบทีละใบ", "${deck.cards.size} things waiting, one card at a time")
    fun startLabel(first: Card?): String = if (first?.kind == Kind.LINK) tr("เปิดลิงก์แรก", "Open the first link") else tr("เริ่มงานแรก", "Start the first")
}
