package app.omnitask.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.omnitask.model.Bookmarks
import app.omnitask.model.Folders
import app.omnitask.model.ProjectNames
import app.omnitask.model.tr
import app.omnitask.time.*
import kotlinx.datetime.LocalDate

/**
 * The saved links, opened from the folder in slim mode's ball (owner, 2026-12-22): the app's own folders, stepped
 * through one level at a time as [FolderPicker] does, with the links of the folder you stand in to tick as seen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookmarksSheet(state: UiState, vm: TaskViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val links = state.bookmarks
    val folders = bookmarkFolders(state)
    val frequent = remember(state.tasks, state.pickedFolders, state.today, links) { frequentFolders(state).map { it.first } }
    // The folder you stand in, "" for the top; a new folder is one you stand in before it holds a link.
    var at by rememberSaveable { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var pasted by remember { mutableStateOf("") }
    var naming by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var editingKey by rememberSaveable { mutableStateOf<String?>(null) }
    fun go(p: String) { at = p; naming = false; query = "" }
    fun unseenText(p: String) = Bookmarks.unseen(links, p).let { tr("$it ยังไม่ดู", "$it not seen") }
    val row: @Composable (Bookmarks.Link) -> Unit = { l ->
        LinkRow(l, { vm.toggleBookmark(l) }, onDay = { pickSystemDate(context, l.due ?: state.today) { d -> vm.setBookmarkDay(l, d) } }, onNoDay = { vm.setBookmarkDay(l, null) }, onEdit = { editingKey = l.key })
    }

    // The edit page takes the list's place while it is up; closing it comes back to the list.
    if (editingKey != null && links.any { it.key == editingKey }) {
        BookmarkEditSheet(editingKey, state, vm) { editingKey = null }
        return
    }

    SheetFrame(onDismiss) {
        PickerField(query, tr("ค้นหาโฟลเดอร์หรือลิงก์", "Search folders or links")) { query = it }
        PickerField(
            pasted, tr("วางลิงก์ใหม่", "Paste a new link"), Modifier.padding(top = 8.dp), doneLabel = tr("เพิ่ม", "Add"),
            onDone = {
                // The box is emptied only once the link is written; the answer is a toast, the app's bar being behind this page.
                val typed = pasted
                val started = vm.pasteBookmark(typed, at.ifEmpty { null }) { message, saved ->
                    if (saved && pasted == typed) pasted = ""
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
                if (!started && pasted.isNotBlank()) Toast.makeText(context, tr("ไม่เจอลิงก์ในข้อความ ต้องขึ้นต้นด้วย http", "No link found: it must start with http"), Toast.LENGTH_SHORT).show()
            },
        ) { pasted = it }

        if (query.isNotBlank()) {
            val inFolders = Folders.search(folders, query)
            val hits = Bookmarks.search(links, query)
            Hint(tr("ผลค้นหา ${inFolders.size + hits.size}", "${inFolders.size + hits.size} found"))
            inFolders.forEach { p -> FolderRow(p, folderTrail(p), unseenText(p), here = false, step = true) { go(p) } }
            hits.forEach { row(it) }
            return@SheetFrame
        }
        if (at.isEmpty() && frequent.isNotEmpty()) {
            Hint(tr("ใช้บ่อย", "Used often"))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                frequent.forEach { p ->
                    val n = Bookmarks.unseen(links, p)
                    Chip(p.substringAfterLast('/') + (if (n > 0) "  $n" else ""), false, { go(p) }, dot = folderTint(p))
                }
            }
        }
        Hint(tr("ไล่เปิดทีละชั้น", "Step through"))
        FlowRow(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Crumb(tr("ทั้งหมด", "All"), at.isEmpty()) { go("") }
            if (at.isNotEmpty()) at.split('/').let { parts ->
                parts.forEachIndexed { i, name ->
                    Text(" › ", color = C.faint, fontSize = TS.caption)
                    val to = parts.take(i + 1).joinToString("/")
                    Crumb(name, to == at) { go(to) }
                }
            }
        }
        folders.filter { if (at.isEmpty()) '/' !in it else it.substringBeforeLast('/', "") == at }.forEach { p ->
            val sub = folders.count { it.substringBeforeLast('/', "") == p }
            FolderRow(
                p, p.substringAfterLast('/'),
                listOfNotNull(if (sub > 0) tr("$sub โฟลเดอร์ย่อย", "$sub folders") else null, unseenText(p)).joinToString(", "),
                here = false, step = true,
            ) { go(p) }
        }
        if (naming) PickerField(newName, tr("ชื่อโฟลเดอร์ใหม่", "New folder name"), Modifier.padding(top = 8.dp), onDone = {
            val name = Folders.clean(newName)
            // A name typed in another case than a folder already there takes its spelling, as in the folder picker.
            val made = if (at.isEmpty()) name else "$at/$name"
            if (name.isNotEmpty()) go(folders.firstOrNull { it.equals(made, ignoreCase = true) } ?: made)
        }) { newName = it }
        else NewRow(if (at.isEmpty()) tr("โฟลเดอร์ใหม่", "New folder") else tr("โฟลเดอร์ใหม่ใน ", "New folder in ") + at.substringAfterLast('/')) { naming = true; newName = "" }

        val here = Bookmarks.inFolder(links, at.ifEmpty { null })
        if (here.isNotEmpty()) Hint(if (at.isEmpty()) tr("ลิงก์ที่ไม่มีโฟลเดอร์", "Links with no folder") else tr("ลิงก์ในโฟลเดอร์นี้", "Links in this folder"))
        else if (at.isNotEmpty() && folders.none { it.startsWith("$at/") }) Hint(tr("ยังไม่มีลิงก์ในโฟลเดอร์นี้ วางลิงก์ด้านบนเพื่อเพิ่ม", "No links here yet: paste one above to add it"))
        here.forEach { row(it) }
    }
}

/** The app's folders, the same ones the folder picker offers, and any a link alone sits in. */
@Composable
private fun bookmarkFolders(state: UiState): List<String> = remember(state.bookmarks, state.tasks, state.parked, state.branchStates) {
    (allFolders(state) + Bookmarks.folders(state.bookmarks)).flatMap { p -> p.split('/').let { parts -> parts.indices.map { parts.take(it + 1).joinToString("/") } } }.distinct().sorted()
}

/**
 * The edit page of the link at [key] ([Bookmarks.Link.key]), opened by the pencil of a row on the bookmarks page or the
 * calendar; nothing when [key] is null or no link is there. The key is its place, so folding the phone keeps the page
 * and what was typed.
 */
@Composable
fun BookmarkEditSheet(key: String?, state: UiState, vm: TaskViewModel, onClose: () -> Unit) {
    // Kept once found. After a restart the links arrive later than the key, so "not found" is not kept.
    val held = remember(key) { arrayOfNulls<Bookmarks.Link>(1) }
    if (held[0] == null) held[0] = state.bookmarks.firstOrNull { it.key == key }
    val link = held[0] ?: return
    val folders = bookmarkFolders(state)
    SheetFrame(onClose) {
        EditForm(link, folders, state.today, onSave = { title, url, folder, due -> vm.editBookmark(link, title, url, folder, due) }, onClose = onClose)
    }
}

/** A saved link's title, address, folder and day, changed together and written by "บันทึก" (owner's pick 2, 2026-12-22). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditForm(
    link: Bookmarks.Link, folders: List<String>, today: LocalDate, onSave: (String, String, String?, LocalDate?) -> Boolean, onClose: () -> Unit,
) {
    val context = LocalContext.current
    var title by rememberSaveable(link.key) { mutableStateOf(link.title) }
    var url by rememberSaveable(link.key) { mutableStateOf(link.url) }
    var folder by rememberSaveable(link.key) { mutableStateOf(link.folder) }
    var dueText by rememberSaveable(link.key) { mutableStateOf(link.due?.toString()) }
    val due = remember(dueText) { dueText?.let(LocalDate::parse) }
    var picking by rememberSaveable(link.key) { mutableStateOf(false) }
    Text(tr("แก้บุ๊กมาร์ก", "Edit bookmark"), color = C.text, fontSize = TS.body, fontWeight = FontWeight.SemiBold)
    Hint(tr("ชื่อ", "Title"))
    PickerField(title, tr("ชื่อ", "Title")) { title = it }
    Hint(tr("ลิงก์", "Link"))
    PickerField(url, "https://") { url = it }
    Hint(tr("โฟลเดอร์", "Folder"))
    val chosen = folder?.let(ProjectNames::canonical)
    // One field with the folder it is in; the list opens on a tap.
    Text(
        chosen ?: tr("ไม่มี", "None"),
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.sunken).border(1.dp, C.cardBorder, RoundedCornerShape(12.dp)).clickable { picking = !picking }.padding(14.dp),
        color = C.text, fontSize = TS.body,
    )
    if (picking) FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip(tr("ไม่มี", "None"), folder == null, { folder = null; picking = false })
        // A folder name is written with "-" for spaces, so that is how a picked one is compared and kept.
        folders.forEach { p ->
            val on = chosen != null && p.replace(' ', '-') == chosen.replace(' ', '-')
            Chip(p, on, { if (!on) folder = p.replace(' ', '-'); picking = false })
        }
    }
    Hint(tr("วันที่จะดู", "Day to look at it"))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip(due?.format(SHORT_DATE) ?: tr("ยังไม่ใส่", "Not set"), due != null, { pickSystemDate(context, due ?: today) { dueText = it.toString() } })
        if (due != null) Chip(tr("เอาวันออก", "Take the day off"), false, { dueText = null })
    }
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.End) {
        Text(tr("ยกเลิก", "Cancel"), Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClose).padding(horizontal = 16.dp, vertical = 10.dp), color = C.muted, fontSize = TS.body)
        Text(
            tr("บันทึก", "Save"),
            Modifier.clip(RoundedCornerShape(10.dp)).background(C.lime).clickable {
                if (onSave(title, url, folder, due)) onClose()
                else Toast.makeText(context, tr("ลิงก์ต้องขึ้นต้นด้วย http และไม่มีเว้นวรรค", "The link must start with http and have no spaces"), Toast.LENGTH_SHORT).show()
            }.padding(horizontal = 18.dp, vertical = 10.dp),
            color = C.onAccent, fontSize = TS.body, fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun Crumb(name: String, here: Boolean, onClick: () -> Unit) =
    Text(name, Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 2.dp), color = if (here) C.text else C.accentText, fontSize = TS.caption)

/**
 * A saved link: a ring to tick it as seen, its title (a tap opens it) and site. With [onDay], a calendar button gives
 * it a day to look at it, and [onNoDay] takes the day off; without, the row is the calendar's own and names the folder.
 */
@Composable
fun LinkRow(
    link: Bookmarks.Link, onToggle: () -> Unit, onDay: (() -> Unit)? = null, onNoDay: (() -> Unit)? = null, onEdit: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val seen = link.isSeen
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onToggle), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(20.dp).clip(CircleShape).background(if (seen) C.lime else Color.Transparent).border(2.dp, if (seen) C.lime else C.faint, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Ic.check, if (seen) tr("ดูแล้ว", "Seen") else tr("ยังไม่ดู", "Not seen"), tint = if (seen) C.onAccent else Color.Transparent, modifier = Modifier.size(12.dp)) }
        }
        Column(Modifier.weight(1f).clickable { openLink(context, link.url) }.padding(vertical = 9.dp)) {
            Text(
                link.title, color = if (seen) C.muted else C.text, fontSize = TS.body, fontWeight = FontWeight.Normal,
                textDecoration = if (seen) TextDecoration.LineThrough else null, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val under = if (onDay == null) Bookmarks.folderOf(link)?.let(::folderTrail) else link.added?.format(SHORT_DATE)
            Text(listOfNotNull(link.site, under).joinToString(", "), Modifier.padding(top = 1.dp), color = C.accentText, fontSize = TS.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (onEdit != null) {
            Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onEdit), contentAlignment = Alignment.Center) {
                Icon(Ic.pen, tr("แก้ลิงก์", "Edit the link"), tint = C.faint, modifier = Modifier.size(18.dp))
            }
        }
        if (onDay != null) {
            link.due?.let { d ->
                Text(d.format(SHORT_DATE), Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onDay).padding(horizontal = 6.dp, vertical = 10.dp), color = C.accentText, fontSize = TS.caption)
                Box(Modifier.size(36.dp).clip(CircleShape).clickable { onNoDay?.invoke() }, contentAlignment = Alignment.Center) {
                    Icon(Ic.close, tr("เอาวันออก", "Take the day off"), tint = C.faint, modifier = Modifier.size(14.dp))
                }
            } ?: Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onDay), contentAlignment = Alignment.Center) {
                Icon(Ic.calendar, tr("ตั้งวันที่จะดู", "Pick a day to look at it"), tint = C.faint, modifier = Modifier.size(18.dp))
            }
        }
    }
}

fun openLink(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, tr("ไม่พบแอปที่เปิดลิงก์นี้ได้", "No app can open this link"), Toast.LENGTH_SHORT).show()
    }
}
