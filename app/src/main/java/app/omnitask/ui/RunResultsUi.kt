package app.omnitask.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.omnitask.data.RunLogSync
import app.omnitask.data.RunResults
import app.omnitask.model.FreeTime
import app.omnitask.model.RunStats
import app.omnitask.model.RunStats.Factor
import app.omnitask.model.RunStats.Kind
import app.omnitask.model.RunStats.Topic
import app.omnitask.model.tr
import app.omnitask.time.*
import kotlinx.datetime.LocalDate
import kotlin.math.hypot

/**
 * The owner's running results on the secretary's page, under the free time (Klui's OK of the mock, 2026-12-27): a strip
 * that says better, steady or worse, and opened, why, the last weeks topic by topic, what goes with pace, and the way
 * to hand it all to an AI. It only shows what [RunLogSync] wrote into the notes.
 */
@Composable
fun RunResultsPanel(vm: TaskViewModel, today: LocalDate, modifier: Modifier = Modifier, foot: Dp = 0.dp) {
    val app = LocalContext.current.applicationContext
    val control = rememberRunLogControl(app)
    // When it comes in sight and back from another app; again with a new day, the switch, and each time the watch's data came in.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.loadRunResults() }
    val cause = Triple(today, RunLogSync.on, RunLogSync.ended)
    var read by remember { mutableStateOf(cause) }
    LaunchedEffect(cause) { if (cause != read) { read = cause; vm.loadRunResults() } }
    RunResultsCards(vm.runResults, today, vm.runOpen, { vm.runOpen = it }, modifier, foot, { control.set(true) }) {
        RunLogState(app, control.ask, troubles = true)
    }
}

/** The strip and the panel for [read]; apart from the view model, so tests can draw it. [state]: what the owner has to do for the watch to be read. */
@Composable
fun RunResultsCards(
    read: RunResults.Read?, today: LocalDate, open: Boolean, onOpen: (Boolean) -> Unit, modifier: Modifier = Modifier, foot: Dp = 0.dp,
    onTurnOn: () -> Unit = {}, state: @Composable () -> Unit = {},
) {
    if (open && LocalPageOnScreen.current) BackHandler { onOpen(false) }
    val side = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
    val ok = read as? RunResults.Read.Ok
    val verdict = remember(ok, today) { ok?.let { RunStats.verdict(it.data, today) } }
    Column(if (open) modifier.verticalScroll(rememberScrollState()) else modifier) {
        Strip(read, verdict, today, open, side) { onOpen(!open) }
        if (!open) return@Column
        Column(side.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (read) {
                null -> Text(tr("กำลังอ่านโน้ตการวิ่ง", "Reading the run notes"), color = C.muted, fontSize = TS.body)
                RunResults.Read.Off -> TurnOn(onTurnOn)
                is RunResults.Read.Ok -> {
                    Column {
                        state()
                        read.problem?.let { Text(it, color = C.amber, fontSize = TS.body) }
                    }
                    verdict?.let { VerdictCard(read, it, today) }
                    Weeks(read, today)
                    Links(read.data, today)
                }
            }
        }
        Spacer(Modifier.height(foot + 12.dp))
    }
}

@Composable
private fun Modifier.card() = fillMaxWidth().clip(RoundedCornerShape(C.radius)).background(C.card).border(1.dp, C.cardBorder, RoundedCornerShape(C.radius))

private fun mark(k: Kind) = when (k) { Kind.BETTER -> "▲"; Kind.SAME -> "●"; Kind.WORSE -> "▼"; Kind.UNKNOWN -> "?" }

private fun color(k: Kind): Color = when (k) { Kind.BETTER -> C.lime; Kind.WORSE -> C.red; else -> C.muted }

@Composable
private fun Strip(read: RunResults.Read?, verdict: RunStats.Verdict?, today: LocalDate, open: Boolean, modifier: Modifier, onClick: () -> Unit) {
    // While typing, one line is enough: the chat needs the room.
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Row(modifier.card().clickable(onClick = onClick).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("วิ่ง", "Running"), color = C.text, fontSize = TS.stat, fontWeight = FontWeight.SemiBold)
                if (!open) {
                    if (verdict != null) Text("${mark(verdict.kind)} ${RunStats.name(verdict.kind)}", color = color(verdict.kind), fontSize = TS.body)
                    else if (read == RunResults.Read.Off) Text(tr("ยังไม่ได้เปิดอ่านจากนาฬิกา", "Not reading the watch yet"), color = C.muted, fontSize = TS.body)
                }
            }
            if (!open && !typing && read is RunResults.Read.Ok) {
                val week = RunStats.weeks(today).last()
                RunStats.value(read.data, Topic.DISTANCE, week, today)?.let { km ->
                    val plan = read.plan[week]
                    Text(
                        if (plan == null) tr("สัปดาห์นี้ ${RunStats.km(km)} กม.", "This week ${RunStats.km(km)} km")
                        else tr("สัปดาห์นี้ ${RunStats.km(km)} จากแผน ${RunStats.km(plan)} กม.", "This week ${RunStats.km(km)} of ${RunStats.km(plan)} km planned"),
                        color = C.muted, fontSize = TS.caption,
                    )
                }
            }
        }
        Text(if (open) tr("พับ", "Fold") else tr("ดูเพิ่ม", "More"), Modifier.padding(start = 8.dp), color = C.accentText, fontSize = TS.body)
    }
}

@Composable
private fun TurnOn(onTurnOn: () -> Unit) = Column(Modifier.card().padding(14.dp)) {
    Text(tr("ยังไม่ได้อ่านจากนาฬิกา", "The watch is not read yet"), color = C.text, fontSize = TS.title, fontWeight = FontWeight.SemiBold)
    Text(
        tr("เปิดครั้งเดียว แล้ว Omni จะเก็บการวิ่ง การนอน และน้ำหนักให้เอง", "Turn it on once, and Omni keeps your runs, sleep and weight by itself"),
        Modifier.padding(top = 6.dp, bottom = 14.dp), color = C.text2, fontSize = TS.body,
    )
    PrimaryButton(tr("เปิดบันทึกการวิ่งจากนาฬิกา", "Log runs from the watch"), onTurnOn, Modifier.fillMaxWidth())
}

@Composable
private fun VerdictCard(read: RunResults.Read.Ok, v: RunStats.Verdict, today: LocalDate) {
    var sending by rememberSaveable { mutableStateOf(false) }
    if (sending) RunSendSheet(read, today) { sending = false }
    Column(Modifier.card().padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(mark(v.kind), color = color(v.kind), fontSize = TS.stat, fontWeight = FontWeight.SemiBold)
            Text(RunStats.name(v.kind), color = C.text, fontSize = TS.stat, fontWeight = FontWeight.SemiBold)
        }
        Text(v.why, color = C.text, fontSize = TS.body)
        v.note?.let { Text(it, color = C.muted, fontSize = TS.caption) }
        if (v.kind != Kind.UNKNOWN) Text(tr("2 สัปดาห์ล่าสุด เทียบ 4 สัปดาห์ก่อนหน้า", "The last 2 weeks with the 4 before"), color = C.muted, fontSize = TS.caption)
        if (!read.data.isEmpty) GhostButton(tr("ส่งข้อมูลให้ AI", "Send to an AI"), { sending = true }, Modifier.fillMaxWidth().padding(top = 10.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Chips(all: List<T>, on: T, name: (T) -> String, onPick: (T) -> Unit) = FlowRow(
    Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    all.forEach { t ->
        val shape = RoundedCornerShape(12.dp)
        Box(
            Modifier.height(44.dp).clip(shape).background(if (t == on) C.accent else C.card).border(1.dp, if (t == on) C.accent else C.control, shape)
                .clickable { onPick(t) }.semantics { selected = t == on }.padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) { Text(name(t), color = if (t == on) C.onAccent else C.text, fontSize = TS.body, maxLines = 1) }
    }
}

// ---- week by week

private fun title(t: Topic) = when (t) {
    Topic.SPEED -> tr("ความเร็วที่ชีพจร 130", "Pace at a heart rate of 130")
    Topic.DISTANCE -> tr("ระยะต่อสัปดาห์", "Distance a week")
    Topic.SLEEP -> tr("การนอนก่อนวิ่ง", "Sleep before runs")
    Topic.RESTING -> tr("ชีพจรพัก", "Resting heart rate")
    Topic.WEIGHT -> tr("น้ำหนักเฉลี่ย", "Average weight")
    Topic.FAT -> tr("ไขมันจากนาฬิกา", "Body fat by the watch")
}

/** [now]: this week's value. */
private fun hint(t: Topic, empty: Boolean, now: Double?) = when (t) {
    Topic.SPEED -> if (empty) tr("ยังไม่มีวิ่งเบาที่มีทั้งระยะและชีพจร (เฉลี่ยไม่เกิน ${RunStats.EASY_HR}) และยาว 1 กม. ขึ้นไป", "No easy run yet with both distance and heart rate (average up to ${RunStats.EASY_HR}), 1 km or longer") else tr("เส้นขึ้น = เร็วขึ้นที่ชีพจรเท่าเดิม", "Line up = faster at the same heart rate")
    Topic.DISTANCE -> if (now == null) tr("ระยะของสัปดาห์นี้ยังไม่รู้ เพราะข้อมูลไม่ครบ", "This week's distance is not known: something is missing") else if (now == 0.0) tr("สัปดาห์นี้ยังไม่ได้วิ่ง", "No run yet this week") else tr("แท่งสีอ่อนกว่าคือสัปดาห์นี้ ยังไม่จบ", "The fainter bar is this week, not over yet")
    Topic.SLEEP -> tr("รวม 24 ชม. ก่อนวิ่ง นับงีบหลังเวรดึกด้วย", "The 24 h before a run, naps after a night shift counted")
    Topic.RESTING -> if (empty) tr("ยังไม่มีค่านี้ Samsung อาจไม่ส่งให้แอปอื่น", "None so far: Samsung may not hand it to other apps") else tr("ค่าเฉลี่ยรายสัปดาห์ ยิ่งต่ำมักยิ่งฟื้นตัวดี", "Weekly average: lower is mostly better rested")
    Topic.WEIGHT -> tr("ใช้ค่าเฉลี่ยรายสัปดาห์ เพราะแต่ละวันแกว่ง", "Weekly averages, since single days swing")
    Topic.FAT -> tr("ดูแนวโน้มเท่านั้น อย่าเทียบกับเครื่องที่โรงพยาบาล", "Only for the trend: not to compare with the hospital's machine")
}

/** The number over a point of the chart. */
private fun short(t: Topic, x: Double) = when (t) {
    Topic.SPEED -> RunStats.clock(x)
    Topic.DISTANCE -> RunStats.km(x)
    Topic.SLEEP -> RunStats.one(x / 60)
    Topic.RESTING -> RunStats.km(kotlin.math.round(x))
    Topic.WEIGHT, Topic.FAT -> RunStats.one(x)
}

@Composable
private fun Weeks(read: RunResults.Read.Ok, today: LocalDate) {
    var topic by rememberSaveable { mutableStateOf(Topic.SPEED) }
    var picked by rememberSaveable(topic) { mutableStateOf<Int?>(null) }
    val weeks = remember(today) { RunStats.weeks(today) }
    val values = remember(read, topic, today) { weeks.map { RunStats.value(read.data, topic, it, today) } }
    val last = values.indexOfLast { it != null }
    val at = picked?.takeIf { values.getOrNull(it) != null } ?: last
    Chips(Topic.entries, topic, RunStats::name) { topic = it }
    Column(Modifier.card().padding(14.dp)) {
        Text(title(topic), color = C.muted, fontSize = TS.caption)
        if (at < 0) Text(tr("ไม่มีข้อมูล", "No data"), Modifier.fillMaxWidth().padding(vertical = 28.dp), color = C.muted, fontSize = TS.body, textAlign = TextAlign.Center)
        else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(RunStats.say(topic, values[at]!!), color = C.text, fontSize = TS.stat, fontWeight = FontWeight.SemiBold)
                Column(horizontalAlignment = Alignment.End) {
                    Text(tr("สัปดาห์ ", "Week of ") + FreeTime.dateName(weeks[at]), color = C.muted, fontSize = TS.caption)
                    if (topic == Topic.DISTANCE) read.plan[weeks[at]]?.let { Text(tr("แผน ${RunStats.km(it)} กม.", "Plan ${RunStats.km(it)} km"), color = C.muted, fontSize = TS.caption) }
                }
            }
            WeekChart(topic, weeks, values, at) { picked = it }
        }
        // With notes that could not be read, that is the reason, not the runs or the watch.
        val gap = if (at < 0) read.data.gap(weeks.first(), today) else null
        Text(gap ?: hint(topic, at < 0, values.last()), Modifier.padding(top = 6.dp), color = C.muted, fontSize = TS.caption)
    }
}

@Composable
private fun chartText(color: Color): TextStyle = LocalTextStyle.current.copy(color = color, fontSize = TS.micro)

/** Draws [text] with its middle at [x] and its top at [y], never past the sides. */
private fun DrawScope.word(m: TextMeasurer, text: String, style: TextStyle, x: Float, y: Float) {
    val l = m.measure(text, style, softWrap = false, maxLines = 1)
    drawText(l, topLeft = Offset((x - l.size.width / 2f).coerceIn(0f, maxOf(0f, size.width - l.size.width)), y))
}

@Composable
private fun WeekChart(topic: Topic, weeks: List<LocalDate>, values: List<Double?>, at: Int, onPick: (Int) -> Unit) {
    val measure = rememberTextMeasurer()
    val pick by rememberUpdatedState(onPick)
    val ink = chartText(C.text)
    val dim = chartText(C.muted)
    val line = C.accent
    val chosen = C.text
    val base = C.control
    val surface = C.card
    val told = weeks.indices.joinToString(", ") { i -> FreeTime.dateName(weeks[i]) + " " + (values[i]?.let { RunStats.say(topic, it) } ?: tr("ไม่มีข้อมูล", "no data")) }
    val row = with(LocalDensity.current) { (TS.micro.toPx() * 1.6f).toDp() }
    Canvas(
        Modifier.fillMaxWidth().padding(top = 8.dp).height(110.dp + row * 2).semantics { contentDescription = told }
            .pointerInput(values) { detectTapGestures { p -> (p.x / (size.width / weeks.size.toFloat())).toInt().coerceIn(weeks.indices).let { if (values[it] != null) pick(it) } } },
    ) {
        val step = size.width / weeks.size
        val floor = size.height - row.toPx()
        val top = row.toPx() + 8.dp.toPx()
        fun x(i: Int) = step * (i + 0.5f)
        val known = values.filterNotNull()
        val bars = topic == Topic.DISTANCE
        val low = if (bars) 0.0 else known.min()
        val span = known.max() - low
        // Points keep off the floor; bars stand on it.
        val bottom = if (bars) floor else floor - 12.dp.toPx()
        fun y(v: Double): Float {
            val up = if (span == 0.0) (if (bars) 0.0 else 0.5) else (v - low) / span
            // A pace is better the lower it is, so fewer seconds stand higher.
            return bottom - (bottom - top) * (if (topic == Topic.SPEED && span > 0) 1 - up else up).toFloat()
        }
        drawLine(base, Offset(0f, floor), Offset(size.width, floor), 1.dp.toPx())
        if (bars) values.forEachIndexed { i, v ->
            if (v == null || v == 0.0) return@forEachIndexed
            val half = 10.dp.toPx()
            val r = CornerRadius(4.dp.toPx())
            val fill = if (i == at) chosen else line
            drawPath(Path().apply { addRoundRect(RoundRect(Rect(x(i) - half, y(v), x(i) + half, floor), topLeft = r, topRight = r)) }, if (i == weeks.lastIndex) fill.copy(alpha = 0.55f) else fill)
        } else {
            val dots = values.mapIndexedNotNull { i, v -> v?.let { i to Offset(x(i), y(it)) } }
            dots.zipWithNext { (_, a), (_, b) -> drawLine(line, a, b, 2.dp.toPx()) }
            dots.forEach { (i, p) ->
                val r = if (i == at) 6.5.dp else 4.5.dp
                drawCircle(surface, (r + 2.dp).toPx(), p)
                drawCircle(if (i == at) chosen else line, r.toPx(), p)
            }
        }
        val first = values.indexOfFirst { it != null }
        val last = values.indexOfLast { it != null }
        values.forEachIndexed { i, v ->
            // Neighbours' numbers would touch: only the first, the last and the chosen are written.
            if (v != null && (i == at || (i == first && at != first + 1) || (i == last && at != last - 1))) word(measure, short(topic, v), ink, x(i), y(v) - row.toPx() - 6.dp.toPx())
            if ((weeks.lastIndex - i) % 2 == 0) word(measure, FreeTime.dateName(weeks[i]), dim, x(i), floor + 2.dp.toPx())
        }
    }
}

// ---- what goes with pace

@Composable
private fun Links(data: RunStats.Data, today: LocalDate) {
    var factor by rememberSaveable { mutableStateOf(Factor.SLEEP) }
    val link = remember(data, factor, today) { RunStats.link(data, factor, today) }
    var picked by remember(link) { mutableStateOf<Int?>(null) }
    Text(tr("อะไรไปด้วยกันกับความเร็ว", "What goes with pace"), Modifier.padding(top = 8.dp), color = C.text, fontSize = TS.title, fontWeight = FontWeight.SemiBold)
    Chips(Factor.entries, factor, RunStats::name) { factor = it }
    Column(Modifier.card().padding(14.dp)) {
        Text(
            link.title, color = when { link.good == true -> C.lime; link.good == false || link.unsure -> C.amber; else -> C.muted },
            fontSize = TS.title, fontWeight = FontWeight.SemiBold,
        )
        if (link.dots.isNotEmpty()) {
            Scatter(factor, link.dots, picked) { picked = it }
            val dot = picked?.let { link.dots.getOrNull(it) }
            Text(
                if (dot == null) tr("1 จุด = วิ่งเบา 1 ครั้งใน ${RunStats.LINK_WEEKS} สัปดาห์ล่าสุด แตะดูได้", "A dot is one easy run of the last ${RunStats.LINK_WEEKS} weeks: tap one")
                else "${FreeTime.dateName(dot.day)}: ${RunStats.name(factor)} ${RunStats.say(factor, dot.x)} " + tr("เทียบที่ชีพจร 130 ได้ ", "at a heart rate of 130, ") + RunStats.say(Topic.SPEED, dot.pace),
                Modifier.padding(top = 4.dp), color = C.muted, fontSize = TS.caption,
            )
        }
        if (link.more != null) Text(tr("ความเร็วเฉลี่ยต่อกม. ที่ชีพจร 130", "Average pace a km at a heart rate of 130"), Modifier.padding(top = 10.dp), color = C.muted, fontSize = TS.caption)
        listOfNotNull(link.more, link.less).forEach { s ->
            Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(s.name + tr(" (${s.runs} ครั้ง)", " (${s.runs} runs)"), Modifier.weight(1f), color = C.text, fontSize = TS.body)
                Text(RunStats.clock(s.pace), Modifier.padding(start = 8.dp), color = C.text, fontSize = TS.body, fontWeight = FontWeight.SemiBold)
            }
        }
        Text(link.why, Modifier.padding(top = 8.dp), color = C.muted, fontSize = TS.caption)
    }
}

@Composable
private fun Scatter(factor: Factor, dots: List<RunStats.Dot>, picked: Int?, onPick: (Int) -> Unit) {
    val measure = rememberTextMeasurer()
    val pick by rememberUpdatedState(onPick)
    val dim = chartText(C.muted)
    val fill = C.accent
    val chosen = C.text
    val base = C.control
    val surface = C.card
    val said = RunStats.name(factor) + tr(" เทียบกับความเร็ว ${dots.size} ครั้ง", " against pace, ${dots.size} runs")
    val row = with(LocalDensity.current) { (TS.micro.toPx() * 1.6f).toDp() }
    val fast = tr("เร็ว", "Fast")
    val slow = tr("ช้า", "Slow")
    val left = with(LocalDensity.current) { maxOf(measure.measure(fast, dim).size.width, measure.measure(slow, dim).size.width).toDp() + 14.dp }
    val lowX = dots.minOf { it.x }
    val highX = dots.maxOf { it.x }
    val lowY = dots.minOf { it.pace }
    val highY = dots.maxOf { it.pace }
    fun place(d: RunStats.Dot, width: Float, floor: Float, start: Float, edge: Float): Offset {
        val x = if (highX == lowX) 0.5 else (d.x - lowX) / (highX - lowX)
        val y = if (highY == lowY) 0.5 else (d.pace - lowY) / (highY - lowY)
        return Offset(start + edge + (width - start - edge * 2) * x.toFloat(), edge + (floor - edge * 2) * y.toFloat())
    }
    Canvas(
        Modifier.fillMaxWidth().padding(top = 8.dp).height(120.dp + row).semantics { contentDescription = said }
            .pointerInput(dots) {
                detectTapGestures { p ->
                    val near = dots.indices.minByOrNull { i -> place(dots[i], size.width.toFloat(), size.height - row.toPx(), left.toPx(), 12.dp.toPx()).let { hypot(it.x - p.x, it.y - p.y) } }
                    if (near != null && place(dots[near], size.width.toFloat(), size.height - row.toPx(), left.toPx(), 12.dp.toPx()).let { hypot(it.x - p.x, it.y - p.y) } <= 28.dp.toPx()) pick(near)
                }
            },
    ) {
        val floor = size.height - row.toPx()
        drawLine(base, Offset(left.toPx(), floor), Offset(size.width, floor), 1.dp.toPx())
        drawText(measure.measure(fast, dim), topLeft = Offset(0f, 0f))
        measure.measure(slow, dim).let { drawText(it, topLeft = Offset(0f, floor - it.size.height)) }
        drawText(measure.measure(RunStats.say(factor, lowX), dim), topLeft = Offset(left.toPx(), floor + 2.dp.toPx()))
        if (highX > lowX) measure.measure(RunStats.say(factor, highX), dim).let { drawText(it, topLeft = Offset(size.width - it.size.width, floor + 2.dp.toPx())) }
        // The chosen one is drawn last, over its neighbours.
        dots.indices.sortedBy { it == picked }.forEach { i ->
            val p = place(dots[i], size.width, floor, left.toPx(), 12.dp.toPx())
            val r = if (i == picked) 7.dp else 5.dp
            drawCircle(surface, (r + 2.dp).toPx(), p)
            drawCircle(if (i == picked) chosen else fill, r.toPx(), p)
        }
    }
}

// ---- to an AI

@Composable
private fun RunSendSheet(read: RunResults.Read.Ok, today: LocalDate, onDismiss: () -> Unit) {
    var all by rememberSaveable { mutableStateOf(false) }
    val text = remember(read, today, all) { RunStats.markdown(read.data, today, all, read.problem) }
    SheetFrame(onDismiss) {
        Text(tr("ส่งข้อมูลการวิ่ง", "Send the running data"), color = C.text, fontSize = TS.title, fontWeight = FontWeight.SemiBold)
        Column(Modifier.padding(vertical = 10.dp)) { Chips(listOf(false, true), all, { if (it) tr("ทั้งหมด", "All") else tr("4 สัปดาห์", "4 weeks") }) { all = it } }
        SendToAi("Run $today.md", tr("ส่งข้อมูลการวิ่งเป็น Markdown", "Send the running data as Markdown")) { text }
        Text(
            text, Modifier.padding(top = 10.dp).fillMaxWidth().heightIn(max = 190.dp).clip(RoundedCornerShape(10.dp)).background(C.sunken).verticalScroll(rememberScrollState()).padding(10.dp),
            color = C.text2, fontSize = TS.caption,
        )
    }
}
