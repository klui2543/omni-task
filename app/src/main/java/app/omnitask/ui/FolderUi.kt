package app.omnitask.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.omnitask.data.TaskLine
import app.omnitask.model.Folders
import app.omnitask.model.ProjectNames
import app.omnitask.model.Task
import app.omnitask.model.tr

/**
 * Folders on screen (owner's pick, 2026-10-26, mock way 1): a tag path is a folder, drawn as one. The colour belongs
 * to the top folder, so a project keeps its colour on the desktop, in the picker and in Ygdrasil.
 */
private val FOLDER_TINTS get() = listOf(C.blue, C.amber, C.tealChip, C.accent, C.lime)

fun folderTint(path: String): Color {
    val root = path.substringBefore('/').lowercase()
    val h = root.fold(7) { a, c -> a * 31 + c.code }
    return FOLDER_TINTS[Math.floorMod(h, FOLDER_TINTS.size)]
}

/** A folder: a tab and a body, as on a computer. [dashed] marks a lone tag that is not a project yet. */
@Composable
fun FolderGlyph(color: Color, width: Dp, modifier: Modifier = Modifier, dashed: Boolean = false) {
    Canvas(modifier.size(width, width * 0.78f)) {
        val w = size.width
        val h = size.height
        val tabW = w * 0.42f
        val tabH = h * 0.2f
        val r = CornerRadius(w * 0.09f)
        if (dashed) {
            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                width = w * 0.04f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(w * 0.08f, w * 0.06f)),
            )
            drawRoundRect(color, Offset(0f, tabH * 0.6f), Size(w, h - tabH * 0.6f), r, style = stroke)
        } else {
            drawRoundRect(color.copy(alpha = 0.75f), Offset(w * 0.06f, 0f), Size(tabW, tabH * 1.6f), CornerRadius(w * 0.06f))
            drawRoundRect(color, Offset(0f, tabH * 0.6f), Size(w, h - tabH * 0.6f), r)
        }
    }
}

/** The pin on a folder kept on the desktop. */
@Composable
fun PinMark(modifier: Modifier = Modifier, color: Color = C.amber) {
    Canvas(modifier.size(14.dp)) {
        val s = size.width / 24f
        val p = Path().apply {
            moveTo(14.5f * s, 2.5f * s); lineTo(21.5f * s, 9.5f * s); lineTo(18.9f * s, 10.1f * s); lineTo(15.3f * s, 13.7f * s)
            lineTo(15.7f * s, 18.3f * s); lineTo(13.7f * s, 20.3f * s); lineTo(10.1f * s, 16.7f * s); lineTo(5f * s, 21.8f * s)
            lineTo(3.2f * s, 20f * s); lineTo(8.2f * s, 14.9f * s); lineTo(4.6f * s, 11.3f * s); lineTo(6.6f * s, 9.3f * s)
            lineTo(11.2f * s, 9.7f * s); close()
        }
        drawPath(p, color)
    }
}

/** Folder names as a path to read: `Siriraj › ตารางเวรเภสัช`. */
/** Every folder the picker offers: the tasks' and parked tasks' folders, the branches, and the saved links' folders. */
internal fun allFolders(state: UiState): List<String> {
    val branches = state.branchStates.keys.map { (p, b) -> if (b.isEmpty()) p else "$p/$b" }.toSet()
    return Folders.paths(state.tasks + state.parked, branches, state.bookmarkUses)
}

/** The picker's "ใช้บ่อย" row worked out from what [state] has read; the view model keeps it for the next fresh copy. */
internal fun frequentFolders(state: UiState): List<Pair<String, Int>> =
    Folders.frequent(state.tasks, state.today, state.pickedFolders, allFolders(state), links = state.bookmarkUses)

fun folderTrail(path: String) = path.split('/').joinToString(" › ")

/**
 * Choosing a task's one folder (owner's pick, mock way 1): search, the folders used lately, or step through them
 * one level at a time; a new folder can be made where you stand. With [labels], the labels row toggles them too.
 * [current] is the folder the task is in now; [onPick] gets the folder chosen, or null to take the task out of it.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FolderPicker(
    state: UiState,
    current: String?,
    labels: List<String>?,
    onLabel: ((String) -> Unit)?,
    onPick: (String?) -> Unit,
    // With [onPickList], "List" is the first folder and the lists sit inside it, as the owner asked on 2026-10-28
    // (mock way ก), each with its folders nesting without limit ([listFolders]). [currentList] is the list chosen now,
    // with its folder (null for the list itself).
    lists: List<app.omnitask.model.OmniList> = emptyList(),
    currentList: Pair<app.omnitask.model.OmniList, String?>? = null,
    onPickList: ((app.omnitask.model.OmniList, String?) -> Unit)? = null,
    onCreateList: ((String, String, List<String>) -> Unit)? = null,
    listSize: (app.omnitask.model.OmniList) -> Int = { 0 },
    listFolders: (app.omnitask.model.OmniList) -> List<String> = { it.categories },
    // Picking a folder to filter by (the Tasks tab, owner 2026-11-03): only folders there are, no new ones.
    forFilter: Boolean = false,
    onDismiss: () -> Unit,
) {
    val withLists = onPickList != null
    val all = remember(state.tasks, state.parked, state.branchStates, state.bookmarkUses) { allFolders(state) }
    val counts = remember(state.tasks) {
        val open = state.tasks.filter { it.isOpen && it.list == null }.mapNotNull { Folders.of(it) }
        all.associateWith { p -> open.count { it == p || it.startsWith("$p/") } }
    }
    // "ใช้บ่อย" (owner's pick, 2026-10-30, way ค): the folders with the most tasks made in 30 days, then the ones
    // picked here lately, worked out by itself with nothing to pin.
    // Until this copy of the app has read the vault (a link shared from another app opens a fresh copy), the row kept
    // from the last read shows at once instead of only the folders picked lately (owner, 2026-12-02, way ค).
    val frequent = remember(state.tasks, state.pickedFolders, all, state.today, state.bookmarkUses, state.tasksRead, state.frequentKept) {
        if (state.tasksRead || state.frequentKept.isEmpty()) Folders.frequent(state.tasks, state.today, state.pickedFolders, all, links = state.bookmarkUses)
        else state.frequentKept
    }
    val usedLabels = remember(state.tasks) {
        state.tasks.flatMap { it.tags }.filter { Folders.isLabel(it) && !it.startsWith("remind-at-") }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(12)
    }
    var query by remember { mutableStateOf("") }
    var at by remember { mutableStateOf(current?.substringBeforeLast('/', "") ?: "") }
    var naming by remember { mutableStateOf(false) }
    // Inside the List folder: null is outside it, "" is the List folder itself, else the path of the open list.
    var listAt by remember { mutableStateOf<String?>(null) }
    // The folder open inside that list, "" for the list itself.
    var listIn by remember { mutableStateOf("") }
    var creatingList by remember { mutableStateOf(false) }
    if (creatingList && onCreateList != null) NewListFolderDialog("List", { n -> onCreateList(n, "", emptyList()); creatingList = false }) { creatingList = false }
    var newName by remember { mutableStateOf("") }
    // A new top folder typed in another case than one already there ("omni/ใหม่" beside "Omni") takes its spelling,
    // so the task stays in that project; a name that exists as typed is left alone.
    fun spell(p: String): String {
        val roots = all.map { it.substringBefore('/') }.toSet()
        val r = p.substringBefore('/')
        if (r in roots) return p
        return roots.firstOrNull { it.equals(r, ignoreCase = true) }?.let { it + p.removePrefix(r) } ?: p
    }
    fun under(p: String) = all.filter { if (p.isEmpty()) '/' !in it else it.startsWith("$p/") && it.count { c -> c == '/' } == p.count { c -> c == '/' } + 1 }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = C.raised) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            Text(if (forFilter) tr("กรองตามโฟลเดอร์", "Filter by folder") else tr("เก็บในโฟลเดอร์", "Keep in a folder"), color = C.text, fontSize = TS.title, fontWeight = FontWeight.SemiBold)
            (current?.let(::folderTrail) ?: currentList?.let { (l, c) -> "List › " + l.name + (c?.let { " › " + folderTrail(it) } ?: "") })
                ?.let { Text(tr("ตอนนี้อยู่ใน ", "Now in ") + it, Modifier.padding(top = 2.dp), color = C.muted, fontSize = TS.caption) }
            PickerField(
                query,
                if (withLists) tr("ค้นหาโฟลเดอร์หรือลิสต์ เช่น bucket", "Search folders or lists, e.g. bucket") else tr("ค้นหาโฟลเดอร์ เช่น wording", "Search folders, e.g. wording"),
                Modifier.padding(top = 12.dp),
            ) { query = it }

            if (query.isNotBlank()) {
                val hits = Folders.search(all, query)
                val listQuery = query.trim().removePrefix("#")
                val listHits = if (withLists && listQuery.isNotEmpty()) lists.filter { it.name.contains(listQuery, ignoreCase = true) } else emptyList()
                Hint(tr("ผลค้นหา ${hits.size + listHits.size}", "${hits.size + listHits.size} found"))
                listHits.forEach { l -> ListRow(l, "List", currentList?.first?.path == l.path && currentList?.second == null) { onPickList!!(l, null) } }
                hits.forEach { p -> FolderRow(p, p.substringAfterLast('/'), p.substringBeforeLast('/', "").let { if (it.isEmpty()) tr("ชั้นบนสุด", "Top level") else folderTrail(it) }, p == current) { onPick(p) } }
                val typed = spell(Folders.clean(query))
                if (!forFilter && typed.isNotEmpty() && all.none { it.equals(typed, ignoreCase = true) }) {
                    // A label typed here (#รอ/พี่เอ) is added as a label; the folder stays.
                    val label = Folders.isLabel(typed)
                    NewRow(
                        if (label) tr("เพิ่มป้าย #$typed", "Add the label #$typed")
                        else tr("โฟลเดอร์ใหม่ \"${folderTrail(typed)}\"", "New folder \"${folderTrail(typed)}\""),
                    ) { onPick(typed) }
                }
            } else if (withLists && listAt != null) {
                // Inside the List folder: the lists, then a list's folders, one level at a time (owner's pick, 2026-10-28).
                Hint(tr("ไล่เปิดทีละชั้น", "Step through"))
                val open = lists.firstOrNull { it.path == listAt }
                FlowRow(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(tr("ทั้งหมด", "All"), Modifier.clip(RoundedCornerShape(8.dp)).clickable { listAt = null; listIn = ""; at = "" }.padding(horizontal = 4.dp, vertical = 2.dp), color = C.accentText, fontSize = TS.caption)
                    Text(" › ", color = C.faint, fontSize = TS.caption)
                    Text("List", Modifier.clip(RoundedCornerShape(8.dp)).clickable { listAt = ""; listIn = "" }.padding(horizontal = 4.dp, vertical = 2.dp), color = if (open == null) C.text else C.accentText, fontSize = TS.caption)
                    if (open != null) {
                        Text(" › ", color = C.faint, fontSize = TS.caption)
                        Text(open.name, Modifier.clip(RoundedCornerShape(8.dp)).clickable { listIn = "" }.padding(horizontal = 4.dp, vertical = 2.dp), color = if (listIn.isEmpty()) C.text else C.accentText, fontSize = TS.caption)
                        if (listIn.isNotEmpty()) listIn.split('/').forEachIndexed { i, name ->
                            Text(" › ", color = C.faint, fontSize = TS.caption)
                            val to = listIn.split('/').take(i + 1).joinToString("/")
                            Text(name, Modifier.clip(RoundedCornerShape(8.dp)).clickable { listIn = to; naming = false }.padding(horizontal = 4.dp, vertical = 2.dp), color = if (to == listIn) C.text else C.accentText, fontSize = TS.caption)
                        }
                    }
                }
                if (open == null) {
                    lists.forEach { l ->
                        val inside = app.omnitask.model.ListFolders.children(listFolders(l), "").size
                        ListRow(l, listOfNotNull(if (inside > 0) tr("$inside โฟลเดอร์ย่อย", "$inside folders") else null, tr("${listSize(l)} รายการ", "${listSize(l)} items")).joinToString(", "),
                            currentList?.first?.path == l.path, step = true) { listAt = l.path; listIn = "" }
                    }
                    if (lists.isEmpty()) Text(tr("ยังไม่มีลิสต์", "No lists yet"), Modifier.padding(vertical = 10.dp, horizontal = 4.dp), color = C.faint, fontSize = TS.body)
                    if (onCreateList != null) NewRow(tr("โฟลเดอร์ใหม่ใน List", "New folder in List")) { creatingList = true }
                } else {
                    val folders = listFolders(open)
                    val hereNow = currentList?.first?.path == open.path && (currentList?.second ?: "") == listIn
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(C.accentSoft).border(1.dp, C.accentLine, RoundedCornerShape(12.dp))
                            .clickable { onPickList!!(open, listIn.takeIf { it.isNotEmpty() }) }.padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FolderGlyph(folderTint(app.omnitask.model.ListFolders.tagOf(open, listIn)), 24.dp)
                        Text(
                            tr("เก็บที่ ", "Keep in ") + (if (listIn.isEmpty()) open.name else app.omnitask.model.ListFolders.nameOf(listIn)),
                            Modifier.weight(1f).padding(start = 10.dp), color = C.text, fontSize = TS.body, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Text(if (hereNow) tr("อยู่ที่นี่", "Here now") else tr("เลือก", "Choose"), color = C.accentText, fontSize = TS.body)
                    }
                    val kids = app.omnitask.model.ListFolders.children(folders, listIn)
                    kids.forEach { f ->
                        val sub = app.omnitask.model.ListFolders.children(folders, f).size
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { listIn = f; naming = false }.padding(horizontal = 6.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FolderGlyph(folderTint(app.omnitask.model.ListFolders.tagOf(open, f)), 26.dp)
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text(app.omnitask.model.ListFolders.nameOf(f), color = C.text, fontSize = TS.body, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (sub > 0) Text(tr("$sub โฟลเดอร์ย่อย", "$sub folders"), color = C.muted, fontSize = TS.caption)
                            }
                            Icon(Ic.next, null, tint = C.faint, modifier = Modifier.size(14.dp))
                        }
                    }
                    if (kids.isEmpty()) Text(tr("ไม่มีโฟลเดอร์ย่อย", "No folders inside"), Modifier.padding(vertical = 10.dp, horizontal = 4.dp), color = C.faint, fontSize = TS.body)
                    // A new folder is picked at once; it is made when the item is written into it.
                    if (naming) {
                        PickerField(newName, tr("ชื่อโฟลเดอร์ใหม่", "New folder name"), Modifier.padding(top = 8.dp), onDone = {
                            val name = app.omnitask.model.ListFolders.clean(newName)
                            if (name.isNotEmpty()) onPickList!!(open, if (listIn.isEmpty()) name else "$listIn/$name")
                        }) { newName = it }
                    } else {
                        NewRow(tr("โฟลเดอร์ใหม่ใน ", "New folder in ") + (if (listIn.isEmpty()) open.name else app.omnitask.model.ListFolders.nameOf(listIn))) { naming = true; newName = "" }
                    }
                }
            } else {
                if (frequent.isNotEmpty()) {
                    Hint(tr("ใช้บ่อย", "Used often"))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        frequent.forEach { (p, n) ->
                            Chip(p.substringAfterLast('/') + (if (n > 0) "  $n" else ""), p == current, { onPick(p) }, dot = folderTint(p))
                        }
                    }
                }
                Hint(tr("ไล่เปิดทีละชั้น", "Step through"))
                // Where you stand: every level on the way back is a tap.
                FlowRow(Modifier.padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(tr("ทั้งหมด", "All"), Modifier.clip(RoundedCornerShape(8.dp)).clickable { at = ""; naming = false }.padding(horizontal = 4.dp, vertical = 2.dp), color = C.accentText, fontSize = TS.caption)
                    if (at.isNotEmpty()) at.split('/').forEachIndexed { i, name ->
                        Text(" › ", color = C.faint, fontSize = TS.caption)
                        val to = at.split('/').take(i + 1).joinToString("/")
                        Text(name, Modifier.clip(RoundedCornerShape(8.dp)).clickable { at = to; naming = false }.padding(horizontal = 4.dp, vertical = 2.dp), color = if (to == at) C.text else C.accentText, fontSize = TS.caption)
                    }
                }
                if (at.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(C.accentSoft).border(1.dp, C.accentLine, RoundedCornerShape(12.dp))
                            .clickable { onPick(at) }.padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FolderGlyph(folderTint(at), 24.dp)
                        Text((if (forFilter) tr("ดูงานใน ", "Show ") else tr("เก็บที่ ", "Keep in ")) + at.substringAfterLast('/'), Modifier.weight(1f).padding(start = 10.dp), color = C.text, fontSize = TS.body, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (at == current) tr("อยู่ที่นี่", "Here now") else tr("เลือก", "Choose"), color = C.accentText, fontSize = TS.body)
                    }
                }
                val kids = under(at)
                if (withLists && at.isEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { listAt = ""; listIn = ""; naming = false }.padding(horizontal = 6.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FolderGlyph(C.accent, 26.dp)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text("List", color = C.text, fontSize = TS.body, fontWeight = FontWeight.Medium)
                            Text(tr("${lists.size} ลิสต์", "${lists.size} lists"), color = C.muted, fontSize = TS.caption)
                        }
                        Icon(Ic.next, null, tint = C.faint, modifier = Modifier.size(14.dp))
                    }
                    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(C.divider))
                }
                kids.forEach { p ->
                    val sub = under(p).size
                    val n = counts[p] ?: 0
                    FolderRow(
                        p, p.substringAfterLast('/'),
                        listOfNotNull(if (sub > 0) tr("$sub โฟลเดอร์ย่อย", "$sub folders") else null, tr("$n งาน", "$n tasks")).joinToString(", "),
                        p == current, step = true,
                    ) { at = p; naming = false }
                }
                if (kids.isEmpty()) Text(tr("ไม่มีโฟลเดอร์ย่อย", "No folders inside"), Modifier.padding(vertical = 10.dp, horizontal = 4.dp), color = C.faint, fontSize = TS.body)
                if (forFilter) Unit else if (naming) {
                    PickerField(newName, tr("ชื่อโฟลเดอร์ใหม่", "New folder name"), Modifier.padding(top = 8.dp), onDone = {
                        val name = Folders.clean(newName)
                        if (name.isNotEmpty()) onPick(if (at.isEmpty()) spell(name) else "$at/$name")
                    }) { newName = it }
                } else {
                    NewRow(if (at.isEmpty()) tr("โฟลเดอร์ใหม่", "New folder") else tr("โฟลเดอร์ใหม่ใน ", "New folder in ") + at.substringAfterLast('/')) { naming = true; newName = "" }
                }
            }

            if (labels != null && onLabel != null) {
                Hint(tr("ป้าย (ติดได้หลายอัน แยกจากโฟลเดอร์)", "Labels (any number, apart from the folder)"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // The usual labels, the ones used most (list and type tags too), and the task's own.
                    val shown = (Folders.LABELS.filter { Folders.isLabel(it) } + usedLabels + labels).distinct()
                    shown.forEach { l -> Chip("#$l", l in labels, { onLabel(l) }) }
                }
            }
            if (current != null || currentList != null) {
                Text(
                    tr("เอาออกจากโฟลเดอร์", "Take out of the folder"),
                    Modifier.padding(top = 16.dp).clip(RoundedCornerShape(10.dp)).clickable { onPick(null) }.padding(horizontal = 4.dp, vertical = 6.dp),
                    color = C.red, fontSize = TS.body,
                )
            }
        }
    }
}

/** A list in the picker: a folder, its name and what is in it (no emoji since 2026-10-28, owner). */
@Composable
private fun ListRow(list: app.omnitask.model.OmniList, sub: String, here: Boolean, step: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FolderGlyph(folderTint(list.tag), 26.dp)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(list.name, color = C.text, fontSize = TS.body, fontWeight = if (here) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = C.muted, fontSize = TS.caption, maxLines = 1)
        }
        if (step) Icon(Ic.next, null, tint = C.faint, modifier = Modifier.size(14.dp))
        else Text(if (here) tr("อยู่ที่นี่", "Here now") else tr("เลือก", "Choose"), color = C.accentText, fontSize = TS.caption)
    }
}

@Composable
private fun Hint(text: String) = Text(text, Modifier.padding(top = 16.dp, bottom = 8.dp), color = C.muted, fontSize = TS.caption)

@Composable
private fun FolderRow(path: String, name: String, sub: String, here: Boolean, step: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FolderGlyph(folderTint(path), 28.dp)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(name, color = if (here) C.accentText else C.text, fontSize = TS.body, fontWeight = if (here) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = C.faint, fontSize = TS.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (step) Icon(Ic.next, null, tint = C.faint, modifier = Modifier.size(14.dp))
    }
    Box(Modifier.padding(start = 44.dp).fillMaxWidth().height(1.dp).background(C.divider))
}

@Composable
private fun NewRow(label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("+", Modifier.width(28.dp), color = C.accentText, fontSize = TS.title)
        Text(label, Modifier.padding(start = 12.dp), color = C.accentText, fontSize = TS.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PickerField(value: String, hint: String, modifier: Modifier = Modifier, onDone: (() -> Unit)? = null, onChange: (String) -> Unit) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(color = C.text, fontSize = TS.body, fontFamily = AppFont),
        cursorBrush = SolidColor(C.accent),
        keyboardOptions = KeyboardOptions(imeAction = if (onDone != null) ImeAction.Done else ImeAction.Search),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.sunken).border(1.dp, C.cardBorder, RoundedCornerShape(12.dp)).padding(14.dp),
        decorationBox = { inner ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(hint, color = C.faint, fontSize = TS.body)
                    inner()
                }
                if (onDone != null) Text(tr("สร้าง", "Make"), Modifier.clip(RoundedCornerShape(8.dp)).clickable { onDone() }.padding(horizontal = 8.dp, vertical = 2.dp), color = C.accentText, fontSize = TS.body)
            }
        },
    )
}
