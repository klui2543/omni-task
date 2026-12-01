package app.omnitask.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.omnitask.model.DateBucket
import app.omnitask.model.Lang
import app.omnitask.model.locale
import app.omnitask.model.Recurrence
import app.omnitask.model.Projects
import app.omnitask.model.Status
import app.omnitask.model.Task
import app.omnitask.model.bucket
import app.omnitask.model.tr
import kotlinx.datetime.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import app.omnitask.time.*

/** The current UI locale for dates; follows the language switch. */
val TH: Locale get() = Lang.locale
val SHORT_DATE: DateTimeFormatter get() = DateTimeFormatter.ofPattern("d MMM", TH)

/** Stroke icons drawn from 24×24 path data. Kept to the few that work as buttons; labels say the rest in words. */
object Ic {
    private fun icon(name: String, vararg paths: String, width: Float = 1.9f): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            paths.forEach {
                addPath(
                    addPathNodes(it), stroke = SolidColor(Color.White), strokeLineWidth = width,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()

    val focus = icon("focus", "M12 3.5a8.5 8.5 0 1 0 0.01 0Z", "M12 7.5a4.5 4.5 0 1 0 0.01 0Z")
    val tasks = icon("tasks", "M9 6h11M9 12h11M9 18h11", "M4.5 6h0.01M4.5 12h0.01M4.5 18h0.01")
    val folder = icon("folder", "M3.5 7.5a2 2 0 0 1 2-2h4l2 2h7a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2h-13a2 2 0 0 1-2-2Z")
    val spark = icon("spark", "M12 3l1.8 5.2L19 10l-5.2 1.8L12 17l-1.8-5.2L5 10l5.2-1.8Z")
    val plus = icon("plus", "M12 5v14M5 12h14", width = 2.2f)
    val search = icon("search", "M11 4.5a6.5 6.5 0 1 0 0.01 0Z", "M16 16l4 4")
    val sort = icon("sort", "M8 5v14M8 19l-3-3M8 19l3-3", "M16 19V5M16 5l-3 3M16 5l3 3")
    val filter = icon("filter", "M4 5h16l-6 7.5V19l-4-2v-4.5Z")
    val camera = icon("camera", "M4 8h3l2-2.5h6L17 8h3v11H4Z", "M12 9.5a3.5 3.5 0 1 0 0.01 0Z")
    val image = icon("image", "M3.5 5h17v14h-17Z", "M3.5 16l5-5 4 4 3-3 5 5")
    val check = icon("check", "M5 12.5l4.5 4.5L19 7.5", width = 2.8f)
    val close = icon("close", "M6 6l12 12M18 6L6 18", width = 2f)
    val back = icon("back", "M15 6l-6 6 6 6", width = 2f)
    val next = icon("next", "M9 6l6 6-6 6", width = 2f)
    val send = icon("send", "M5 12h14M13 6l6 6-6 6", width = 2.2f)
    /** A speech bubble: the assistant line's way to its page while nothing is typed. */
    val chat = icon("chat", "M5 5h14v10H10l-5 4Z")
    val refresh = icon("refresh", "M20 11a8 8 0 1 0-2.3 5.7", "M20 4v7h-7")
    val pen = icon("pen", "M4 20l1-4 11-11 3 3-11 11Z", "M14 7l3 3")
    val archive = icon("archive", "M3.5 4.5h17v4h-17Z", "M5 8.5v11h14v-11", "M10 12.5h4")
    val trash = icon("trash", "M4 7h16", "M9.5 7V4.5h5V7", "M6.5 7l1 13h9l1-13", "M10 11v5.5M14 11v5.5")
    /** Three dots in a row: the slim tray's button that opens the others. */
    val more = icon("more", "M5 12h0.01M12 12h0.01M19 12h0.01", width = 3f)
    val grip = icon("grip", "M9 6h0.01M9 12h0.01M9 18h0.01M15 6h0.01M15 12h0.01M15 18h0.01", width = 3f)
    val star = icon("star", "M12 3.5l2.6 5.4 5.9 0.8-4.3 4.1 1 5.8L12 16.8l-5.2 2.8 1-5.8-4.3-4.1 5.9-0.8Z")
    val up = icon("up", "M6 15l6-6 6 6", width = 2f)
    val down = icon("down", "M6 9l6 6 6-6", width = 2f)
    val mic = icon("mic", "M9 5a3 3 0 0 1 6 0v6a3 3 0 0 1-6 0Z", "M5.5 11a6.5 6.5 0 0 0 13 0M12 17.5V21")
    // A cog (Feather's "settings" shape): eight teeth round a hub, so it reads as settings, not a sun.
    val gear = icon(
        "gear", "M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z",
        "M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1 0 2.83 2 2 0 0 1-2.83 0l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-2 2 2 2 0 0 1-2-2v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 0 1-2.83 0 2 2 0 0 1 0-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1-2-2 2 2 0 0 1 2-2h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 0 1 0-2.83 2 2 0 0 1 2.83 0l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 2-2 2 2 0 0 1 2 2v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 0 1 2.83 0 2 2 0 0 1 0 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 2 2 2 2 0 0 1-2 2h-.09a1.65 1.65 0 0 0-1.51 1z",
        width = 1.6f,
    )
    // The detailed add page's row icons: thin, and drawn without fill.
    val clock = icon("clock", "M12 3.5a8.5 8.5 0 1 0 0.01 0Z", "M12 7.5V12l3 2", width = 1.6f)
    val repeat = icon("repeat", "M4 11V9a3 3 0 0 1 3-3h11l-3-3", "M20 13v2a3 3 0 0 1-3 3H6l3 3", width = 1.6f)
    val bell = icon("bell", "M6 16V11a6 6 0 0 1 12 0v5l1.5 2h-15Z", "M10 20.5h4", width = 1.6f)
    val flag = icon("flag", "M6 21V4", "M6 4h11l-2 4 2 4H6", width = 1.6f)
    val tag = icon("tag", "M3.5 12.5V4.5h8l9 9-8 8Z", "M8 9h0.01", width = 1.6f)
    val notes = icon("notes", "M5 6h14M5 11h14M5 16h9", width = 1.6f)
    val checkbox = icon("checkbox", "M7 4h10a3 3 0 0 1 3 3v10a3 3 0 0 1-3 3H7a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3Z", "M8.5 12l2.5 2.5 4.5-5", width = 1.6f)
    val pin = icon("pin", "M12 21s-6.5-6-6.5-11a6.5 6.5 0 0 1 13 0c0 5-6.5 11-6.5 11Z", "M12 7.7a2.3 2.3 0 1 0 0.01 0Z", width = 1.6f)
    val calendar = icon("calendar", "M6 5h12a2.5 2.5 0 0 1 2.5 2.5v10A2.5 2.5 0 0 1 18 20H6a2.5 2.5 0 0 1-2.5-2.5v-10A2.5 2.5 0 0 1 6 5Z", "M3.5 10h17M8 3v4M16 3v4", width = 1.6f)
    val begin = icon("begin", "M4 12h11M11 7.5l4.5 4.5-4.5 4.5M19.5 5v14", width = 1.6f)
}

@Composable
fun Card(modifier: Modifier = Modifier, color: Color = C.card, border: Color = C.cardBorder, content: @Composable ColumnScope.() -> Unit) {
    // Cards always span the space they are given; a card hugging its text looks unfinished next to full-width ones.
    Surface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(C.radius), color = color, border = BorderStroke(1.dp, border)) {
        Column(content = content)
    }
}

@Composable
fun Pill(text: String, bg: Color, fg: Color, icon: ImageVector? = null, modifier: Modifier = Modifier) {
    // A transparent background is the quiet form: plain icon and text, so only what needs attention gets a box.
    val quiet = bg == Color.Transparent
    Row(
        modifier.height(if (quiet) 20.dp else 24.dp).clip(RoundedCornerShape(12.dp)).background(bg).padding(horizontal = if (quiet) 0.dp else 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (quiet) 4.dp else 5.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(12.dp))
        Text(text, color = fg, fontSize = TS.caption, lineHeight = 1.4.em, maxLines = 1)
    }
}

/** The round check: priority colour while open, filled lime when done, half-filled while in progress. */
@Composable
fun TaskCheck(task: Task, onClick: () -> Unit, size: Dp = 20.dp, touch: Dp = 44.dp) {
    val done = task.status == Status.DONE
    val ring = when {
        done -> C.lime
        task.status == Status.CANCELLED -> C.faint
        // The quiet look keeps every open ring grey; the priority is a dot after the title ([PriorityDot]).
        C.calm -> C.faint
        else -> task.priority.tint
    }
    Box(
        Modifier.size(touch).clip(CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(size).clip(CircleShape)
                .background(if (done) C.lime else if (task.status == Status.IN_PROGRESS) ring.copy(alpha = 0.28f) else Color.Transparent)
                .border(2.dp, ring, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(Ic.check, tr("เสร็จแล้ว", "Done"), tint = C.onAccent, modifier = Modifier.size(size * 0.6f))
        }
    }
}

/** In the quiet look, a small dot after an open task's title when its priority is high; nothing otherwise. */
@Composable
fun PriorityDot(task: Task) {
    val color = if (C.calm && task.isOpen) task.priority.dot else null
    if (color != null) Box(Modifier.padding(start = 8.dp).size(6.dp).clip(CircleShape).background(color))
}

/** Text turned to read bottom to top, for folded Kanban columns; it takes the space it needs on its side. */
@Composable
fun VerticalText(text: String, modifier: Modifier = Modifier, color: Color = C.text, fontSize: TextUnit = TS.body) {
    androidx.compose.ui.layout.Layout(
        content = { Text(text, color = color, fontSize = fontSize, maxLines = 1, softWrap = false, fontWeight = FontWeight.Medium) },
        modifier = modifier,
    ) { measurables, constraints ->
        val p = measurables.first().measure(androidx.compose.ui.unit.Constraints(maxWidth = constraints.maxHeight.coerceAtLeast(1)))
        layout(p.height, p.width) {
            p.placeWithLayer(-(p.width - p.height) / 2, (p.width - p.height) / 2) { rotationZ = -90f }
        }
    }
}

@Composable
fun ProgressRing(ratio: Float, size: Dp, stroke: Dp, color: Color = C.lime, label: String? = null, labelSize: Int = 13) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val w = stroke.toPx()
            val inset = w / 2
            val arc = androidx.compose.ui.geometry.Size(this.size.width - w, this.size.height - w)
            val tl = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(C.control, 0f, 360f, false, tl, arc, style = Stroke(w))
            if (ratio > 0f) drawArc(color, -90f, 360f * ratio.coerceIn(0f, 1f), false, tl, arc, style = Stroke(w, cap = StrokeCap.Round))
        }
        if (label != null) Text(label, fontSize = (labelSize * TS.body.value / 14f).sp, fontWeight = FontWeight.Medium, color = C.text)
    }
}

@Composable
fun SectionHead(title: String, color: Color = C.text2, trailing: String? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = color, style = MaterialTheme.typography.titleSmall)
        Box(Modifier.weight(1f).padding(horizontal = 10.dp).height(1.dp).background(C.divider))
        if (trailing != null) Text(trailing, color = C.muted, fontSize = TS.caption)
    }
}

@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(C.card).border(1.dp, C.cardBorder, RoundedCornerShape(12.dp)).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier.weight(1f).height(36.dp).clip(RoundedCornerShape(9.dp))
                    .background(if (on) C.accent else Color.Transparent).clickable { onSelect(value) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) C.onAccent else C.muted, fontSize = TS.body, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}

@Composable
fun Chip(label: String, selected: Boolean, onClick: () -> Unit, dot: Color? = null, modifier: Modifier = Modifier) {
    Row(
        modifier.height(34.dp).clip(RoundedCornerShape(17.dp))
            .background(if (selected) C.accentSoft else Color.Transparent)
            .border(1.dp, if (selected) C.accent else C.control, RoundedCornerShape(17.dp))
            .clickable(onClick = onClick).padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (dot != null) Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
        Text(label, color = if (selected) C.text else C.text2, fontSize = TS.body, maxLines = 1)
    }
}

@Composable
fun SquareButton(icon: ImageVector, description: String, onClick: () -> Unit, filled: Boolean = false, modifier: Modifier = Modifier) {
    Box(
        modifier.size(42.dp).clip(RoundedCornerShape(12.dp))
            .background(if (filled) C.accent else C.raised)
            .border(1.dp, if (filled) C.accent else C.cardBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = if (filled) C.onAccent else C.text2, modifier = Modifier.size(19.dp))
    }
}

/** Back to today in the calendar views. Always shown, as in Google Calendar, so it is there when needed. */
@Composable
fun TodayButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.height(42.dp).clip(RoundedCornerShape(12.dp)).background(C.raised)
            .border(1.dp, C.cardBorder, RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(tr("วันนี้", "Today"), color = C.accentText, fontSize = TS.body, maxLines = 1)
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = C.accent) {
    Box(
        modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).background(color).clickable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = C.onAccent, fontWeight = FontWeight.Medium, fontSize = TS.body, textAlign = TextAlign.Center) }
}

@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.height(44.dp).clip(RoundedCornerShape(12.dp)).border(1.dp, C.control, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = C.text2, fontSize = TS.body, textAlign = TextAlign.Center) }
}

@Composable
fun OnOff(checked: Boolean) {
    Box(
        Modifier.width(44.dp).height(26.dp).clip(CircleShape).background(if (checked) C.accent else C.control).padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Box(Modifier.size(20.dp).clip(CircleShape).background(if (checked) C.onAccent else C.muted)) }
}

data class Meta(val text: String, val bg: Color, val fg: Color, val icon: ImageVector? = null)

/** The small labels under a task title. */
fun metaOf(t: Task, today: LocalDate, blockedBy: String? = null, compact: Boolean = false, progress: Pair<Int, Int>? = null): List<Meta> = buildList {
    progress?.let { (done, all) -> add(Meta("$done/$all", if (done == all) C.limeSoft else Color.Transparent, if (done == all) C.lime else C.muted)) }
    val open = t.isOpen
    if (blockedBy != null) add(Meta(tr("รอ $blockedBy", "Waiting on $blockedBy"), C.amberSoft, C.amber))
    t.due?.let { d ->
        val late = open && d < today
        val text = when {
            d == today -> tr("ครบวันนี้", "Due today")
            late -> tr("เลย ${d.format(SHORT_DATE)}", "Overdue ${d.format(SHORT_DATE)}")
            else -> tr("ครบ ${d.format(SHORT_DATE)}", "Due ${d.format(SHORT_DATE)}")
        }
        add(Meta(text, if (late) C.redSoft else Color.Transparent, if (late) C.red else C.muted))
    }
    if (t.due == null || !compact) t.scheduled?.let { d ->
        // The new look names a slipped own target as such, in grey: it is not a deadline.
        val text = when {
            NewLook.on && open && d < today -> tr("เลยเป้า ${ChronoUnit.DAYS.between(d, today)} วัน", "target ${ChronoUnit.DAYS.between(d, today)} days ago")
            d == today -> tr("นัดวันนี้", "Sched. today")
            else -> tr("นัด ${d.format(SHORT_DATE)}", "Sched. ${d.format(SHORT_DATE)}")
        }
        add(Meta(text, Color.Transparent, C.muted))
    }
    if (t.status == Status.IN_PROGRESS) add(Meta(tr("กำลังทำ", "In progress"), C.accentSoft, C.accentText))
    // The new look leaves the reminder and repeat out of the row; the task sheet still shows them.
    if (!NewLook.on) t.reminderTime?.let { add(Meta(tr("เวลา ", "Time ") + "%02d:%02d".format(it.hour, it.minute), Color.Transparent, C.muted)) }
    if (!NewLook.on) t.recurrence?.let { add(Meta(Recurrence.describe(it), Color.Transparent, C.muted)) }
    if (!compact) {
        val project = Projects.projectOf(t)
        val tags = t.tags.filterNot { it.startsWith("remind-at-") }
        // The new look keeps tags quiet and to two, so the title is what the eye finds first.
        if (NewLook.on) tags.sortedBy { it != project }.take(2).forEach { tag ->
            add(Meta(if (tag == project) tag else "#$tag", Color.Transparent, if (tag == project) C.muted else C.faint))
        } else tags.forEach { tag ->
            if (tag == project) add(Meta(tag, Color.Transparent, C.tealText)) else add(Meta("#$tag", Color.Transparent, C.accentText))
        }
    }
    if (t.attachments.isNotEmpty()) add(Meta(tr("รูป ${t.attachments.size}", "${t.attachments.size} img"), Color.Transparent, C.muted))
    if (t.links.isNotEmpty()) add(Meta(tr("ลิงก์ ${t.links.size}", "${t.links.size} links"), Color.Transparent, C.muted))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskRow(
    task: Task,
    today: LocalDate,
    onToggle: () -> Unit,
    onOpen: () -> Unit,
    blockedBy: String? = null,
    compact: Boolean = false,
    progress: Pair<Int, Int>? = null,
    trailing: @Composable (RowScope.() -> Unit)? = null,
) {
    val done = !task.isOpen
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp), verticalAlignment = Alignment.Top) {
        TaskCheck(task, onToggle)
        Column(Modifier.weight(1f).clickable(onClick = onOpen).padding(top = 11.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    task.title,
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (NewLook.on && !done) FontWeight.Medium else null,
                    color = if (done || blockedBy != null) C.muted else C.text,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                    maxLines = if (compact) 2 else 4,
                    overflow = TextOverflow.Ellipsis,
                )
                PriorityDot(task)
            }
            // The details, one quiet line; the full text is in the task sheet.
            task.descriptionPreview?.let { Text(it, Modifier.padding(top = 1.dp), color = C.muted, fontSize = TS.caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            val meta = metaOf(task, today, blockedBy, compact, progress)
            if (meta.isNotEmpty()) {
                FlowRow(Modifier.padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    meta.forEach { Pill(it.text, it.bg, it.fg, it.icon) }
                }
            }
        }
        if (trailing != null) Row(Modifier.padding(top = 4.dp), content = trailing)
    }
}

@Composable
fun Divider(start: Dp = 0.dp) {
    Box(Modifier.fillMaxWidth().padding(start = start).height(1.dp).background(C.divider))
}

fun DateBucket.isLate() = this == DateBucket.OVERDUE

fun Task.isLate(today: LocalDate) = isOpen && bucket(today) == DateBucket.OVERDUE
