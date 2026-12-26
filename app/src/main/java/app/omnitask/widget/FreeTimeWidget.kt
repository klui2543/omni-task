package app.omnitask.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Bundle
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import app.omnitask.MainActivity
import app.omnitask.data.FreeTimeSource
import app.omnitask.model.Appearance
import app.omnitask.model.DayPlan
import app.omnitask.model.FreeTime
import app.omnitask.model.FreeTime.Kind
import app.omnitask.model.Lang
import app.omnitask.model.Task
import app.omnitask.model.load
import app.omnitask.model.tr
import app.omnitask.notify.Scheduler
import app.omnitask.time.*
import app.omnitask.ui.CalendarStyles
import app.omnitask.ui.Palette
import app.omnitask.ui.freeTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime

/**
 * "ตอนนี้ว่างไหม" on the home screen (owner's pick 1, 2026-12-22): free until when and how much of it is left, or when
 * it is free again, over a bar of the time to midnight. The big line is a clock time, so it stays right until it changes,
 * and then the widget is redrawn ([nextChange]); what is left is as of the time in its head, or of the bar's first
 * clock time where the head is one row. A tap opens the free time panel in the app. The numbers are the panel's
 * ([FreeTimeSource]). Drawn in the app ([LiveWidgets]).
 *
 * It tells today only, and under the bar the work left for today to put in the free time (owner, 2026-12-24: "I want to
 * show only today", "use space with not useful things"): nothing the bar says is said again, and the card is as tall as
 * what it has to tell, with the wallpaper under it.
 */
class FreeTimeWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override val stateDefinition = PreferencesGlanceStateDefinition

    /** [tasks]: the work left for today; null when the notes gave no task at all, which is a vault that was not read. */
    private class Source(val now: LocalDateTime, val read: FreeTimeSource.Read, val tasks: List<DayPlan.DayTask>?, val stamp: Long)

    private suspend fun load(context: Context, stamp: Long): Source = withContext(Dispatchers.IO) {
        Lang.load(context)
        Appearance.load(context)
        // The calendars' switches say which are the partner's.
        CalendarStyles.load(context)
        val now = LocalDateTime.now()
        val read = sample ?: FreeTimeSource.load(context, now, partner = true)
        val at = sampleNow ?: now
        val all = sampleTasks ?: Scheduler.loadVaultTasks(context)
        val left = if (all.isEmpty()) null else DayPlan.leftToday(DayPlan.build(all, emptyList(), at.date), at.date)
        Source(at, read, left, stamp).also { keepNextChange(context, it) }
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val first = load(context, getAppWidgetState(context, PreferencesGlanceStateDefinition, id)[LiveWidgets.STAMP] ?: 0L)
        provideContent {
            val stamp = currentState<Preferences>()[LiveWidgets.STAMP] ?: 0L
            var source by remember { mutableStateOf(first) }
            LaunchedEffect(stamp) { if (stamp != source.stamp) source = load(context, stamp) }
            Content(context, source)
        }
    }

    @Composable
    private fun Content(context: Context, source: Source) {
        val size = LocalSize.current
        val small = size.width < SMALL
        val pad = if (small) 12.dp else 16.dp
        val width = size.width.value - pad.value * 2
        // The card is only as tall as what is in it; the rest of the widget's place shows the wallpaper and takes no tap.
        Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
            Column(
                GlanceModifier.fillMaxWidth().cornerRadius(24.dp).background(cp { it.card }).clickable(open(context, MainActivity.ACTION_FREE))
                    .padding(start = pad, end = pad, top = PAD.dp, bottom = (if (small) PAD_SMALL else PAD).dp),
            ) {
                val ok = source.read as? FreeTimeSource.Read.Ok
                val n = ok?.let { FreeTime.now(it.days, source.now) }
                val room = size.height.value - PAD - (if (small) PAD_SMALL else PAD)
                if (n == null) {
                    Label(tr("เวลาว่าง ณ ", "Free time at ") + hm(source.now.time), cp { it.accentText }, 12.sp, bold = true)
                    Label(tr("อ่านปฏิทินไม่ได้", "The calendar could not be read"), cp { it.text }, 16.sp, bold = true, maxLines = if (small) 2 else 1)
                    Label(tr("แตะเพื่อเปิดแอป", "Tap to open the app"), cp { it.muted }, 12.sp)
                    if (!small) Tasks(context, source.tasks, room - 60f)
                } else {
                    val waiting = FreeTime.asks(ok.days.filter { it.date >= n.day.date }.map { if (it.date == n.day.date) it.from(n.at) else it }).count { it.answer == null }
                    Now(context, n, hm(source.now.time), ok.partner == FreeTimeSource.Partner.UNREAD, waiting, source.tasks, width, small, room)
                }
            }
        }
    }

    @Composable
    private fun Now(context: Context, n: FreeTime.Now, at: String, unread: Boolean, waiting: Int, tasks: List<DayPlan.DayTask>?, width: Float, small: Boolean, room: Float) {
        val ink = cp { if (n.free) it.freeTime.text else it.text }
        val headline = FreeTime.headline(n)
        val bar = n.bar
        // Headline on the left, when it is free again or what is left on the right, in one row (owner's pick ก,
        // 2026-12-24); the bar's first clock time then says when this was drawn. Where the two do not fit side by side,
        // the drawing's time sits beside the headline or above it, and the sentence under it.
        val scale = context.resources.configuration.fontScale
        val side = if (small) null else FreeTime.side(n)?.takeIf { (letters(headline) * 12f + sideWidth(it)) * scale + SIDE_GAP <= width }
        val beside = side != null || !small && letters(headline) * 12f + 52f <= width
        val lines = if (beside || letters(headline) * (if (small) 9.4f else 12f) <= width) 1 else 2
        if (side != null) Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Label(headline, ink, 23.sp, bold = true, modifier = GlanceModifier.defaultWeight())
            Column(GlanceModifier.padding(start = SIDE_GAP.dp), horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Label(side.lead, cp { it.text2 }, 13.sp)
                    side.time?.let { Label(it, cp { p -> p.freeTime.text }, 15.sp, bold = true, modifier = GlanceModifier.padding(start = 4.dp)) }
                }
                Label(side.under, cp { it.text2 }, 13.sp)
                side.note?.let { Label(it, cp { p -> p.amber }, 12.sp) }
            }
        } else {
            if (beside) Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Label(headline, ink, 23.sp, bold = true, modifier = GlanceModifier.defaultWeight())
                Label(tr("ณ ", "at ") + at, cp { it.muted }, 12.sp, modifier = GlanceModifier.padding(start = 8.dp, bottom = 4.dp))
            } else {
                Label(tr("เวลาว่าง ณ ", "Free time at ") + at, cp { it.accentText }, 12.sp, bold = true)
                Label(headline, ink, if (small) 18.sp else 23.sp, bold = true, maxLines = 2)
            }
            Label(FreeTime.detail(n), cp { it.text2 }, if (small) 12.sp else 13.sp, maxLines = 2)
        }
        val rest = n.day.from(n.at)
        // A widget two cells tall has a thinner bar, so the count of the work left still fits under it.
        val thick = if (small) 20f else if (room < 170f) 24f else 28f
        val head = if (side != null) {
            (if (side.note == null) 2 else 3) * SIDE_LINE * scale
        } else {
            (if (beside) 0f else 17f) + lines * (if (small) 24f else 32f) + (if (letters(FreeTime.detail(n)) * 7f > width) 36f else 18f)
        }
        // What is over after the head and the bar with its clock times.
        var left = room - head - (if (bar.isEmpty()) 0f else thick + 26f)
        // Said, or no pink line would read as never free together.
        if (unread && left >= 17f) {
            Label(tr("อ่านปฏิทินของแฟนไม่ได้", "Partner's calendar not read"), cp { it.amber }, 12.sp)
            left -= 17f
        }
        val pink = bar.isNotEmpty() && rest.both.isNotEmpty() && left >= 7f
        if (pink) left -= 7f
        // One line for what the owner has to say about the partner's entries: a tap opens the questions in the app.
        // The work left keeps the place of its own line first.
        val work = if (small || tasks?.isEmpty() == true) 0f else LIST_TOP + MORE
        val ask = waiting > 0 && !small && left >= ASK + work
        if (ask) left -= ASK
        // The hours of the pink line, or why a day with free time has none.
        val lead = if (small || bar.isEmpty()) 0 else ((left - work) / ROW_BOTH).toInt()
        val both = when {
            lead < 1 -> emptyList()
            pink -> bothTexts(rest.both, minOf(lead, 2))
            rest.unsure && rest.free.isNotEmpty() && !ask -> listOf(tr("แฟน: ยังไม่แน่ใจ", "Partner: not sure yet"))
            else -> emptyList()
        }
        left -= both.size * ROW_BOTH
        if (bar.isNotEmpty()) Column(GlanceModifier.fillMaxWidth().padding(top = 8.dp)) {
            Bar(bar, rest.blocks, width, thick)
            if (pink) BothLine(rest.both, bar.first().from, bar.last().to, width)
            both.forEach { text ->
                // Under the start of the line when there is room for the words after it.
                val from = if (both.size > 1 || !pink) 0f else (rest.both.first().from - bar.first().from) * width / (bar.last().to - bar.first().from)
                val start = from.coerceAtMost(width - letters(text) * 7f).coerceAtLeast(0f)
                Label(text, cp { it.freeTime.both }, 12.sp, modifier = GlanceModifier.height(ROW_BOTH.dp).padding(start = start.dp))
            }
            Hours(bar, width)
        }
        if (!small) Tasks(context, tasks, left)
        if (ask) AskLine(context, waiting)
    }

    /** The work left for today in [room] dp: as many rows as fit, and how many more there are. */
    @Composable
    private fun Tasks(context: Context, tasks: List<DayPlan.DayTask>?, room: Float) {
        val space = room - LIST_TOP
        if (space < MORE) return
        if (tasks.isNullOrEmpty()) {
            val text = if (tasks == null) tr("อ่านโน้ตงานไม่ได้ แตะเพื่อเปิดแอป", "No tasks could be read, tap to open the app") else tr("วันนี้ไม่มีงานค้าง", "Nothing left to do today")
            return Label(text, cp { if (tasks == null) it.amber else it.muted }, 13.sp, modifier = GlanceModifier.padding(top = LIST_TOP.dp))
        }
        val shown = if (tasks.size * TASK <= space && tasks.size <= MAX_TASKS) tasks.size else ((space - MORE) / TASK).toInt().coerceIn(0, MAX_TASKS)
        Column(GlanceModifier.fillMaxWidth().padding(top = LIST_TOP.dp)) {
            tasks.take(shown).forEach { t ->
                if (t.days > 0) OverdueRow(context, DayPlan.LateTask(t.task, t.days))
                else TaskRow(t.task, actionStartActivity(taskIntent(context, t.task)), cp { it.muted }, t.time?.let(::hm) ?: tr("วันนี้", "Today"), bold = false)
            }
            val more = tasks.size - shown
            if (more > 0) Box(GlanceModifier.fillMaxWidth().height(MORE.dp).padding(start = 4.dp).clickable(open(context, MainActivity.ACTION_OVERDUE)), contentAlignment = Alignment.CenterStart) {
                Label(if (shown == 0) tr("มี $more งานที่ต้องทำ", "$more tasks to do") else tr("อีก $more งาน", "$more more"), cp { it.accentText }, 12.sp)
            }
        }
    }

    @Composable
    private fun AskLine(context: Context, waiting: Int) = Box(GlanceModifier.fillMaxWidth().height(ASK.dp).padding(top = 6.dp)) {
        // A pink box with the card's colour inside: Glance draws no border.
        Box(GlanceModifier.fillMaxSize().cornerRadius(12.dp).background(cp { it.freeTime.both }).padding(1.dp).clickable(open(context, MainActivity.ACTION_FREE_ASKS))) {
            Row(GlanceModifier.fillMaxSize().cornerRadius(11.dp).background(cp { it.card }).padding(horizontal = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                Label(tr("แฟนมี $waiting รายการที่ไม่แน่ใจ", "Not sure about $waiting entries"), cp { it.text }, 13.sp, modifier = GlanceModifier.defaultWeight())
                Label(tr("ตอบในแอป", "Answer in the app"), cp { it.freeTime.both }, 13.sp, bold = true)
            }
        }
    }

    /** The width the right-hand lines of the head need. */
    private fun sideWidth(side: FreeTime.Side): Float = maxOf(
        letters(side.lead) * 7f + (side.time?.let { 4f + it.length * 9f } ?: 0f),
        letters(side.under) * 7f,
        side.note?.let { letters(it) * 7f } ?: 0f,
    )

    /** How many letters of [text] take width: Thai marks above and below a letter do not. */
    private fun letters(text: String) = text.count { it.category != CharCategory.NON_SPACING_MARK }

    /** The hours the pink line stands for: a line for each of the first [lines] stretches, and how many more there are. */
    private fun bothTexts(both: List<FreeTime.Span>, lines: Int): List<String> = both.take(lines).mapIndexed { i, b ->
        val more = if (i == lines - 1 && both.size > lines) tr(" อีก ${both.size - lines} ช่วง", ", ${both.size - lines} more") else ""
        (if (i == 0) tr("แฟนว่างด้วย ", "Partner free too ") else tr("และ ", "and ")) + FreeTime.hm(b.from) + tr(" ถึง ", " to ") + FreeTime.hm(b.to) + more
    }

    /**
     * The clock times under the bar, each at the place it stands for: its start, its end, and between them where one
     * stretch turns into another, the edges of free time first, as many as do not run into each other.
     */
    @Composable
    private fun Hours(bar: List<FreeTime.Piece>, width: Float) {
        val start = bar.first().from
        val end = bar.last().to
        val at = ArrayList<Pair<Int, Float>>()
        fun put(m: Int, x: Float) { if (at.all { (_, o) -> x >= o + HOUR + 4f || o >= x + HOUR + 4f }) at += m to x }
        put(start, 0f)
        put(end, width - HOUR)
        // Eight at most: a Row holds 10 children.
        bar.zipWithNext().sortedByDescending { (a, b) -> a.kind == Kind.FREE || b.kind == Kind.FREE }.forEach { (_, b) ->
            if (at.size < 8) put(b.from, (b.from - start) * width / (end - start))
        }
        Row(GlanceModifier.width(width.dp).padding(top = 2.dp)) {
            var x = 0f
            at.sortedBy { it.second }.forEach { (m, to) ->
                Box(GlanceModifier.width((to - x + HOUR).dp).padding(start = (to - x).dp), contentAlignment = if (m == end) Alignment.CenterEnd else Alignment.CenterStart) {
                    Label(FreeTime.hm(m), cp { it.muted }, 12.sp)
                }
                x = to + HOUR
            }
        }
    }

    /** The pink line under a bar from [start] to [end]. Glance has no free drawing: it is gaps and pink pieces side by side. */
    @Composable
    private fun BothLine(both: List<FreeTime.Span>, start: Int, end: Int, width: Float) {
        // Four stretches at most: a Row holds 10 children.
        val seen = both.map { maxOf(it.from, start) to minOf(it.to, end) }.filter { it.second > it.first }.sortedBy { it.first }.take(4)
        if (seen.isEmpty()) return
        val dp = width / (end - start)
        Row(GlanceModifier.width(width.dp).height(7.dp).padding(top = 3.dp)) {
            var at = start
            seen.forEach { (from, to) ->
                Spacer(GlanceModifier.width(((from - at) * dp).dp))
                Box(GlanceModifier.width(((to - from) * dp).dp).height(4.dp).cornerRadius(2.dp).background(cp { it.freeTime.both })) {}
                at = to
            }
        }
    }

    /** The bar in [width] dp. Glance keeps at most 10 children in a Row, so the stretches sit in groups. */
    @Composable
    private fun Bar(pieces: List<FreeTime.Piece>, blocks: List<FreeTime.Block>, width: Float, height: Float) {
        val whole = pieces.sumOf { it.to - it.from }.toFloat()
        Row(GlanceModifier.width(width.dp).height(height.dp).cornerRadius(7.dp)) {
            pieces.chunked(8).forEach { group ->
                Row(GlanceModifier.fillMaxHeight()) {
                    group.forEach { p ->
                        val w = (p.to - p.from) / whole * width
                        // The 2 dp between stretches are the card showing through.
                        Box(GlanceModifier.width(w.dp).fillMaxHeight().padding(end = if (p === pieces.last() || w < 5f) 0.dp else 2.dp)) {
                            Box(GlanceModifier.fillMaxSize().background(cp { color(it, p.kind) }), contentAlignment = Alignment.Center) {
                                // The widget has no key under its bar, so its grey says what it is here.
                                val short = if (p.kind == Kind.REST) tr("ไม่นับ", "Not free") else FreeTime.short(p.kind)
                                // Its own name where there is room for all of it: nothing else on the widget tells it.
                                val name = blocks.singleOrNull { it.kind == p.kind && it.from < p.to && it.to > p.from }?.title.orEmpty()
                                val text = if (name.isNotBlank() && letters(name) * 7.5f + 8f <= w) name else short
                                if (text.isNotEmpty() && w >= 34f) Label(text, cp { if (p.kind == Kind.FREE) it.freeTime.onFree else it.freeTime.on }, 12.sp, bold = p.kind == Kind.FREE)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun color(p: Palette, kind: Kind): Color = when (kind) {
        Kind.FREE -> p.freeTime.free
        Kind.JOB -> p.freeTime.job
        Kind.SHIFT -> p.freeTime.shift
        Kind.EVENT -> p.freeTime.event
        Kind.NAP -> p.freeTime.nap
        Kind.REST, Kind.NIGHT, Kind.PAST -> p.freeTime.rest
    }

    companion object {
        private val SMALL = 200.dp
        /** The card's padding, in dp. */
        private const val PAD = 12f
        private const val PAD_SMALL = 10f
        private const val ROW_BOTH = 17f
        /** A line beside the headline, and the gap between them. */
        private const val SIDE_LINE = 20f
        private const val SIDE_GAP = 8f
        private const val ASK = 40f
        private const val LIST_TOP = 4f
        /** A [TaskRow] with its gap, and the line under them that says how many more. */
        private const val TASK = 44f
        private const val MORE = 24f
        /** With the "more" line, under Glance's 10 children in a Column. */
        private const val MAX_TASKS = 8
        /** The width a clock time needs under the bar. */
        private const val HOUR = 36f
        private const val PREFS = "omni-freetime"
        private const val NEXT = "next"

        /** What the picture test draws instead of the phone's own calendar. */
        internal var sample: FreeTimeSource.Read? = null
        internal var sampleNow: LocalDateTime? = null
        internal var sampleTasks: List<Task>? = null

        suspend fun refresh(context: Context) {
            runCatching { LiveWidgets.refresh(context, ::FreeTimeWidget, FreeTimeWidgetReceiver::class.java) }.onFailure { Log.w("FreeTime", "widget not redrawn", it) }
        }

        /** When the widget's big line stops being true, as kept by its last drawing; null without a widget. */
        fun nextChange(context: Context): LocalDateTime? =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(NEXT, null)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }

        internal fun forgetNextChange(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(NEXT).apply()

        private fun keepNextChange(context: Context, source: Source) {
            val n = (source.read as? FreeTimeSource.Read.Ok)?.let { FreeTime.now(it.days, source.now) }
            // With no calendar to read, the day itself still ends, and with it what "today" says of the tasks.
            val at = n?.let { it.day.date.atStartOfDay().plusMinutes(it.until.toLong()) } ?: source.now.date.plusDays(1).atStartOfDay()
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(NEXT, at.toString()).apply()
            // The redraw at that time goes with the other widgets' (Scheduler.scheduleWidgetTick).
            runCatching { Scheduler.widgetTick(context) }.onFailure { Log.w("FreeTime", "redraw not set", it) }
        }
    }
}

class FreeTimeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FreeTimeWidget()

    // Drawn in the app, not by Glance's background job, which the phone holds while the app is frozen (see LiveWidgets).
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) =
        LiveWidgets.answer(this, context, ::FreeTimeWidget, appWidgetIds)

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) =
        LiveWidgets.answer(this, context, ::FreeTimeWidget, intArrayOf(appWidgetId), newOptions)

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        LiveWidgets.forget(appWidgetIds)
        super.onDeleted(context, appWidgetIds)
    }

    override fun onDisabled(context: Context) {
        FreeTimeWidget.forgetNextChange(context)
        super.onDisabled(context)
    }
}
