package app.omnitask.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.omnitask.model.Bookmarks
import app.omnitask.model.tr
import app.omnitask.time.*
import kotlinx.datetime.LocalDate

/** A link's own line in its note, short enough to save thousands of; it stays the same while other links are added or ticked. */
private val Bookmarks.Link.pickId get() = "$file ${raw.hashCode()}"

/**
 * Chooses saved links, all, by folder or one by one, and hands them to Claude, to Gemini or on as Markdown with the
 * question what to watch first (owner, 2026-12-22). Links already seen are only taken by a tap on the link itself.
 * Opened inside a folder ([at]), that folder comes chosen.
 */
@Composable
fun BookmarkSendSheet(links: List<Bookmarks.Link>, at: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val folders = remember(links) { Bookmarks.byFolder(links) }
    fun fresh(of: List<Bookmarks.Link>) = of.filter { !it.isSeen }.map { it.pickId }
    // Saved as a list, so the choice survives the phone folding.
    var picked by rememberSaveable {
        mutableStateOf(ArrayList(if (at.isEmpty()) emptyList() else folders.filter { (f, _) -> f == at || f.startsWith("$at/") }.flatMap { fresh(it.second) }))
    }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    val on = picked.toSet()
    fun put(ids: Collection<String>, take: Boolean) { picked = ArrayList(if (take) on + ids else on - ids.toSet()) }
    val chosen = links.filter { it.pickId in on }
    val unseen = fresh(links)

    SheetFrame(onDismiss) {
        Text(tr("เลือกลิงก์ส่งให้ AI", "Choose links to send to an AI"), color = C.text, fontSize = TS.title, fontWeight = FontWeight.SemiBold)
        Row(Modifier.padding(top = 10.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(tr("เลือกทั้งหมด ${unseen.size}", "Select all ${unseen.size}"), unseen.isNotEmpty() && on.containsAll(unseen), { put(unseen, true) })
            Chip(tr("ล้าง", "Clear"), false, { picked = ArrayList() })
        }
        folders.forEach { (folder, all) ->
            val ids = fresh(all)
            val here = all.count { it.pickId in on }
            val full = ids.isNotEmpty() && on.containsAll(ids)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                PickBox(full, here > 0) { if (ids.isEmpty()) open = folder else put(if (full) all.map { it.pickId } else ids, !full) }
                Column(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable { open = if (open == folder) null else folder }.padding(vertical = 9.dp)) {
                    Text(folder.ifEmpty { tr("ไม่มีโฟลเดอร์", "No folder") }, color = C.text, fontSize = TS.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        tr("เลือก $here จาก ${all.size} ลิงก์", "$here of ${all.size} links chosen") + (all.size - ids.size).let { if (it > 0) tr(", ดูแล้ว $it", ", $it seen") else "" },
                        color = C.faint, fontSize = TS.caption,
                    )
                }
                Icon(if (open == folder) Ic.up else Ic.down, null, tint = C.faint, modifier = Modifier.padding(horizontal = 8.dp).size(14.dp))
            }
            if (open == folder) all.forEach { l ->
                val yes = l.pickId in on
                Row(Modifier.fillMaxWidth().padding(start = 24.dp).clip(RoundedCornerShape(10.dp)).clickable { put(listOf(l.pickId), !yes) }, verticalAlignment = Alignment.CenterVertically) {
                    PickBox(yes, yes) { put(listOf(l.pickId), !yes) }
                    Column(Modifier.weight(1f).padding(vertical = 7.dp)) {
                        Text(l.title, color = if (l.isSeen) C.muted else C.text, fontSize = TS.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(l.site + if (l.isSeen) tr(", ดูแล้ว", ", seen") else "", color = C.faint, fontSize = TS.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(C.divider))
        }

        fun say(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        Text(tr("เลือกไว้ ${chosen.size} ลิงก์", "${chosen.size} links chosen"), Modifier.padding(top = 14.dp, bottom = 8.dp), color = C.muted, fontSize = TS.caption)
        SendToAi("Bookmark ${LocalDate.now()}.md", tr("ส่งลิงก์เป็น Markdown", "Send the links as Markdown")) {
            if (chosen.isEmpty()) { say(tr("ยังไม่ได้เลือกลิงก์", "No link chosen yet")); null } else Bookmarks.forAi(chosen)
        }
    }
}

/** The four ways out of the app for a text: Claude, Gemini, a Markdown file, the clipboard. [text] is null when there is nothing to send, and says so itself. */
@Composable
internal fun SendToAi(name: String, title: String, text: () -> String?) {
    val context = LocalContext.current
    fun say(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    fun send(go: (String) -> Unit) { text()?.let(go) }
    fun file(text: String, claude: Boolean) {
        if (!shareFile(context, name, text, claude, title)) say(tr("แนบไฟล์ไม่ได้ ใช้ปุ่มคัดลอกแทนได้", "Could not attach the file: copy the text instead"))
    }
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(tr("ส่งให้ Claude", "Send to Claude"), { send { file(it, claude = true) } }, Modifier.weight(1f))
            GhostButton(tr("ส่งให้ Gemini", "Send to Gemini"), {
                send { text ->
                    // Gemini takes no shared text, so it is copied and the app opened to paste it in.
                    if (copy(context, name, text)) { say(tr("คัดลอกแล้ว วางในช่องแชตของ Gemini ได้เลย", "Copied: paste it in Gemini's chat")); openGemini(context) }
                    else say(tr("คัดลอกไม่ได้ ลองส่งเป็น Markdown แทน", "Could not copy: send it as Markdown instead"))
                }
            }, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton(tr("ไฟล์ Markdown", "Markdown file"), { send { file(it, claude = false) } }, Modifier.weight(1f))
            GhostButton(tr("คัดลอก", "Copy"), {
                send { say(if (copy(context, name, it)) tr("คัดลอกแล้ว", "Copied") else tr("คัดลอกไม่ได้ ลองส่งเป็น Markdown แทน", "Could not copy: send it as Markdown instead")) }
            }, Modifier.weight(1f))
        }
    }
}

/** A square to choose with, unlike the ring that ticks a link as seen; [some] of a folder shows a bar. */
@Composable
private fun PickBox(all: Boolean, some: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(20.dp).clip(RoundedCornerShape(6.dp)).background(if (all) C.accent else Color.Transparent).border(2.dp, if (some || all) C.accent else C.faint, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (all) Icon(Ic.check, tr("เลือกแล้ว", "Chosen"), tint = C.onAccent, modifier = Modifier.size(12.dp))
            else if (some) Box(Modifier.size(width = 10.dp, height = 2.dp).background(C.accent))
        }
    }
}

private fun copy(context: Context, name: String, text: String): Boolean = runCatching {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(name, text))
}.onFailure { android.util.Log.w("BookmarkSend", "not copied", it) }.isSuccess

/** Opens the Gemini app, or its web page when the app is not on the phone. */
private fun openGemini(context: Context) {
    val app = context.packageManager.getLaunchIntentForPackage("com.google.android.apps.bard")
    if (app == null) openLink(context, "https://gemini.google.com/app")
    else context.startActivity(app.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
