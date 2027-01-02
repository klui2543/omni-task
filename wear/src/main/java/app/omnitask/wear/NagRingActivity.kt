package app.omnitask.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.omnitask.model.NagDeck
import app.omnitask.model.tr
import kotlinx.coroutines.delay

/**
 * The deck of unfinished work on the watch (owner's "Ok" to the mock, 2027-01-02): a card with "ทำตอนนี้", "วันนี้" and
 * "ไว้ก่อน", then what is left for today. An answer on the phone moves it on here. A swipe closes it, and the phone asks
 * again at its next time.
 */
class NagRingActivity : ComponentActivity() {

    /** Something was sent to the phone to open; the screen says so for a moment. */
    private var sent by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PunchBell.words()
        NagBell.load(this)
        setContent {
            val kept by NagBell.deck.collectAsState()
            val deck = kept
            val card = deck?.current
            val today = deck?.cardsSaid(NagDeck.Answer.TODAY).orEmpty().map { it.first }
            when {
                sent -> Sent()
                deck != null && card != null -> Question(deck, card)
                deck != null && !deck.stopped && deck.said.none { it.answer == NagDeck.Answer.NOW } && today.isNotEmpty() -> End(today)
                else -> LaunchedEffect(Unit) { finish() }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        NagBell.clear(this)
        // Left open since yesterday: its "today" is over.
        if (NagBell.load(this)?.let(NagBell::isToday) != true) finish()
    }

    @Composable
    private fun Question(deck: NagDeck.Deck, card: NagDeck.Card) = Screen {
        Label(tr("${deck.number} จาก ${deck.cards.size}", "${deck.number} of ${deck.cards.size}"), W.muted, 11)
        Label(card.title, W.text, 16, FontWeight.SemiBold, maxLines = 2)
        Label(NagDeck.shortLine(card), if (card.late > 0) W.red else W.muted, 12)
        Pad(if (card.kind == NagDeck.Kind.LINK) tr("เปิดบนมือถือ", "Open on the phone") else NagDeck.nowLabel(card), W.blue, Ink, 136) {
            sent = true
            NagBell.say(this, card, NagDeck.Answer.NOW)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pad(NagDeck.todayLabel(), W.raised, W.text, 72) { NagBell.say(this@NagRingActivity, card, NagDeck.Answer.TODAY) }
            Pad(tr("ไว้ก่อน", "Later"), W.raised, W.text, 72) { NagBell.say(this@NagRingActivity, card, NagDeck.Answer.SKIP) }
        }
    }

    @Composable
    private fun End(today: List<NagDeck.Card>) = Screen {
        Label(tr("วันนี้ ${today.size} งาน", if (today.size == 1) "1 for today" else "${today.size} for today"), W.text, 17, FontWeight.SemiBold)
        today.take(3).forEach { Label(it.title, W.text, 13, maxLines = 1) }
        Pad(NagDeck.startLabel(today.first()), W.blue, Ink, 136) {
            sent = true
            NagBell.start(this, today.first())
        }
    }

    @Composable
    private fun Sent() {
        Screen { Label(tr("แตะเปิดต่อที่มือถือ", "Tap it on the phone"), W.text, 16, FontWeight.Medium) }
        LaunchedEffect(Unit) {
            delay(2_000)
            finish()
        }
    }

    /** Scrolls on a small watch, where the title takes two lines and the buttons still have to be reached. */
    @Composable
    private fun Screen(content: @Composable () -> Unit) {
        Column(
            Modifier.fillMaxSize().background(Color.Black).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { content() }
    }

    @Composable
    private fun Pad(text: String, background: Color, ink: Color, width: Int, onClick: () -> Unit) {
        Box(
            Modifier.width(width.dp).clip(RoundedCornerShape(50)).background(background).clickable(onClick = onClick).padding(vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) { Label(text, ink, 13, FontWeight.Medium) }
    }

    private companion object {
        val Ink = Color(0xFF0E1118)
    }
}
