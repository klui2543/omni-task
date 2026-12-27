package app.omnitask.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.omnitask.data.FreeTimeSource
import app.omnitask.data.FreeTimeSource.Partner
import app.omnitask.data.RunAdvice
import app.omnitask.data.RunLogSync
import app.omnitask.model.Countdown
import app.omnitask.model.FreeTime
import app.omnitask.model.FreeTime.Fit
import app.omnitask.model.FreeTime.Kind
import app.omnitask.model.Planner
import app.omnitask.model.RunSuggest
import app.omnitask.model.tr
import app.omnitask.time.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

/**
 * The owner's free time on top of the secretary's page (specs/free-time, the mock of 2026-12-22 with its first
 * colours): a strip that says how long it is free now, and opened, the day, the week and the month. Every colour is
 * named, in the bars and in the key under them. It only shows: nothing here writes to the calendar or the notes.
 */
@Composable
fun FreeTimePanel(state: UiState, vm: TaskViewModel, modifier: Modifier = Modifier, foot: Dp = 0.dp) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    // Back from another app or a night's sleep: the time is now's at once, not at the next minute.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { now = LocalDateTime.now(); vm.loadFreeTime(); if (vm.freeOpen) vm.loadRunAdvice() }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60_000L - System.currentTimeMillis() % 60_000L + 50L)
            now = LocalDateTime.now()
        }
    }
    // Read again with whatever it is made from: the calendars, the days off, the profile, an event marked free, a new day,
    // the watch's sleeps, a calendar's label (it says whose calendar it is).
    // "วันนี้หยุด" held on the punch reminder since.
    val dayOffs = app.omnitask.notify.PunchStore.state(androidx.compose.ui.platform.LocalContext.current).offDays()
    LaunchedEffect(CalendarStyles.others(), CalendarStyles.partners(), state.events, state.calendars, state.daysOff, state.profile, state.dayFill.freeEvents, now.date, RunLogSync.sleepsKept, dayOffs) { vm.loadFreeTime() }
    // Only for the open panel: it reads the plan and the run notes as well.
    LaunchedEffect(vm.freeOpen, state.events, state.calendars, state.daysOff, state.profile, state.dayFill.freeEvents, now.date, RunLogSync.on, RunLogSync.ended, dayOffs) { if (vm.freeOpen) vm.loadRunAdvice() }
    FreeTimeCards(vm.freeTime, now, vm.freeOpen, { vm.freeOpen = it; if (!it) vm.freeAsks = false }, modifier, foot, vm.freeAsks, { vm.freeAsks = it }, vm::answerPartner, vm.runAdvice)
}

/** The strip and the panel for [read] at [now]; apart from the view model, so tests can draw it. */
@Composable
fun FreeTimeCards(
    read: FreeTimeSource.Read?, now: LocalDateTime, open: Boolean, onOpen: (Boolean) -> Unit, modifier: Modifier = Modifier, foot: Dp = 0.dp,
    asksOpen: Boolean = false, onAsks: (Boolean) -> Unit = {}, onAnswer: (String, Boolean?) -> Unit = { _, _ -> },
    run: RunAdvice.Read? = null,
) {
    val side = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
    when (read) {
        null -> if (open) Reading(side)
        FreeTimeSource.Read.NoCalendar -> {
            // Nothing to open: the chat stays in its place.
            LaunchedEffect(open) { if (open) onOpen(false) }
            Text(
                tr("อ่านปฏิทินไม่ได้ จึงบอกเวลาว่างไม่ได้ ลองเปิดสิทธิ์ปฏิทินในตั้งค่า", "The calendar could not be read, so the free time is not known. Check the calendar permission in Settings"),
                side.fillMaxWidth().card().padding(12.dp), color = C.amber, fontSize = TS.body,
            )
        }
        is FreeTimeSource.Read.Ok -> {
            val state = remember(read, now) { FreeTime.now(read.days, now) }
            // Just past midnight the days still start with yesterday, until they are read again.
            if (state == null) { if (open) Reading(side); return }
            if (open && LocalPageOnScreen.current) BackHandler { onOpen(false) }
            Column(if (open) modifier.verticalScroll(rememberScrollState()) else modifier) {
                Strip(state, open, side) { onOpen(!open) }
                if (open) Panel(read, state, now, run, side, asksOpen, onAsks, onAnswer)
                if (open) Spacer(Modifier.height(foot))
            }
        }
    }
}

@Composable
private fun Reading(modifier: Modifier) = Text(tr("กำลังอ่านปฏิทิน", "Reading the calendar"), modifier.padding(vertical = 8.dp), color = C.muted, fontSize = TS.body)

@Composable
private fun Modifier.card() = clip(RoundedCornerShape(C.radius)).background(C.card).border(1.dp, C.cardBorder, RoundedCornerShape(C.radius))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Strip(n: FreeTime.Now, open: Boolean, modifier: Modifier, onClick: () -> Unit) {
    // While typing, one line is enough: the chat needs the room.
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Column(modifier.fillMaxWidth().card().clickable(onClick = onClick).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(FreeTime.headline(n), color = if (n.free) C.freeTime.text else C.text, fontSize = TS.stat, fontWeight = FontWeight.SemiBold)
                Text(FreeTime.detail(n), Modifier.align(Alignment.CenterVertically), color = C.muted, fontSize = TS.body)
            }
            Text(if (open) tr("พับ", "Fold") else tr("ดูเพิ่ม", "More"), Modifier.padding(start = 8.dp), color = C.accentText, fontSize = TS.body)
        }
        val bar = n.bar
        if (!open && !typing && bar.isNotEmpty()) {
            Bar(bar)
            Ends(FreeTime.hm(bar.first().from), FreeTime.hm(bar.last().to))
            // A stretch without its word in it gets its name here, so no colour is left to guess.
            val whole = bar.sumOf { it.to - it.from }
            val told = bar.filter { fits(it, whole) && FreeTime.short(it.kind).isNotEmpty() }.map { it.kind }.toSet()
            val untold = bar.map { it.kind }.distinct() - told
            if (untold.isNotEmpty()) Marks { untold.forEach { k -> Mark({ Fill(k, it) }, FreeTime.name(k)) } }
        }
    }
}

@Composable
private fun Ends(vararg at: String) = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    at.forEach { Text(it, color = C.muted, fontSize = TS.micro) }
}

private fun color(kind: Kind): Color = when (kind) {
    Kind.FREE -> C.freeTime.free
    Kind.JOB -> C.freeTime.job
    Kind.SHIFT -> C.freeTime.shift
    Kind.EVENT -> C.freeTime.event
    Kind.NAP -> C.freeTime.nap
    Kind.REST, Kind.NIGHT, Kind.PAST -> C.freeTime.rest
}

/** A stretch in its colour; the watch's sleep is striped, so it does not read as something in the calendar. */
@Composable
private fun Fill(kind: Kind, modifier: Modifier) {
    if (kind != Kind.NAP) { Box(modifier.background(color(kind))); return }
    val base = C.freeTime.rest
    val stripe = C.freeTime.nap
    Canvas(modifier.clipToBounds().background(base)) {
        val step = 7.dp.toPx()
        var x = -size.height
        while (x < size.width) {
            drawLine(stripe, Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = step / 2)
            x += step
        }
    }
}

/** Under a day's bar: a line where the partner is free too, said in words to a screen reader. */
@Composable
private fun DayBar(d: FreeTime.Day, modifier: Modifier = Modifier, height: Int = 26) = Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
    Bar(FreeTime.bar(d), height = height)
    if (d.both.isNotEmpty()) {
        val line = C.freeTime.both
        val spoken = together(d)
        Canvas(Modifier.fillMaxWidth().height(4.dp).semantics { contentDescription = spoken }) {
            val whole = (FreeTime.BAR_TO - FreeTime.BAR_FROM).toFloat()
            d.both.forEach { s ->
                val a = (maxOf(s.from, FreeTime.BAR_FROM) - FreeTime.BAR_FROM) / whole * size.width
                val b = (minOf(s.to, FreeTime.BAR_TO) - FreeTime.BAR_FROM) / whole * size.width
                if (b > a) drawRoundRect(line, Offset(a, 0f), Size(b - a, size.height), CornerRadius(size.height / 2))
            }
        }
    }
}

private fun together(d: FreeTime.Day, within: FreeTime.Span? = null) =
    tr("แฟนว่างด้วย ", "Partner free too ") + d.both.filter { within == null || it.from >= within.from && it.to <= within.to }.joinToString(", ", transform = ::span)

@Composable
private fun Together(text: String) = Text(text, color = C.freeTime.both, fontSize = TS.caption)

@Composable
private fun TogetherMark(text: String = tr("แฟนว่างด้วย", "Partner free too")) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(width = 11.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(C.freeTime.both))
    Text(text, Modifier.padding(start = 5.dp), color = C.text2, fontSize = TS.caption)
}

/** Whether the word for [p] fits in it, in a bar of [whole] minutes. */
private fun fits(p: FreeTime.Piece, whole: Int) = (p.to - p.from) * 100 >= whole * 14

/** A day as one bar; a stretch says what it is when the word fits. */
@Composable
private fun Bar(pieces: List<FreeTime.Piece>, modifier: Modifier = Modifier, height: Int = 26) {
    Row(modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(7.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        val whole = pieces.sumOf { it.to - it.from }
        pieces.forEach { p ->
            Box(Modifier.weight((p.to - p.from).toFloat()).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Fill(p.kind, Modifier.fillMaxSize())
                val label = FreeTime.short(p.kind)
                if (label.isNotEmpty() && fits(p, whole)) Text(
                    label, color = if (p.kind == Kind.FREE) C.freeTime.onFree else C.freeTime.on, fontSize = TS.micro, maxLines = 1,
                    fontWeight = if (p.kind == Kind.FREE) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}

@Composable
private fun Mark(fill: @Composable (Modifier) -> Unit, text: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    fill(Modifier.size(11.dp).clip(RoundedCornerShape(3.dp)))
    Text(text, Modifier.padding(start = 5.dp), color = C.text2, fontSize = TS.caption)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Marks(content: @Composable () -> Unit) =
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }

/** Names every colour the bars of [days] show, and no other. */
@Composable
private fun Key(days: List<FreeTime.Day>) {
    val shown = remember(days) { days.flatMap { FreeTime.bar(it) }.map { it.kind }.toSet() }
    Marks {
        listOf(Kind.FREE, Kind.JOB, Kind.SHIFT, Kind.NAP, Kind.EVENT).filter { it in shown }.forEach { k -> Mark({ Fill(k, it) }, FreeTime.name(k)) }
        // One grey for both.
        val rest = when {
            Kind.PAST in shown && Kind.REST in shown -> tr("ผ่านแล้ว หรือไม่นับว่าง", "Past, or not counted as free")
            Kind.PAST in shown -> FreeTime.name(Kind.PAST)
            else -> FreeTime.name(Kind.REST)
        }
        if (Kind.PAST in shown || Kind.REST in shown) Mark({ Fill(Kind.REST, it) }, rest)
        if (days.any { it.both.isNotEmpty() }) TogetherMark()
    }
}

private enum class View { DAY, WEEK, MONTH }

@Composable
private fun Panel(read: FreeTimeSource.Read.Ok, n: FreeTime.Now, now: LocalDateTime, run: RunAdvice.Read?, modifier: Modifier, asksOpen: Boolean, onAsks: (Boolean) -> Unit, onAnswer: (String, Boolean?) -> Unit) {
    var view by rememberSaveable { mutableStateOf(View.DAY) }
    var day by rememberSaveable { mutableIntStateOf(0) }
    var week by rememberSaveable { mutableIntStateOf(0) }
    var month by rememberSaveable { mutableIntStateOf(0) }
    val today = n.day.date
    // Today first, with what is past left out.
    val days = remember(read, n) { read.days.filter { it.date >= today }.map { if (it.date == today) it.from(n.at) else it } }
    val open = { d: FreeTime.Day -> day = days.indexOf(d).coerceAtLeast(0); view = View.DAY }
    Column(modifier.fillMaxWidth().card().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.raised).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(View.DAY to tr("วัน", "Day"), View.WEEK to tr("สัปดาห์", "Week"), View.MONTH to tr("เดือน", "Month")).forEach { (v, name) ->
                val on = v == view
                Box(
                    Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(9.dp)).background(if (on) C.accent else Color.Transparent)
                        .semantics { selected = on }.clickable { view = v },
                    contentAlignment = Alignment.Center,
                ) { Text(name, color = if (on) C.onAccent else C.text2, fontSize = TS.body, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal) }
            }
        }
        if (run != null) RunCard(run, now)
        val asks = remember(days) { FreeTime.asks(days) }
        if (asks.isNotEmpty()) Asks(asks, asksOpen, onAsks, onAnswer)
        when (view) {
            View.DAY -> {
                val i = day.coerceIn(0, days.lastIndex)
                DayView(days[i], today, i > 0, i < days.lastIndex) { day = i + it }
            }
            View.WEEK -> {
                val from = week.coerceIn(0, days.lastIndex / 7)
                WeekView(days.drop(from * 7).take(7), today, read.partner == Partner.READ, from > 0, (from + 1) * 7 <= days.lastIndex, { week = from + it }, open)
            }
            View.MONTH -> {
                val first = LocalDate(today.year, today.monthNumber, 1).plusMonths(month.toLong())
                MonthView(first, days.filter { it.date.year == first.year && it.date.monthNumber == first.monthNumber }, today, read.partner == Partner.READ, month > 0, month < 1, { month += it }, open)
            }
        }
        if (read.noHolidays) Note(tr("เครื่องนี้ไม่มีปฏิทินวันหยุด จึงนับงานประจำทุกวันจันทร์ถึงศุกร์", "This phone has no holiday calendar, so the day job is counted every weekday"))
        when (read.partner) {
            Partner.READ -> {}
            Partner.UNREAD -> Note(tr("อ่านปฏิทินของแฟนไม่ได้ จึงไม่รู้ว่าว่างตรงกันเมื่อไร ลองเปิดปฏิทินนั้นและการซิงก์ในแอปปฏิทิน และเปิด อ่านปฏิทินจาก Google ตรง ในตั้งค่า", "Your partner's calendar could not be read, so shared free time is not known. Check that it is shown and synced in the calendar app, and that Read calendars straight from Google is on in Settings"))
            Partner.NONE -> Text(tr("ถ้าอยากเห็นช่วงที่แฟนว่างด้วย ให้แตะวงกลมสีหน้าปฏิทินของแฟนในตั้งค่า แล้วเปิด ปฏิทินของแฟน", "To see when your partner is free too, tap the colour circle of their calendar in Settings and switch on My partner's calendar"), color = C.muted, fontSize = TS.caption)
        }
    }
}

/**
 * When to train next (Klui's pick ข, 2026-12-26, and "Do it", 2026-12-28): the next session with why it is there, the two
 * after it, and how the week stands. A suggestion only: nothing here writes to the calendar.
 */
@Composable
private fun RunCard(run: RunAdvice.Read, now: LocalDateTime) {
    val shape = RoundedCornerShape(12.dp)
    @Composable
    fun box(content: @Composable () -> Unit) = Column(
        Modifier.fillMaxWidth().clip(shape).background(C.amberSoft).border(1.dp, C.amber, shape).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) { content() }
    when (run) {
        RunAdvice.Read.Reading -> box { Text(tr("กำลังดูเวลาซ้อมครั้งต่อไป", "Looking for the next session"), color = C.text2, fontSize = TS.body) }
        RunAdvice.Read.NoCalendar -> box { Text(tr("อ่านปฏิทินไม่ได้ จึงยังไม่แนะนำเวลาซ้อม", "The calendar could not be read, so no session is suggested"), color = C.text, fontSize = TS.body) }
        RunAdvice.Read.NoPlan -> box {
            Text(tr("อ่านแผนวิ่งไม่ได้ จึงยังไม่แนะนำเวลาซ้อม", "The running plan could not be read, so no session is suggested"), color = C.text, fontSize = TS.body)
            Text(tr("กด อัปเดตจาก Obsidian ในตั้งค่า ถ้ายังไม่ได้ ให้ดูโน้ต 10 Omni run numbers กับ 04 Long run table", "Tap Update from Obsidian in Settings; if that does not help, check the notes 10 Omni run numbers and 04 Long run table"), color = C.text2, fontSize = TS.caption)
        }
        is RunAdvice.Read.Ok -> {
            val advice = remember(run, now) { run.advice.from(now) }
            val today = now.date
            box {
                val next = advice.next
                if (next == null) Text(RunSuggest.nothing(advice, today), color = C.text, fontSize = TS.body)
                else {
                    Text(RunSuggest.lead(next), color = C.text2, fontSize = TS.caption)
                    Text(RunSuggest.whenText(next, today), color = C.amber, fontSize = TS.stat, fontWeight = FontWeight.SemiBold)
                    Text(RunSuggest.what(next), color = C.text, fontSize = TS.title, fontWeight = FontWeight.SemiBold)
                    Text(RunSuggest.why(next), color = C.text2, fontSize = TS.body)
                    RunSuggest.care(next, advice.slept)?.let { Text(it, color = C.text2, fontSize = TS.caption) }
                    advice.sessions.drop(1).take(2).forEach { s ->
                        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                            Text(RunSuggest.shortWhen(s), Modifier.width(118.dp), color = C.muted, fontSize = TS.body)
                            Text(RunSuggest.what(s), Modifier.weight(1f), color = C.text, fontSize = TS.body)
                        }
                    }
                    if (advice.sessions.take(3).any { !it.posted }) Text(tr("ตารางเวรยังออกไม่ครบ เวลาอาจเปลี่ยน", "Not all shifts are posted yet, so this may change"), Modifier.padding(top = 4.dp), color = C.amber, fontSize = TS.caption)
                }
                RunSuggest.target(advice)?.let { Text(it, Modifier.padding(top = 4.dp), color = C.text2, fontSize = TS.caption) }
                RunSuggest.missing(advice)?.let { Text(it, color = C.text2, fontSize = TS.caption) }
                if (advice.done == null && advice.week != null) Text(
                    if (run.counting) tr("ยังไม่ได้ข้อมูลวิ่งล่าสุดจากนาฬิกา จึงไม่รู้ว่าวิ่งแล้วกี่ครั้ง", "The watch's latest runs are not in yet, so the runs done are not known")
                    else tr("ยังไม่ได้เปิดบันทึกการวิ่งจากนาฬิกา จึงไม่รู้ว่าวิ่งแล้วกี่ครั้ง", "The watch's run log is off, so the runs done are not known"),
                    color = C.text2, fontSize = TS.caption,
                )
                run.planFrom?.let { Text(tr("อ่านแผนตอนนี้ไม่ได้ ใช้แผนที่อ่านไว้เมื่อ ${FreeTime.dateName(it)}", "The plan can't be read now; this is the one read on ${FreeTime.dateName(it)}"), color = C.amber, fontSize = TS.caption) }
            }
        }
    }
}

/**
 * The partner's all-day entries whose names do not say whether they take the day (owner's pick 1, 2026-12-23): one line
 * with how many wait, opened, each with yes and no; an answer can be changed.
 */
@Composable
private fun Asks(asks: List<FreeTime.Ask>, open: Boolean, onOpen: (Boolean) -> Unit, onAnswer: (String, Boolean?) -> Unit) {
    val waiting = asks.count { it.answer == null }
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).border(1.dp, if (waiting > 0) C.freeTime.both else C.cardBorder, shape).clickable { onOpen(!open) }
            .heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            if (waiting > 0) tr("แฟนมี $waiting รายการที่ไม่แน่ใจ", "Not sure about $waiting of your partner's entries") else tr("ตอบครบแล้ว", "All answered"),
            Modifier.weight(1f), color = C.text, fontSize = TS.body,
        )
        Text(if (open) tr("ปิด", "Close") else if (waiting > 0) tr("ตอบ", "Answer") else tr("ดู", "See"), Modifier.padding(start = 8.dp), color = C.freeTime.both, fontSize = TS.body)
    }
    if (open) asks.forEach { a ->
        val date = Planner.SHORT_DAYS[a.date.dayOfWeek.ordinal] + " " + FreeTime.dateName(a.date) +
            // One answer is for every day with this name, so they are told.
            if (a.more > 0) tr(" และอีก ${a.more} วัน", " and ${a.more} more days") else ""
        Column(Modifier.fillMaxWidth().clip(shape).background(C.bg).border(1.dp, C.cardBorder, shape).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (a.answer == null) {
                Text(a.title, color = C.text, fontSize = TS.body, fontWeight = FontWeight.SemiBold)
                Text(date + tr(" ทั้งวัน", ", all day"), color = C.muted, fontSize = TS.caption)
                Text(tr("แฟนไม่ว่างใช่ไหม", "Is your partner busy?"), color = C.text, fontSize = TS.body)
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AnswerButton(tr("ใช่ ไม่ว่าง", "Yes, busy"), C.freeTime.both, C.freeTime.onFree, Modifier.weight(1f)) { onAnswer(a.title, true) }
                    AnswerButton(tr("ไม่ใช่ ยังว่าง", "No, free"), C.raised, C.text, Modifier.weight(1f)) { onAnswer(a.title, false) }
                }
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(a.title, color = C.text, fontSize = TS.body)
                    Text(date + " " + if (a.answer == true) tr("แฟนไม่ว่าง", "busy") else tr("แฟนยังว่าง", "free"), color = if (a.answer == true) C.freeTime.both else C.muted, fontSize = TS.caption)
                }
                Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(10.dp)).clickable { onAnswer(a.title, null) }.padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
                    Text(tr("แก้", "Change"), color = C.accentText, fontSize = TS.body)
                }
            }
        }
    }
}

@Composable
private fun AnswerButton(text: String, back: Color, ink: Color, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(11.dp)).background(back).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, color = ink, fontSize = TS.body, fontWeight = FontWeight.SemiBold)
    }

@Composable
private fun Note(text: String) = Text(text, color = C.amber, fontSize = TS.caption)

@Composable
private fun Heading(title: String, back: Boolean, on: Boolean, go: (Int) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    @Composable
    fun arrow(sign: String, name: String, enabled: Boolean, step: Int) = Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(C.raised).clickable(enabled = enabled) { go(step) }.semantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) { Text(sign, color = if (enabled) C.text else C.control, fontSize = TS.stat) }
    arrow("‹", tr("ก่อนหน้า", "Earlier"), back, -1)
    Text(title, Modifier.weight(1f), color = C.text, fontSize = TS.title, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    arrow("›", tr("ถัดไป", "Later"), on, 1)
}

private fun color(fit: Fit): Color = when (fit) {
    Fit.DAY_OFF -> C.freeTime.text
    Fit.UNKNOWN -> C.amber
}

private fun span(s: FreeTime.Span) = FreeTime.hm(s.from) + tr(" ถึง ", " to ") + FreeTime.hm(s.to)

@Composable
private fun NotPosted(d: LocalDate) = Note(tr("ตารางเวรของวันที่ ${FreeTime.dateName(d)} ยังไม่ออก ตัวเลขยังไม่รวมเวร", "The shifts for ${FreeTime.dateName(d)} are not posted yet, so they are not counted"))

@Composable
private fun DayView(d: FreeTime.Day, today: LocalDate, back: Boolean, on: Boolean, go: (Int) -> Unit) {
    val name = FreeTime.dayName(d.date, today)
    Heading("$name ${FreeTime.dateName(d.date)}", back, on, go)
    val total = FreeTime.dur(d.total)
    Text(
        when {
            d.away != null -> d.away!!
            d.free.isEmpty() && d.gone > 0 -> tr("วันนี้ไม่มีช่วงว่างแล้ว", "No free time left today")
            d.free.isEmpty() -> tr("${name}เต็ม", "$name is full")
            d.free.size == 1 -> tr("ว่าง $total", "$total free")
            else -> tr("ว่าง ${d.free.size} ช่วง รวม $total", "${d.free.size} free stretches, $total in all")
        },
        color = if (d.free.isEmpty()) C.text else C.freeTime.text, fontSize = TS.stat, fontWeight = FontWeight.SemiBold,
    )
    if (!d.posted) NotPosted(d.date)
    DayBar(d)
    Ends(FreeTime.hm(FreeTime.BAR_FROM), FreeTime.hm((FreeTime.BAR_FROM + FreeTime.BAR_TO) / 2), FreeTime.hm(FreeTime.BAR_TO))
    Key(listOf(d))
    // The day in order: what takes time, the watch's sleep and the free stretches.
    val rows = buildList<Triple<Int, Int, @Composable () -> Unit>> {
        d.blocks.forEach { b -> add(Triple(b.from, b.to) { Line(if (b.allDay) tr("ทั้งวัน", "All day") else span(FreeTime.Span(b.from, b.to)), b.title) }) }
        d.pieces.filter { it.kind == FreeTime.Kind.NAP }.forEach { p -> add(Triple(p.from, p.to) { Line(span(FreeTime.Span(p.from, p.to)), tr("นอนชดเชย (จากนาฬิกา)", "Catch-up sleep (from the watch)")) }) }
        d.free.forEach { s -> add(Triple(s.from, s.to) { FreeSlot(d, s) }) }
    }.filter { it.second > d.gone }.sortedBy { it.first }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { rows.forEach { it.third() } }
    // What takes nothing off is told apart from what does ([FreeSlot]).
    val idle = d.theirs.filter { it.takes == false }
    if (idle.isNotEmpty()) Text(
        tr("แฟนมีรายการทั้งวัน: ", "Partner's all-day entries: ") + idle.joinToString(", ") { it.title } + tr(" (ไม่ได้หักเวลา)", " (not taken off)"),
        color = C.muted, fontSize = TS.caption, maxLines = 3, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun Line(time: String, title: String) = Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 5.dp)) {
    Text(time, Modifier.width(118.dp), color = C.muted, fontSize = TS.body)
    Text(title, Modifier.weight(1f), color = C.text2, fontSize = TS.body)
}

@Composable
private fun FreeSlot(d: FreeTime.Day, s: FreeTime.Span) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.freeTime.box).padding(horizontal = 12.dp, vertical = 10.dp)) {
        Row {
            Text(span(s), Modifier.weight(1f), color = C.text, fontSize = TS.title, fontWeight = FontWeight.SemiBold)
            Text(FreeTime.dur(s.len), color = C.freeTime.text, fontSize = TS.title, fontWeight = FontWeight.SemiBold)
        }
        FreeTime.fit(d)?.let { Text(FreeTime.name(it), color = color(it), fontSize = TS.caption) }
        val shared = d.both.any { it.from >= s.from && it.to <= s.to }
        if (shared) Together(together(d, s))
        val busy = d.theirs.filter { it.takes == true }
        val theirs = when {
            d.unsure -> tr("แฟน: ยังไม่แน่ใจ", "Partner: not sure yet")
            !shared && busy.isNotEmpty() -> tr("แฟนไม่ว่าง: ", "Partner busy: ") + busy.joinToString(", ") { it.title }
            else -> null
        }
        if (theirs != null) Text(theirs, color = C.muted, fontSize = TS.caption, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }

@Composable
private fun PickBox(title: String, big: String, content: @Composable () -> Unit) =
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.freeTime.box).padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, color = C.text2, fontSize = TS.caption)
        Text(big, color = C.freeTime.text, fontSize = TS.stat, fontWeight = FontWeight.SemiBold)
        content()
    }

@Composable
private fun WeekView(days: List<FreeTime.Day>, today: LocalDate, partner: Boolean, back: Boolean, on: Boolean, go: (Int) -> Unit, open: (FreeTime.Day) -> Unit) {
    Heading(FreeTime.dateName(days.first().date) + tr(" ถึง ", " to ") + FreeTime.dateName(days.last().date), back, on, go)
    val freest = remember(days) { FreeTime.freest(days) }
    fun name(d: FreeTime.Day) = FreeTime.dayName(d.date, today) + " " + FreeTime.dateName(d.date)
    val best = freest.firstOrNull()
    // Days still to be posted may be free, so "no free day" is not said of a week that has them.
    val none = if (days.any { !it.posted }) tr("ยังไม่รู้", "Not known yet") else tr("ไม่มีวันที่ว่าง", "No free day")
    PickBox(tr("วันว่างมากที่สุด", "Most free day"), best?.let(::name) ?: none) {
        if (best != null) Text(best.free.joinToString(", ", transform = ::span) + tr(" นาน ", ", ") + FreeTime.dur(best.total), color = C.text, fontSize = TS.body)
        freest.getOrNull(1)?.let { Text(tr("รองลงมา ${name(it)} นาน ${FreeTime.dur(it.total)}", "Next best ${name(it)}, ${FreeTime.dur(it.total)}"), color = C.text2, fontSize = TS.caption) }
        if (partner) FreeTime.togetherDays(days).firstOrNull().let {
            // None so far on days whose shifts are still to come is not "none": the note under the box says why.
            if (it != null || days.all { d -> d.posted && !(d.unsure && d.free.isNotEmpty()) }) Together(
                if (it == null) tr("ไม่มีช่วงว่างตรงกับแฟน", "No free time shared with your partner")
                else tr("ว่างตรงกับแฟนมากสุด ${name(it)} รวม ${FreeTime.dur(it.bothTotal)}", "Most time with your partner ${name(it)}, ${FreeTime.dur(it.bothTotal)}"),
            )
        }
    }
    days.firstOrNull { !it.posted }?.let { NotPostedFrom(it.date) }
    Column {
        days.forEach { d ->
            Box(Modifier.fillMaxWidth().height(1.dp).background(C.divider))
            Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clickable { open(d) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(56.dp)) {
                    Text(if (d.date == today) tr("วันนี้", "Today") else Planner.SHORT_DAYS[d.date.dayOfWeek.ordinal], color = C.text, fontSize = TS.body)
                    Text(FreeTime.dateName(d.date), color = C.muted, fontSize = TS.micro)
                }
                DayBar(d, Modifier.weight(1f), height = 22)
                Column(Modifier.width(96.dp).padding(start = 8.dp), horizontalAlignment = Alignment.End) {
                    if (d.free.isEmpty()) Text(if (d.away != null) tr("ไม่อยู่", "Away") else tr("เต็ม", "Full"), color = C.muted, fontSize = TS.caption)
                    else {
                        Text(FreeTime.dur(d.total), color = C.text, fontSize = TS.caption, maxLines = 1)
                        FreeTime.fit(d)?.let { Text(FreeTime.name(it), color = color(it), fontSize = TS.micro, maxLines = 1) }
                    }
                }
            }
        }
    }
    Key(days)
}

@Composable
private fun NotPostedFrom(d: LocalDate) = Note(tr("ตารางเวรตั้งแต่ ${FreeTime.dateName(d)} ยังไม่ออก", "The shifts from ${FreeTime.dateName(d)} on are not posted yet"))

@Composable
private fun MonthView(first: LocalDate, days: List<FreeTime.Day>, today: LocalDate, partner: Boolean, back: Boolean, on: Boolean, go: (Int) -> Unit, open: (FreeTime.Day) -> Unit) {
    Heading(Countdown.month(first, today), back, on, go)
    val m = remember(days) { FreeTime.month(days) }
    val left = first <= today
    PickBox(tr("หยุดเต็มวัน", "Full days off"), if (m.off.isEmpty()) tr("ไม่มี", "None") else m.off.joinToString(", ") { "${it.date.dayOfMonth}" } + " " + Countdown.monthShort(first)) {
        if (m.run.isNotEmpty()) Text(
            tr("${FreeTime.dateName(m.run.first().date)} ถึง ${FreeTime.dateName(m.run.last().date)} ไม่มีวันหยุดเต็มวัน ${m.run.size} วันติด",
                "${FreeTime.dateName(m.run.first().date)} to ${FreeTime.dateName(m.run.last().date)}: ${m.run.size} days with no full day off"),
            color = C.text, fontSize = TS.body,
        )
        m.freestInRun?.let {
            val name = app.omnitask.model.Profile.dayName(it.date.dayOfWeek) + " " + FreeTime.dateName(it.date)
            Text(tr("ช่วงนั้นว่างมากสุด: $name ว่าง ${FreeTime.dur(it.total)}", "Most free in that run: $name, ${FreeTime.dur(it.total)}"), color = C.freeTime.calm, fontSize = TS.body)
        }
        if (m.nights > 0) Text(if (left) tr("เวรดึกที่เหลือ ${m.nights} คืน", "${m.nights} night shifts left") else tr("เวรดึก ${m.nights} คืน", "${m.nights} night shifts"), color = C.text2, fontSize = TS.caption)
        if (partner) FreeTime.togetherDays(days).size.let {
            if (it > 0 || days.all { d -> d.posted && !(d.unsure && d.free.isNotEmpty()) }) Together(if (it == 0) tr("ไม่มีวันที่ว่างตรงกับแฟน", "No day with time for you both") else tr("ว่างตรงกับแฟน $it วัน", "$it days with time for you both"))
        }
    }
    m.unknownFrom?.let { NotPostedFrom(it) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Planner.SHORT_DAYS.forEach { Text(it, Modifier.weight(1f), color = C.muted, fontSize = TS.micro, textAlign = TextAlign.Center) }
        }
        val cells = List<Int?>(first.dayOfWeek.ordinal) { null } + (1..first.lengthOfMonth())
        cells.chunked(7).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(7) { i ->
                    val n = row.getOrNull(i)
                    if (n == null) Spacer(Modifier.weight(1f)) else MonthCell(n, days.firstOrNull { it.date.dayOfMonth == n }, open, Modifier.weight(1f))
                }
            }
        }
    }
    Marks {
        @Composable
        fun swatch(c: Color, text: String) = Mark({ Box(it.background(c)) }, text)
        Text(tr("ตัวเลขล่างคือชั่วโมงว่าง", "The lower number is free hours"), color = C.text2, fontSize = TS.caption)
        swatch(C.freeTime.free, tr("หยุดเต็มวัน", "Full day off"))
        swatch(C.freeTime.half, tr("ว่าง 4 ชม. ขึ้นไป", "4 h free or more"))
        swatch(C.freeTime.some, tr("ว่างน้อยกว่านั้น", "Less than that"))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 11.dp, height = 3.dp).background(C.freeTime.night))
            Text(tr("เพิ่งลงเวรดึก", "After a night shift"), Modifier.padding(start = 5.dp), color = C.text2, fontSize = TS.caption)
        }
        if (days.any { it.posted && it.both.isNotEmpty() }) TogetherMark(tr("แฟนว่างด้วย 1 ชม. ขึ้นไป", "Partner free too, 1 h or more"))
        if (m.unknownFrom != null) Text(tr("? ตารางเวรยังไม่ออก", "? Shifts not posted"), color = C.text2, fontSize = TS.caption)
    }
}

/** One day of the month: its free hours in halves. A day already past ([d] null) is only its number. */
@Composable
private fun MonthCell(n: Int, d: FreeTime.Day?, open: (FreeTime.Day) -> Unit, modifier: Modifier) {
    val free = C.freeTime
    val shape = RoundedCornerShape(9.dp)
    if (d == null) {
        Box(modifier.height(52.dp).clip(shape).background(free.none).padding(horizontal = 5.dp, vertical = 5.dp)) { Text("$n", color = C.control, fontSize = TS.caption) }
        return
    }
    val hours = d.total / 60
    val half = if (d.total % 60 >= 30) "½" else ""
    val text = when {
        !d.posted -> "?"
        d.dayOff -> tr("หยุด", "Off")
        d.away != null -> tr("ไม่อยู่", "Away")
        d.total == 0 -> tr("เต็ม", "Full")
        else -> "${if (hours > 0) hours else ""}$half"
    }
    val bg = when {
        !d.posted -> free.none
        d.dayOff -> free.free
        d.total >= 4 * 60 -> free.half
        d.total > 0 -> free.some
        else -> free.none
    }
    val ink = if (d.posted && d.dayOff) free.onFree else C.text
    val spoken = FreeTime.dateName(d.date) + " " + if (d.posted && d.total > 0) tr("ว่าง ", "free ") + FreeTime.dur(d.total) else text
    val together = d.posted && d.both.isNotEmpty()
    val said = if (together) spoken + " " + together(d) else spoken
    Box(modifier.height(52.dp).clip(shape).background(bg).clickable { open(d) }.semantics { contentDescription = said }) {
        // A line of the page between, so the pink stands off the green of a day off.
        if (together) Column { Box(Modifier.fillMaxWidth().height(4.dp).background(free.both)); Box(Modifier.fillMaxWidth().height(1.dp).background(C.card)) }
        Column(Modifier.fillMaxSize().padding(start = 5.dp, top = 5.dp, bottom = 4.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Text("$n", color = ink, fontSize = TS.caption, maxLines = 1)
            Text(text, color = ink, fontSize = TS.micro, maxLines = 1)
        }
        if (d.afterNight) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).background(free.night))
    }
}
