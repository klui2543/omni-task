package app.omnitask.wear.face

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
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
import app.omnitask.model.WatchAgenda
import app.omnitask.model.tr
import app.omnitask.wear.Label
import app.omnitask.wear.W

/** One task or event with all that is written on it on the phone (owner, 2026-12-26: "sync details that note on the event and task 1:1"). To read only, but for the tick. */
class ItemActivity : AgendaScreen() {
    /** As last seen: a task whose line was changed on the phone goes by another name and is not found again. */
    private var last by mutableStateOf<WatchAgenda.Row?>(null)

    private var id by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        id = intent.getStringExtra(ID)
        super.onCreate(savedInstanceState)
    }

    /** The widget opens another one while this screen was left open: the watch brings it back rather than making a new one. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        last = null
        id = intent.getStringExtra(ID)
    }

    @Composable
    override fun Screen(view: WatchAgenda.View) {
        val row = remember(view, id) { id?.let(view::find) }
        SideEffect { if (row != null) last = row }
        key(id) { ItemDetails(view, row ?: last, gone = row == null, onHeld = ::held) { startActivity(Intent(this, TodoActivity::class.java)); finish() } }
    }

    companion object {
        const val ID = "id"

        fun of(context: Context, id: String): Intent = Intent(context, ItemActivity::class.java).putExtra(ID, id)
    }
}

@Composable
internal fun ItemDetails(view: WatchAgenda.View, row: WatchAgenda.Row?, gone: Boolean, onHeld: (WatchAgenda.Row) -> Unit, onList: () -> Unit) {
    Scrolling(Modifier.padding(start = 23.dp, end = 23.dp, top = 34.dp, bottom = 55.dp)) {
        if (row != null) {
            Label(row.item.title, size = 16, weight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 10.dp))
            Label(view.full(row), Color(view.color(row)), 12, modifier = Modifier.padding(top = 2.dp, bottom = 4.dp))
        }
        ItemBody(row, gone, onHeld, onList)
    }
}

/** What is written on [row], and the button that ticks a task. [gone]: it is no longer among what the phone sent. */
@Composable
internal fun ItemBody(row: WatchAgenda.Row?, gone: Boolean, onHeld: (WatchAgenda.Row) -> Unit, onList: () -> Unit) {
    if (gone) Gone(onList)
    if (row == null) return
    row.item.lines.forEach { line ->
        if (line.label.isNotEmpty()) Head(line.label, W.muted)
        Words(line.text)
    }
    if (row.item.cut) Label(tr("ยาวกว่านี้ อ่านต่อบนมือถือ", "There is more on the phone"), W.muted, 11, modifier = Modifier.padding(top = 6.dp))
    else if (row.item.lines.isEmpty()) Label(tr("ไม่มีรายละเอียด", "No details"), W.muted, 13)
    // In place of the button too, where the finger was.
    if (gone) { if (row.item.lines.isNotEmpty()) Gone(onList); return }
    if (row.refused) Label(tr("มือถือเขียนไม่ได้ ลองอีกครั้ง", "The phone could not write it. Try again."), W.red, 11, modifier = Modifier.padding(top = 6.dp))
    if (row.item.task) Box(
        Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(50)).background(if (row.done) Raised else Blue)
            .holding(row.done, onTap = null, onHeld = { onHeld(row) }).heightIn(min = 48.dp).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Label(if (row.done) tr("เสร็จแล้ว กดค้างเอาคืน", "Done. Hold to take back") else tr("กดค้างเพื่อเสร็จ", "Hold to tick off"), size = 14) }
    if (row.waiting) Label(tr("รอส่งถึงมือถือ", "Waiting for the phone"), W.muted, 11, modifier = Modifier.padding(top = 6.dp))
}

@Composable
private fun Gone(onList: () -> Unit) {
    Label(tr("เปลี่ยนไปแล้วบนมือถือ", "It has changed on the phone"), W.red, 12, modifier = Modifier.padding(top = 6.dp))
    Box(
        Modifier.padding(vertical = 6.dp).clip(RoundedCornerShape(50)).background(Blue).clickable(onClick = onList).heightIn(min = 40.dp).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) { Label(tr("เปิดรายการล่าสุด", "Open the latest list"), size = 13) }
}

@Composable
private fun Words(text: String) =
    BasicText(text, Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), style = TextStyle(color = W.text, fontSize = 13.sp, lineHeight = 19.sp))
