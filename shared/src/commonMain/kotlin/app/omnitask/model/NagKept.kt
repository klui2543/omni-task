package app.omnitask.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * What the phone keeps of the deck ([NagDeck]): the one that came up last, the answers still to be written in the notes
 * ([outbox]), the day it was last answered (days since 1970, nothing more comes that day) and the last time it rang
 * ([last], the time it was planned for). An answer stays in [outbox] until its note took it, so notes that cannot be read
 * now are written later. [failed]: the last try to write did not go through.
 */
@Serializable
data class NagKept(
    val deck: NagDeck.Deck? = null, val outbox: List<Todo> = emptyList(), val answered: Int? = null, val last: String? = null, val failed: Boolean = false,
) {
    /**
     * An answer to write, given on the day [made] at [at] (epoch millis). [hold]: "ไม่ทำแล้ว" waits for the next tap, or the
     * deck to close, so it can be taken back before anything is written.
     */
    @Serializable
    data class Todo(val deck: String, val card: NagDeck.Card, val said: NagDeck.Said, val made: Int, val at: Long, val hold: Boolean = false)

    /** The answer that can still be taken back. */
    val held: Todo? get() = outbox.lastOrNull { it.hold && it.deck == deck?.id }

    /** What may be written at [now]. One held longer than [HOLD_MS] was left behind by a screen that is gone. */
    fun ready(now: Long): List<Todo> = outbox.filter { !it.hold || now - it.at > HOLD_MS }

    /** [card] of the deck [id] got [answer] on the day [today]. A deck of another day takes no more answers. */
    fun say(id: String, card: String, answer: NagDeck.Answer, today: Int, now: Long): NagKept {
        val d = deck?.takeIf { it.id == id && it.today == today } ?: return this
        return took(d, d.say(card, answer), card, answer, now)
    }

    /** The deck [d] became [next] by [answer] to [card]; the same answer again writes nothing. */
    private fun took(d: NagDeck.Deck, next: NagDeck.Deck, card: String, answer: NagDeck.Answer, now: Long): NagKept {
        if (next == d) return this
        val said = next.said.first { it.card == card }
        val writes = !d.test && answer != NagDeck.Answer.SKIP
        val todo = if (writes) listOf(Todo(d.id, d.cards.first { it.id == card }, said, d.today, now, hold = answer == NagDeck.Answer.DROP)) else emptyList()
        return released().copy(deck = next).run { copy(outbox = outbox + todo, answered = if (writes) d.today else answered) }
    }

    /** Takes back the "ไม่ทำแล้ว" not written yet. */
    fun undo(): NagKept {
        val h = held ?: return this
        val d = deck!!.unsay(h.card.id)
        return copy(deck = d, outbox = outbox - h, answered = if (d.answered) answered else null)
    }

    /** "พอแค่นี้". */
    fun stop(id: String): NagKept {
        val d = deck?.takeIf { it.id == id } ?: return this
        return released().copy(deck = d.copy(stopped = true), answered = if (d.test) answered else d.today)
    }

    /** The screen closed: nothing is taken back any more. */
    fun released(): NagKept = if (outbox.none { it.hold }) this else copy(outbox = outbox.map { it.copy(hold = false) })

    /**
     * What was tapped on the watch. Taps for a deck that is no longer the phone's (the watch was out of reach) are still
     * written, by the cards they bring along: a line changed since is left alone when it is written.
     */
    fun fromWatch(taps: NagDeck.Taps, now: Long): NagKept {
        if (taps.test && taps.id != deck?.id) return this
        val d = deck?.takeIf { it.id == taps.id }
        if (d != null) return taps.said.fold(this) { k, s -> k.took(k.deck!!, k.deck.hear(s), s.card, s.answer, now) }.let { k ->
            // Given on the watch, where nothing is taken back. Nothing new there leaves the phone's own "ไม่ทำแล้ว" open to be.
            if (k == this) this else k.released()
        }
        val have = outbox.map { it.deck to it.card.id }.toSet()
        val late = taps.said.filter { it.answer != NagDeck.Answer.SKIP && (taps.id to it.card) !in have }
            .mapNotNull { s -> taps.cards.firstOrNull { it.id == s.card }?.let { Todo(taps.id, it, s, taps.today, now) } }
        return if (late.isEmpty()) this else copy(outbox = outbox + late, answered = maxOf(answered ?: 0, taps.today))
    }

    companion object {
        const val HOLD_MS = 120_000L
        private val json = Json { ignoreUnknownKeys = true }
        fun render(kept: NagKept): String = json.encodeToString(kept)
        /** Null when [text] is there and cannot be read. */
        fun parse(text: String?): NagKept? = if (text == null) NagKept() else runCatching { json.decodeFromString<NagKept>(text) }.getOrNull()
    }
}
