package app.omnitask

import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.omnitask.model.Appearance
import app.omnitask.model.Lang
import app.omnitask.model.NagDeck
import app.omnitask.model.NagKept
import app.omnitask.model.Planner
import app.omnitask.model.load
import app.omnitask.model.tr
import app.omnitask.notify.NagAlarm
import app.omnitask.notify.NagStore
import app.omnitask.time.*
import app.omnitask.ui.C
import app.omnitask.ui.GhostButton
import app.omnitask.ui.OmniTheme
import app.omnitask.ui.Palettes
import app.omnitask.ui.Pill
import app.omnitask.ui.PrimaryButton
import app.omnitask.ui.TS
import kotlinx.coroutines.delay
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

/**
 * The deck of unfinished work, one card at a time (owner's pick ค in the app's own look, and "Ok" to the mock, 2027-01-02):
 * over the lock screen when it comes up by itself, or from its banner. Every answer shows the next card, and the last one
 * the short list for today. What is shown is what [NagStore] keeps, so a fold, or an answer on the watch, carries on here.
 * Leaving without an answer keeps the day's later reminders.
 */
class NagActivity : ComponentActivity() {

    private var locked by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Lang.load(this)
        Appearance.load(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        val bars = if (Palettes.current.dark) SystemBarStyle.dark(AndroidColor.TRANSPARENT) else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        if (opened(intent)) return
        setContent {
            val version by NagStore.changed.collectAsState()
            val kept = remember(version) { NagStore.kept(this) }
            val deck = kept.deck
            OmniTheme {
                Box(Modifier.fillMaxSize().background(C.bg).systemBarsPadding(), contentAlignment = Alignment.TopCenter) {
                    // The unfolded screen keeps the card the width of a phone.
                    Column(Modifier.widthIn(max = 520.dp).fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        when {
                            deck == null -> LaunchedEffect(Unit) { finish() }
                            // "ทำตอนนี้" or "พอแค่นี้", on the watch too: there is nothing left to show.
                            deck.stopped || deck.said.any { it.answer == NagDeck.Answer.NOW } -> LaunchedEffect(Unit) { finish() }
                            deck.current == null -> End(deck, kept)
                            else -> Question(deck, deck.current!!, kept)
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        opened(intent)
    }

    override fun onStart() {
        super.onStart()
        locked = getSystemService(KeyguardManager::class.java).isKeyguardLocked
        NagAlarm.clear(this)
        // Left open since yesterday: its "today" is over.
        if (NagStore.kept(this).deck?.today != LocalDate.now().toEpochDays()) finish()
    }

    override fun onStop() {
        super.onStop()
        // A fold makes the screen anew and goes on. Out of sight, what was answered is written, and a "ไม่ทำแล้ว" can no longer be taken back.
        if (isChangingConfigurations) return
        if (NagStore.change(this) { it.released() }.outbox.isNotEmpty()) NagAlarm.writeSoon(this)
    }

    /** "ทำตอนนี้" on the banner: answered without showing the card. True when this screen is not needed. */
    private fun opened(intent: Intent?): Boolean {
        if (intent?.getBooleanExtra(EXTRA_NOW, false) != true) return false
        // Once only, not again when the screen is made anew.
        intent.removeExtra(EXTRA_NOW)
        NagAlarm.clear(this)
        val deck = NagStore.kept(this).deck ?: return false
        val card = deck.current ?: return false
        answer(deck, card, NagDeck.Answer.NOW)
        // Locked, the card stays under the unlock screen, in case that is called off.
        return isFinishing
    }

    private fun answer(deck: NagDeck.Deck, card: NagDeck.Card, answer: NagDeck.Answer) {
        // Nothing is said until the phone is unlocked: called off, the card is still there.
        if (answer == NagDeck.Answer.NOW) unlocked { say(deck, card, answer) } else say(deck, card, answer)
    }

    private fun say(deck: NagDeck.Deck, card: NagDeck.Card, answer: NagDeck.Answer) {
        val kept = NagStore.change(this) { it.say(deck.id, card.id, answer, LocalDate.now().toEpochDays(), System.currentTimeMillis()) }
        NagAlarm.push(this)
        // The rest go together when the deck is over or the screen closes ([onStop]): each write plans and redraws everything.
        if (kept.deck?.over == true) NagAlarm.writeSoon(this)
        if (answer == NagDeck.Answer.NOW) open(kept.deck ?: deck, card)
    }

    private fun stop(deck: NagDeck.Deck) {
        NagStore.change(this) { it.stop(deck.id) }
        NagAlarm.push(this)
        NagAlarm.writeSoon(this)
        finish()
    }

    /** Opens [card]'s task or link and closes the deck. */
    private fun open(deck: NagDeck.Deck, card: NagDeck.Card) {
        try {
            startActivity(NagAlarm.openIntent(this, card, deck.answerOf(card), deck.today))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, tr("ไม่พบแอปที่เปิดลิงก์นี้ได้", "No app can open this link"), Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    /** Does [go], over the lock screen once the phone is unlocked. */
    private fun unlocked(go: () -> Unit) {
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (!keyguard.isKeyguardLocked) return go()
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = go()
            override fun onDismissError() = Toast.makeText(this@NagActivity, tr("ปลดล็อกเครื่องก่อน แล้วกดอีกครั้ง", "Unlock the phone first, then tap again"), Toast.LENGTH_SHORT).show()
        })
    }

    @Composable
    private fun ColumnScope.Question(deck: NagDeck.Deck, card: NagDeck.Card, kept: NagKept) {
        val place = tr("ใบที่ ${deck.number} จาก ${deck.cards.size}", "Card ${deck.number} of ${deck.cards.size}")
        if (locked) Clock(if (deck.said.isEmpty()) NagDeck.pileLine(deck) else place)
        else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("งานที่ยังค้าง", "Unfinished work"), color = C.text, fontSize = TS.stat, fontWeight = FontWeight.SemiBold)
                Text(place, color = C.muted, fontSize = TS.body)
            }
            GhostButton(NagDeck.enoughLabel(), { stop(deck) })
        }
        if (deck.test) Text(tr("ลองเตือน ไม่มีอะไรถูกบันทึก", "A try, nothing is saved"), color = C.accentText, fontSize = TS.caption)
        DeckCard(card, deck.left, Modifier.weight(1f))
        PrimaryButton(NagDeck.nowLabel(card), { answer(deck, card, NagDeck.Answer.NOW) }, Modifier.fillMaxWidth().height(52.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton(NagDeck.todayLabel(), { answer(deck, card, NagDeck.Answer.TODAY) }, Modifier.weight(1f).height(48.dp))
            GhostButton(NagDeck.weekLabel(), { answer(deck, card, NagDeck.Answer.WEEK) }, Modifier.weight(1f).height(48.dp))
            GhostButton(NagDeck.dropLabel(card), { answer(deck, card, NagDeck.Answer.DROP) }, Modifier.weight(1f).height(48.dp))
        }
        if (locked) GhostButton(NagDeck.enoughLabel(), { stop(deck) }, Modifier.fillMaxWidth())
        Below(kept)
    }

    /** The clock of the lock screen this covers. */
    @Composable
    private fun Clock(line: String) {
        var now by remember { mutableStateOf(LocalDateTime.now()) }
        LaunchedEffect(Unit) {
            while (true) {
                now = LocalDateTime.now()
                delay(1000)
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(hhmm(now.hour, now.minute), color = C.text, fontSize = 50.sp, lineHeight = 58.sp, fontWeight = FontWeight.Light)
            Text(line, color = C.muted, fontSize = TS.body)
        }
    }

    /** The card, with the edges of up to two more under it. */
    @Composable
    private fun DeckCard(card: NagDeck.Card, left: Int, modifier: Modifier) {
        Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(
                Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(C.radius)).background(C.card).border(1.dp, C.cardBorder, RoundedCornerShape(C.radius))
                    .verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
            ) {
                Box(Modifier.size(28.dp).border(2.dp, if (card.late > 0) C.red else C.faint, CircleShape))
                Text(card.title, color = C.text, fontSize = 26.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold)
                if (card.sub.isNotEmpty()) Text(card.sub, color = C.muted, fontSize = TS.body)
                Pill(NagDeck.lateLine(card), if (card.late > 0) C.redSoft else Color.Transparent, if (card.late > 0) C.red else C.muted)
            }
            val edge = RoundedCornerShape(bottomStart = C.radius, bottomEnd = C.radius)
            repeat((left - 1).coerceIn(0, 2)) { i ->
                Box(Modifier.fillMaxWidth(if (i == 0) 0.92f else 0.84f).height(10.dp).clip(edge).background(C.card).border(1.dp, C.cardBorder, edge))
            }
        }
    }

    /** "ไม่ทำแล้ว" can be taken back until the next answer; and answers that could not be written yet say so. */
    @Composable
    private fun Below(kept: NagKept) {
        kept.held?.let { h ->
            Text(
                tr("ย้อน: ${h.card.title}", "Undo: ${h.card.title}"),
                Modifier.fillMaxWidth().clip(RoundedCornerShape(C.radius)).clickable {
                    NagStore.change(this) { it.undo() }
                    NagAlarm.push(this)
                }.padding(vertical = 8.dp),
                color = C.accentText, fontSize = TS.body, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (kept.failed) Text(
            tr("ยังเขียนลงโน้ตไม่ได้ จะลองใหม่เอง", "Not written to the notes yet, it will try again"),
            Modifier.fillMaxWidth(), color = C.amber, fontSize = TS.caption, textAlign = TextAlign.Center,
        )
    }

    /** Every card answered: what is for today, and what got another day. */
    @Composable
    private fun ColumnScope.End(deck: NagDeck.Deck, kept: NagKept) {
        val now = deck.cardsSaid(NagDeck.Answer.TODAY)
        val week = deck.cardsSaid(NagDeck.Answer.WEEK).sortedBy { it.second.day }
        val quiet = when {
            deck.test -> tr("ลองเตือน ไม่มีอะไรถูกบันทึก", "A try, nothing is saved")
            deck.answered -> tr("ไม่ทวงซ้ำวันนี้", "No more reminders today")
            else -> tr("ไว้รอบหน้าค่อยเตือนใหม่", "It comes up again next time")
        }
        // Only when it is true of every other card.
        val rest = week.isNotEmpty() && deck.pile == now.size + week.size
        Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Text(
                if (now.isEmpty()) tr("ตอบครบแล้ว", "All answered") else tr("วันนี้ทำ ${now.size} งานพอ", "Just ${now.size} for today"),
                color = C.text, fontSize = 23.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold,
            )
            Text(if (rest && !deck.test) tr("ที่เหลือจัดวันให้แล้ว ", "The rest have a day now. ") + quiet else quiet, color = C.muted, fontSize = TS.body)
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            now.forEachIndexed { i, (card, _) -> EndRow(card, NagDeck.todayLabel(), first = i == 0) }
            if (week.isNotEmpty()) Text("${NagDeck.weekLabel()} ${week.size}", Modifier.padding(top = 10.dp), color = C.muted, fontSize = TS.body, fontWeight = FontWeight.Medium)
            week.forEach { (card, said) -> EndRow(card, said.day?.let { Planner.SHORT_DAYS[LocalDate.fromEpochDays(it).dayOfWeek.ordinal] }.orEmpty(), first = false) }
        }
        now.firstOrNull()?.let { (card, _) -> PrimaryButton(NagDeck.startLabel(card), { unlocked { open(deck, card) } }, Modifier.fillMaxWidth().height(52.dp)) }
        GhostButton(tr("ปิด", "Close"), { finish() }, Modifier.fillMaxWidth())
        Below(kept)
    }

    @Composable
    private fun EndRow(card: NagDeck.Card, day: String, first: Boolean) {
        val ink = if (first) C.red else C.faint
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(C.radius)).background(C.raised).padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(3.dp).height(24.dp).clip(RoundedCornerShape(2.dp)).background(ink))
            Box(Modifier.size(18.dp).border(2.dp, ink, CircleShape))
            Text(card.title, Modifier.weight(1f), color = C.text, fontSize = TS.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(day, color = C.muted, fontSize = TS.caption)
        }
    }

    companion object {
        private const val EXTRA_NOW = "now"

        /** The deck on the screen; with [now] its first card is started at once, as on the banner. */
        fun intent(context: Context, now: Boolean): Intent =
            Intent(context, NagActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(EXTRA_NOW, now)
    }
}
