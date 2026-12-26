package app.omnitask.wear.face

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.omnitask.model.WatchAgenda
import java.time.LocalDateTime

/**
 * What was tapped on the dial: its countdown over the whole screen, which a tap leaves (owner, 2026-12-24: "แตะเพื่อกลับ"), and below it all that is written on it on the phone
 * (owner, 2026-12-26: "why not read details when touch the event?", and the pick of the countdown first).
 */
class EventActivity : AgendaScreen() {
    private var event by mutableStateOf<Event?>(null)

    /** The name the agenda has for it, and how it was last seen there, as in [ItemActivity]. */
    private var id by mutableStateOf<String?>(null)
    private var last by mutableStateOf<WatchAgenda.Row?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        event = read(intent) ?: return run { super.onCreate(savedInstanceState); finish() }
        super.onCreate(savedInstanceState)
    }

    /** Another one tapped while this screen was left open by the watch's home button. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        id = null
        last = null
        event = read(intent)
    }

    @Composable
    override fun Screen(view: WatchAgenda.View) {
        val e = event ?: return
        val row = remember(view, e, id) { id.let { if (it == null) view.match(e.title, e.start, e.task) else view.find(it) } }
        SideEffect { if (row != null) { last = row; id = row.item.id } }
        Show(e, row ?: last, gone = row == null && last != null)
    }

    @Composable
    override fun Without() { event?.let { Show(it, null, gone = false) } }

    @Composable
    private fun Show(e: Event, row: WatchAgenda.Row?, gone: Boolean) = key(e) {
        // Read here, so that the countdown goes on with the clock.
        val now = remember(minute) { DialBook.minuteOf(LocalDateTime.now()) }
        EventDetails(e, DialStore.book(this)?.beside(e, 1), now, DialStore.mono(this), row, gone, onBack = ::finish, onHeld = ::held) {
            startActivity(Intent(this, TodoActivity::class.java)); finish()
        }
    }

    companion object {
        fun of(context: Context, e: Event): Intent = Intent(context, EventActivity::class.java)
            .putExtra("title", e.title).putExtra("start", e.start).putExtra("end", e.end).putExtra("color", e.color).putExtra("task", e.task).putExtra("place", e.place)

        private fun read(i: Intent): Event? = i.getStringExtra("title")?.let {
            Event(it, i.getLongExtra("start", 0), i.getLongExtra("end", 0), i.getIntExtra("color", Dial.TASK), i.getBooleanExtra("task", false), i.getStringExtra("place").orEmpty())
        }
    }
}

@Composable
internal fun EventDetails(e: Event, after: Event?, now: Long, mono: Boolean, row: WatchAgenda.Row?, gone: Boolean, onBack: () -> Unit, onHeld: (WatchAgenda.Row) -> Unit, onList: () -> Unit) {
    // An event with nothing written on it is all said by the countdown.
    val more = row != null && (row.item.task || gone || row.item.lines.isNotEmpty())
    val status = Detail.status(e, now)
    val said = listOf(e.title, Detail.times(e), e.place, "${status.words} ${status.time}").filter(String::isNotEmpty).joinToString(", ")
    Scrolling(Modifier) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f).clickable(remember { MutableInteractionSource() }, indication = null, onClick = onBack).semantics { contentDescription = said }) {
            scale(size.width / Dial.SIZE, Offset.Zero) { drawIntoCanvas { Detail.draw(it.nativeCanvas, e, after, now, mono, more) } }
        }
        if (more) Column(Modifier.padding(start = 23.dp, end = 23.dp, bottom = 55.dp), horizontalAlignment = Alignment.CenterHorizontally) { ItemBody(row, gone, onHeld, onList) }
    }
}
