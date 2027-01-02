package app.omnitask.model

import app.omnitask.data.TaskLine
import app.omnitask.model.NagDeck.Answer
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NagDeckTest {
    private val today = LocalDate(2027, 1, 2)
    private fun t(raw: String, i: Int = 0) = TaskLine.parse(raw)!!.copy(fileUri = "f", lineIndex = i)
    private val lines = listOf(
        "- [ ] ไม่มีวัน #work", "- [ ] เลยสองวัน ⏳ 2026-12-31", "- [ ] เลยหกวัน 📅 2026-12-27", "- [ ] วันนี้ 📅 2027-01-02",
        "- [ ] พรุ่งนี้ 📅 2027-01-03", "- [/] กำลังทำ 📅 2026-12-20", "- [/] รอเขา #รอ/พี่เอ", "- [ ] อนาคต #อนาคต", "- [x] เสร็จ 📅 2026-12-27", "- [ ] สักวัน #สักวัน",
    )
    private val links = Bookmarks.links("- ลิงก์ | x.com | - | 2026-12-01 | https://x.com/a | 📅 2027-01-01\n- ดูแล้ว | x | - | 2026-12-01 | https://b | 📅 2027-01-01 | ✅ 2027-01-01", "b.md")
    private fun deck(tasks: List<String> = lines, off: (LocalDate) -> Boolean = { false }) =
        NagDeck.build("d", 1, today, tasks.mapIndexed { i, l -> t(l, i) }, links, rings = true, off = off)
    private fun line(d: NagDeck.Deck, card: String) = NagDeck.newLine(d.cards.first { it.id == card }, d.said.first { it.card == card }, today)

    @Test
    fun overdueWorkThenLinksThenUndated() {
        val d = deck()
        assertEquals(listOf("เลยหกวัน", "เลยสองวัน", "ลิงก์", "ไม่มีวัน"), d.cards.map { it.title })
        assertEquals(listOf(6, 2, 1, 0), d.cards.map { it.late })
        assertEquals(4, d.left)
    }

    @Test
    fun aLongPileIsCut() {
        val d = deck((1..30).map { "- [ ] งาน $it 📅 2026-12-01" })
        assertEquals(NagDeck.MAX_CARDS, d.cards.size)
        assertEquals(NagDeck.MAX_UNDATED + 1, deck((1..30).map { "- [ ] งาน $it" }).cards.size)
    }

    @Test
    fun answersRewriteTheDateTheLineHas() {
        val d = deck().say("c0", Answer.TODAY).say("c1", Answer.TODAY).say("c2", Answer.DROP).say("c3", Answer.DROP)
        assertEquals("- [ ] เลยหกวัน 📅 2027-01-02", line(d, "c0"))
        assertEquals("- [ ] เลยสองวัน ⏳ 2027-01-02", line(d, "c1"))
        assertEquals("- ลิงก์ | x.com | - | 2026-12-01 | https://x.com/a", line(d, "c2"))
        assertEquals("- [-] ไม่มีวัน #work ❌ 2027-01-02", line(d, "c3"))
        assertTrue(d.over)
        assertFalse(t(line(d, "c3")!!).isOpen)
    }

    @Test
    fun aRepeatingTaskSkipsToItsNextRoundInsteadOfEnding() {
        val d = deck(listOf("- [ ] จ่ายบัตร 🔁 every month 📅 2026-12-27")).say("c0", Answer.DROP)
        assertEquals("- [ ] จ่ายบัตร 🔁 every month 📅 2027-01-27", line(d, "c0"))
    }

    @Test
    fun thisWeekPrefersADayOffAndSpreadsOut() {
        val sunday = LocalDate(2027, 1, 3)
        var d = deck(off = { it == sunday })
        d = d.say("c0", Answer.WEEK).say("c1", Answer.WEEK).say("c2", Answer.WEEK)
        // Sunday already holds "พรุ่งนี้": a day off still takes two more, then the nearest working day.
        assertEquals(listOf(sunday, sunday, LocalDate(2027, 1, 4)), d.said.map { LocalDate.fromEpochDays(it.day!!) })
    }

    @Test
    fun startingOrStoppingEndsTheDeckAndOnlyARealAnswerCounts() {
        assertTrue(deck().say("c0", Answer.NOW).over)
        assertTrue(deck().copy(stopped = true).let { it.over && it.answered })
        val skipped = deck().cards.fold(deck()) { d, c -> d.say(c.id, Answer.SKIP) }
        assertTrue(skipped.over)
        assertFalse(skipped.answered)
        assertNull(line(skipped, "c0"))
    }

    @Test
    fun phoneAndWatchAgree() {
        val kept = NagKept(deck()).say("d", "c0", Answer.TODAY, day, 1)
        val phone = kept.deck!!
        val taps = NagDeck.parseTaps(NagDeck.renderTaps(NagDeck.tapsOf(deck().say("c0", Answer.SKIP).say("c1", Answer.TODAY))))!!
        val both = kept.fromWatch(taps, 2)
        assertEquals(listOf(Answer.TODAY, Answer.TODAY), both.deck!!.said.map { it.answer })
        assertEquals(listOf("c0", "c1"), both.outbox.map { it.card.id })
        assertEquals(both, both.fromWatch(taps, 3))
        // A card put off on the watch can still be answered on the phone, and then that holds on both.
        val mine = deck().say("c0", Answer.SKIP)
        assertEquals(Answer.TODAY, NagDeck.onWatch(mine, NagDeck.parse(NagDeck.render(phone))!!).said.single().answer)
    }

    @Test
    fun anAnswerCanBeTakenBack() {
        val d = deck().say("c0", Answer.DROP)
        assertEquals("c0", d.unsay("c0").current?.id)
    }

    private val day = today.toEpochDays()

    @Test
    fun notDoingItWaitsSoItCanBeTakenBack() {
        val k = NagKept(deck()).say("d", "c0", Answer.DROP, day, 1)
        assertEquals("c0", k.held?.card?.id)
        assertEquals(0, k.ready(2).size)
        assertEquals(1, k.ready(NagKept.HOLD_MS + 2).size)
        // Nothing of it is left but that it was taken back.
        assertEquals(NagKept(deck().copy(undone = listOf("c0"))), k.undo())
        // The next answer, closing the screen and "พอแค่นี้" let it go.
        assertEquals(2, k.say("d", "c1", Answer.TODAY, day, 2).ready(2).size)
        assertEquals(1, k.released().ready(2).size)
        assertEquals(1, k.stop("d").ready(2).size)
        assertEquals(k, NagKept.parse(NagKept.render(k)))
        assertNull(NagKept.parse("{broken"))
    }

    @Test
    fun aTryWritesNothingAndMarksNoDay() {
        val k = NagKept(deck().copy(test = true)).say("d", "c0", Answer.DROP, day, 1).stop("d")
        assertEquals(emptyList(), k.outbox)
        assertNull(k.answered)
        assertEquals(emptyList(), NagKept().fromWatch(NagDeck.tapsOf(deck().copy(test = true).say("c0", Answer.TODAY)), 1).outbox)
    }

    @Test
    fun aDeckOfYesterdayTakesNoAnswer() {
        val k = NagKept(deck())
        assertEquals(k, k.say("d", "c0", Answer.TODAY, day + 1, 1))
        assertEquals(k, k.say("other", "c0", Answer.TODAY, day, 1))
    }

    @Test
    fun answersForAnOlderDeckAreStillWritten() {
        val taps = NagDeck.tapsOf(deck().say("c0", Answer.TODAY).say("c1", Answer.SKIP))
        val k = NagKept(deck().copy(id = "new"), answered = null).fromWatch(taps, 5)
        assertEquals(listOf("c0"), k.outbox.map { it.card.id })
        assertEquals(k, k.fromWatch(taps, 6))
        assertEquals(day, k.answered)
    }

    private fun three() = NagDeck.Deck("d", 0, 20000, (0..2).map { NagDeck.Card("c$it", NagDeck.Kind.TASK, "t$it", "- [ ] t$it 📅 2020-01-01", "n", it, 1) }, rings = true)

    /** A "ไม่ทำแล้ว" taken back on the phone does not come back from the watch, and a new one given there counts. */
    @Test
    fun anAnswerTakenBackStaysBackOnTheWatchToo() {
        var phone = NagKept(three()).say("d", "c0", NagDeck.Answer.DROP, 20000, 1)
        val old = NagDeck.onWatch(three(), phone.deck!!)
        phone = phone.undo()
        // The watch's other answer crossed the undo on the way.
        val crossed = phone.fromWatch(NagDeck.tapsOf(old.say("c1", NagDeck.Answer.TODAY)), 5)
        assertEquals(listOf("c1"), crossed.outbox.map { it.card.id })
        val watch = NagDeck.onWatch(old, phone.deck!!)
        assertEquals("c0", watch.current?.id)
        val again = phone.fromWatch(NagDeck.tapsOf(watch.say("c0", NagDeck.Answer.TODAY)), 6)
        assertEquals(listOf(NagDeck.Answer.TODAY), again.outbox.map { it.said.answer })
    }

    @Test
    fun answersGivenOnTheWatchBeforeThePhoneStoppedStillCount() {
        val taps = NagDeck.tapsOf(three().say("c0", NagDeck.Answer.TODAY))
        val phone = NagKept(three()).stop("d").fromWatch(taps, 5)
        assertEquals(1, phone.outbox.size)
        assertEquals(phone, phone.fromWatch(taps, 6))
    }

    @Test
    fun aBigPileKeepsPlacesForEveryKindAndSaysHowBigItIs() {
        val tasks = (1..20).map { t("- [ ] late $it 📅 2026-12-01", it) } + (21..28).map { t("- [ ] none $it #รอ/พี่เอ", it) }
        val d = NagDeck.build("d", 0, today, tasks, emptyList(), rings = false) { true }
        assertEquals(10, d.cards.size)
        assertEquals(2, d.cards.count { it.late == 0 })
        assertEquals(28, d.pile)
        assertEquals(27, d.more)
    }
}
