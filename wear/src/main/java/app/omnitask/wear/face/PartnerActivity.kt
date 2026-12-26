package app.omnitask.wear.face

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.omnitask.model.Countdown
import app.omnitask.model.WatchAgenda
import app.omnitask.model.WatchFree
import app.omnitask.model.tr
import app.omnitask.wear.Label
import app.omnitask.wear.W
import java.time.Instant
import java.time.ZoneId
import kotlinx.datetime.LocalDate

/**
 * The partner's day behind the line that was tapped on the dial: what their calendar has, and whether an all-day entry
 * takes the day where its name does not say (owner, 2026-12-26: "at pink line I still need to be able to see her events").
 * An answer is changed on the phone.
 */
class PartnerActivity : AgendaScreen() {
    private var day by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        day = intent.getIntExtra(DAY, 0)
        super.onCreate(savedInstanceState)
    }

    /** Another day's line tapped while this screen was left open by the watch's home button. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        day = intent.getIntExtra(DAY, 0)
    }

    @Composable
    override fun Screen(view: WatchAgenda.View) = Show()

    @Composable
    override fun Without() = Show()

    @Composable
    private fun Show() {
        val change by DialStore.changes.collectAsState()
        val known = remember(change, day) { DialStore.partner(this, day) }
        // Read here, so that "today" goes on with the clock.
        val today = remember(minute) { java.time.LocalDate.now().toEpochDay().toInt() }
        key(day) { PartnerDay(day, today, known?.takeIf { it.partnerKnown }?.entries) { title, busy -> DialStore.answer(this, title, busy) } }
    }

    companion object {
        private const val DAY = "day"

        fun of(context: Context, day: Long): Intent = Intent(context, PartnerActivity::class.java).putExtra(DAY, day.toInt())
    }
}

/** [entries]: null while the phone does not say, as its calendar could not be read. */
@Composable
internal fun PartnerDay(day: Int, today: Int, entries: List<WatchFree.Entry>?, onAnswer: (String, Boolean) -> Unit) {
    val zone = ZoneId.systemDefault()
    fun spot(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).let { WatchAgenda.Spot(it.toLocalDate().toEpochDay().toInt(), it.hour * 60 + it.minute) }
    Scrolling(Modifier.padding(start = 17.dp, end = 17.dp, top = 26.dp, bottom = 55.dp)) {
        val name = when (day) {
            today -> WatchAgenda.Group.TODAY.label
            today + 1 -> WatchAgenda.Group.TOMORROW.label
            else -> Countdown.day(LocalDate.fromEpochDays(day))
        }
        Label(tr("แฟน $name", "Partner, $name"), size = 14, weight = FontWeight.SemiBold)
        val (asks, rest) = entries.orEmpty().partition { it.ask }
        asks.forEach { e ->
            key(e.title) {
                Label(tr("ทั้งวัน", "All day"), W.muted, 11, modifier = Modifier.padding(top = 4.dp))
                Label(e.title, size = 16, weight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 14.dp))
                Label(tr("แฟนไม่ว่างใช่ไหม", "Is your partner busy?"), W.muted, 11)
                PillButton(tr("ใช่ ไม่ว่าง", "Yes, busy"), { onAnswer(e.title, true) }, Modifier.padding(horizontal = 14.dp).fillMaxWidth(), Pink, Color(0xFF2A0D18))
                PillButton(tr("ไม่ใช่ ยังว่าง", "No, free"), { onAnswer(e.title, false) }, Modifier.padding(horizontal = 14.dp).fillMaxWidth(), Color(0xFF2A2A30))
            }
        }
        if (rest.isNotEmpty()) Head(tr("นัดของแฟน", "Partner's events"), W.muted)
        rest.forEach { e ->
            val takes = if (e.shift) tr("ไม่ว่างช่วงเวลางาน", "busy in working hours") else when (e.takes) { true -> tr("ไม่ว่าง", "busy"); false -> tr("ยังว่าง", "free"); null -> null }
            EntryRow(e.title, listOfNotNull(WatchFree.time(e, day, ::spot), takes.takeIf { e.allDay }).joinToString(" "), e.place)
        }
        val nothing = if (entries == null) tr("รอข้อมูลจากมือถือ", "Waiting for the phone") else tr("ไม่มีนัดในปฏิทินของแฟน", "Nothing in your partner's calendar")
        if (entries.isNullOrEmpty()) Label(nothing, W.muted, 13, modifier = Modifier.padding(top = 24.dp))
    }
}

/** Only to read: these are not among the events the watch has the details of. */
@Composable
private fun EntryRow(title: String, time: String, place: String) = Row(
    Modifier.padding(bottom = 4.dp).fillMaxWidth().clip(RoundedCornerShape(17.dp)).background(Raised).heightIn(min = 48.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Box(Modifier.width(44.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(5.dp, 26.dp).clip(RoundedCornerShape(50)).background(Pink)) }
    Column(Modifier.weight(1f).padding(top = 6.dp, bottom = 6.dp, end = 10.dp)) {
        BasicText(title, style = TextStyle(color = W.text, fontSize = 14.sp))
        BasicText(time, style = TextStyle(color = W.muted, fontSize = 11.sp))
        if (place.isNotEmpty()) BasicText(place, style = TextStyle(color = W.muted, fontSize = 11.sp))
    }
}

private val Pink = Color(0xFFE29BB0)
