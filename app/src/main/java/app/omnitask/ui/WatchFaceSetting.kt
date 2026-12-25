package app.omnitask.ui

import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.omnitask.data.CalendarReader
import app.omnitask.model.WatchDial
import app.omnitask.model.tr
import app.omnitask.notify.DialToWatch
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * What the calendar watch face shows and in which colour (owner's pick ก, 2026-12-26, mock omni/watch-calendars): each
 * calendar shown in Omni, and the tasks, with a colour dot and a switch, under a small dial that follows.
 */
@Composable
fun WatchFaceSetting(choices: CalendarChoices) {
    val context = LocalContext.current
    CalendarStyles.load(context)
    var styling by remember { mutableStateOf<Long?>(null) }
    val calendars = choices.calendars.filter { it.visible && !CalendarReader.isHidden(it.id, choices.hidden) }
    val kept = CalendarStyles.all()
    val on = CalendarStyles.onWatch(calendars, choices.hidden, kept, remember { DialToWatch.profile(context) })
    SettingsGroup(tr("หน้าปัดนาฬิกา", "Watch face")) {
        Text(
            tr("เปิดปฏิทินที่อยากให้ขึ้นบนนาฬิกา แตะวงกลมเพื่อเลือกสี สีนี้ใช้ทั้งในมือถือและนาฬิกา ถ้าไม่เลือกจะใช้สีเดิม", "Switch on the calendars to show on the watch. Tap a circle to pick a colour, for the phone and the watch alike; without one it keeps its own."),
            color = C.muted, fontSize = TS.caption,
        )
        DialPreview(kept, choices, Modifier.fillMaxWidth().padding(vertical = 10.dp))
        val open = { id: Long -> styling = if (styling == id) null else id }
        // The same calendar can come from Google and from DAVx5: then where from tells them apart, as in the list above.
        val twice = calendars.groupBy { it.name }.filterValues { it.size > 1 }.keys
        calendars.forEach { cal ->
            val from = if (cal.name in twice) listOfNotNull(cal.source, cal.account.takeIf { it.isNotBlank() && it != cal.source }).joinToString(", ") else ""
            WatchRow(cal.id, cal.name.ifBlank { cal.account }, on = cal.id in on, note = CalendarStyles.label(cal.id), from = from, partner = CalendarStyles.isPartner(cal.id), open = open)
            if (styling == cal.id) WatchColour(cal.id)
        }
        WatchRow(CalendarStyles.TASKS, tr("งานใน Omni", "Omni tasks"), on = CalendarStyles.tasksOnWatch(kept), from = tr("มีเวลาเป็นเส้น มีแค่วันที่เป็นจำนวนที่ขอบ", "With a time: a line. With only a date: a count on the rim"), open = open)
        if (styling == CalendarStyles.TASKS) WatchColour(CalendarStyles.TASKS)
        Box(Modifier.padding(top = 6.dp).fillMaxWidth().height(1.dp).background(C.cardBorder))
        LastSent()
    }
}

@Composable
private fun WatchRow(id: Long, name: String, on: Boolean, note: String? = null, from: String = "", partner: Boolean = false, open: (Long) -> Unit) {
    val context = LocalContext.current
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch) {
            CalendarStyles.set(context, id, (CalendarStyles.of(id) ?: CalendarStyles.Style(null, "")).copy(watch = it))
        }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CalendarDot(id, usual = if (id == CalendarStyles.TASKS) Color(WatchDial.TASK) else null) { open(id) }
        Box(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = C.text, fontSize = TS.body)
            if (from.isNotEmpty()) Text(from, color = C.muted, fontSize = TS.caption)
            if (partner) Text(tr("ปฏิทินของแฟน", "My partner's calendar"), color = C.freeTime.both, fontSize = TS.caption)
            else if (note != null) Text(tr("ป้าย: $note", "Label: $note"), color = C.muted, fontSize = TS.caption)
        }
        Box(Modifier.width(12.dp))
        OnOff(on)
    }
}

@Composable
private fun WatchColour(id: Long) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(shape).background(C.bg).border(1.dp, C.cardBorder, shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) { ColourPicker(LocalContext.current, id) }
}

/** When the schedule last went to the watch, read again while on screen: it goes out a moment after a change. */
@Composable
private fun LastSent() {
    val context = LocalContext.current
    var at by remember { mutableStateOf(DialToWatch.sentAt(context)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(2_000)
            at = DialToWatch.sentAt(context)
        }
    }
    Text(sentWords(at, LocalDateTime.now()), Modifier.padding(top = 10.dp, bottom = 8.dp), color = C.muted, fontSize = TS.caption)
}

internal fun sentWords(at: Long?, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): String {
    val t = at?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), zone) } ?: return tr("ยังไม่เคยส่งถึงนาฬิกา", "Not sent to the watch yet")
    val time = "%02d:%02d".format(t.hour, t.minute)
    val day = if (t.toLocalDate() == now.toLocalDate()) "" else "${t.dayOfMonth}/${t.monthValue} "
    return tr("ส่งถึงนาฬิกาล่าสุด $day$time", "Last sent to the watch $day$time")
}

/** A thing on the small dial: from and to in minutes from now, a task's being the same. [lane]: 0 the outer half and 1 the inner, where two are at once. */
internal data class DialPiece(val from: Float, val to: Float, val color: Color, val lane: Int? = null)

/** What of [plan] is on the dial at [now]: from two hours back to ten ahead, as on the watch. */
internal fun pieces(plan: WatchDial.Plan, now: Long): List<DialPiece> {
    val seen = plan.timed.mapNotNull {
        val from = (it.start - now) / 60_000f
        val to = (it.end - now) / 60_000f
        if (to < -BACK || from >= AHEAD) return@mapNotNull null
        // As on the watch: a slice is dark enough for white words, a line is not touched.
        val color = if (it.task) it.color ?: WatchDial.TASK else WatchDial.tone(it.color ?: WatchDial.UNKNOWN)
        DialPiece(from.coerceAtLeast(-BACK), to.coerceAtMost(AHEAD), Color(color))
    }
    val ends = floatArrayOf(-BACK, -BACK)
    return seen.mapNotNull { p ->
        if (p.isLine || seen.none { it !== p && !it.isLine && it.from < p.to && it.to > p.from }) return@mapNotNull p
        val lane = ends.indexOfFirst { it <= p.from }
        // A third at once has no room, on the watch either.
        if (lane < 0) return@mapNotNull null
        ends[lane] = maxOf(ends[lane], p.to)
        p.copy(lane = lane)
    }
}

/** Shorter than this is a line on the watch, not a slice. */
private val DialPiece.isLine get() = to - from < 16f

private const val BACK = 120f
private const val AHEAD = 600f

/** A small dial with the real schedule, in the colours as set. While it cannot be read it says so: an empty dial would say "free". */
@Composable
private fun DialPreview(kept: Map<Long, CalendarStyles.Style>, choices: CalendarChoices, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    var shown by remember { mutableStateOf<List<DialPiece>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(kept, choices.hidden, choices.calendars) {
        while (true) {
            try {
                shown = withContext(Dispatchers.IO) { pieces(DialToWatch.plan(context), System.currentTimeMillis()) }
                now = LocalDateTime.now()
                failed = false
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("WatchFaceSetting", "the small dial could not be drawn", e)
                shown = null
                failed = true
                delay(10_000)
            }
        }
    }
    val pieces = shown
    if (pieces == null) {
        Box(modifier.height(170.dp), contentAlignment = Alignment.Center) {
            Text(
                if (failed) tr("อ่านตารางไม่ได้ กำลังลองใหม่", "The schedule could not be read. Trying again.") else tr("กำลังอ่านตาราง", "Reading the schedule"),
                color = if (failed) C.amber else C.muted, fontSize = TS.caption,
            )
        }
        return
    }
    SmallDial(pieces, now, modifier)
}

@Composable
internal fun SmallDial(shown: List<DialPiece>, now: LocalDateTime, modifier: Modifier = Modifier) {
    Box(
        modifier.semantics { contentDescription = tr("หน้าปัดนาฬิกาตอนนี้", "The watch face now") },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(170.dp)) { dial(shown, now.hour * 60 + now.minute) }
        Text("%02d:%02d".format(now.hour, now.minute), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

private fun DrawScope.dial(pieces: List<DialPiece>, minute: Int) {
    val r = size.minDimension / 2
    fun degrees(m: Float) = (minute + m) * .5f - 90
    fun at(radius: Float, degrees: Float) = Math.toRadians(degrees.toDouble()).let { center + Offset(cos(it).toFloat(), sin(it).toFloat()) * (radius * r) }
    fun line(from: Float, to: Float, degrees: Float, color: Color, width: Float) = drawLine(color, at(from, degrees), at(to, degrees), width * r)
    drawCircle(Color.Black, r)
    repeat(12) { line(.88f, .94f, it * 30f, Color.White, .02f) }
    fun ring(radius: Float) = Rect(center, radius * r)
    pieces.filter { !it.isLine }.forEach {
        val start = degrees(it.from)
        val sweep = (it.to - it.from) * .5f
        val slice = Path().apply {
            arcTo(ring(if (it.lane == 1) .59f else .86f), start, sweep, true)
            arcTo(ring(if (it.lane == 0) .6f else .33f), start + sweep, -sweep, false)
            close()
        }
        drawPath(slice, it.color)
        drawPath(slice, Color.Black, style = Stroke(.02f * r))
    }
    pieces.filter { it.isLine }.forEach { line(.33f, .86f, degrees((it.from + it.to) / 2), it.color, .03f) }
    drawCircle(Color.Black, .27f * r)
    drawCircle(Color.White, .27f * r, style = Stroke(.04f * r))
    line(.33f, .62f, minute * .5f - 90, HAND, .05f)
    line(.33f, .8f, minute * 6f - 90, HAND, .025f)
}

private val HAND = Color(0xFFFF1F4B)
