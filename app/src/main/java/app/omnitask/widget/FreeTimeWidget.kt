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
import app.omnitask.model.DayFill
import app.omnitask.model.FreeTime
import app.omnitask.model.FreeTime.Kind
import app.omnitask.model.Lang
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
 * it is free again, over a bar of the time to bed. The big line is a clock time, so it stays right until it changes,
 * and then the widget is redrawn ([nextChange]); what is left is as of the time in its head. A tap opens the free time
 * panel in the app. The numbers are the panel's ([FreeTimeSource]). Drawn in the app ([LiveWidgets]).
 */
class FreeTimeWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override val stateDefinition = PreferencesGlanceStateDefinition

    private class Source(val now: LocalDateTime, val read: FreeTimeSource.Read, val stamp: Long)

    private suspend fun load(context: Context, stamp: Long): Source = withContext(Dispatchers.IO) {
        Lang.load(context)
        Appearance.load(context)
        // The calendars' switches say which are the partner's.
        CalendarStyles.load(context)
        val now = LocalDateTime.now()
        val read = sample ?: FreeTimeSource.load(context, now, partner = true)
        Source(sampleNow ?: now, read, stamp).also { keepNextChange(context, it) }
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
        val pad = if (size.width < SMALL) 12.dp else 16.dp
        val width = size.width.value - pad.value * 2
        Column(
            GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(cp { it.card }).clickable(open(context, MainActivity.ACTION_FREE))
                .padding(start = pad, end = pad, top = 12.dp, bottom = 10.dp),
        ) {
            val n = (source.read as? FreeTimeSource.Read.Ok)?.let { FreeTime.now(it.days, source.now) }
            Label(tr("เวลาว่าง ณ ", "Free time at ") + hm(source.now.time), cp { it.accentText }, 12.sp, bold = true)
            if (n == null) {
                Label(tr("อ่านปฏิทินไม่ได้", "The calendar could not be read"), cp { it.text }, 16.sp, bold = true, maxLines = 2)
                Label(tr("แตะเพื่อเปิดแอป", "Tap to open the app"), cp { it.muted }, 12.sp)
            } else {
                val tomorrow = (source.read as FreeTimeSource.Read.Ok).days.firstOrNull { it.date > n.day.date }
                val unread = (source.read as FreeTimeSource.Read.Ok).partner == FreeTimeSource.Partner.UNREAD
                val waiting = FreeTime.asks((source.read as FreeTimeSource.Read.Ok).days.filter { it.date >= n.day.date }.map { if (it.date == n.day.date) it.from(n.at) else it }).count { it.answer == null }
                Now(context, n, tomorrow, unread, waiting, width, small = size.width < SMALL, room = size.height.value - 22f)
            }
        }
    }

    @Composable
    private fun androidx.glance.layout.ColumnScope.Now(context: Context, n: FreeTime.Now, tomorrow: FreeTime.Day?, unread: Boolean, waiting: Int, width: Float, small: Boolean, room: Float) {
        Label(FreeTime.headline(n), cp { if (n.free) it.freeTime.text else it.text }, if (small) 18.sp else 23.sp, bold = true, maxLines = if (small) 2 else 1)
        Label(FreeTime.detail(n), cp { it.text2 }, if (small) 12.sp else 13.sp, maxLines = 2)
        val bar = n.bar
        val rest = n.day.from(n.at)
        // What is over after the head, the big line, what is left and the bar with its clock times. Thai marks above and
        // below a letter take no width; the others are about 7 dp at this size.
        val letters = FreeTime.detail(n).count { it.category != CharCategory.NON_SPACING_MARK }
        var left = room - (if (small) 64f else 47f) - (if (letters * 7f > width) 36f else 18f) - (if (bar.isEmpty()) 0f else if (small) 46f else 50f)
        // Said, or no pink line would read as never free together.
        if (unread && left >= 17f) {
            Label(tr("อ่านปฏิทินของแฟนไม่ได้", "Partner's calendar not read"), cp { it.amber }, 12.sp)
            left -= 17f
        }
        val pink = bar.isNotEmpty() && rest.both.isNotEmpty() && left >= 7f
        if (pink) left -= 7f
        // One line for what the owner has to say about the partner's entries: a tap opens the questions in the app.
        val ask = waiting > 0 && !small && left >= ASK
        if (ask) left -= ASK
        // The rest goes to today's list and then tomorrow's (owner, 2026-12-23: "daily and list in the day with pink line
        // of my girlfriend free time"). A narrow widget has no room for the lists.
        val all = if (small) emptyList() else lines(rest)
        val today = fitting(all, left)
        left -= today.sumOf { it.height.toDouble() }.toFloat() + HEADING
        // Tomorrow follows only a whole list of today, an empty one too: past bedtime it is all there is to tell.
        val next = if (small || tomorrow == null || today.lastOrNull() !== all.lastOrNull()) emptyList() else fitting(lines(tomorrow, bed = !ask), left)
        if (today.isEmpty() && next.isEmpty()) Spacer(GlanceModifier.defaultWeight())
        if (bar.isNotEmpty()) Column(GlanceModifier.fillMaxWidth().padding(top = 8.dp)) {
            Bar(bar, width, if (small) 20f else 24f)
            if (pink) BothLine(rest.both, bar.first().from, bar.last().to, width)
            Row(GlanceModifier.fillMaxWidth().padding(top = 2.dp)) {
                Label(DayFill.hm(bar.first().from), cp { it.muted }, 12.sp)
                Spacer(GlanceModifier.defaultWeight())
                Label(DayFill.hm(bar.last().to), cp { it.muted }, 12.sp)
            }
        }
        if (today.isNotEmpty()) Column(GlanceModifier.fillMaxWidth()) { today.forEach { DayLine(it) } }
        if (tomorrow != null && next.isNotEmpty()) {
            Column(GlanceModifier.fillMaxWidth().height(HEADING.dp).padding(top = 4.dp)) {
                Box(GlanceModifier.fillMaxWidth().height(1.dp).background(cp { it.divider })) {}
                // Amber while its shifts are not posted: the list is without them.
                val posted = if (tomorrow.posted) "" else tr(" (ยังไม่รวมเวร)", " (shifts not posted)")
                Label(tr("พรุ่งนี้ ", "Tomorrow ") + FreeTime.dateName(tomorrow.date) + posted, cp { if (tomorrow.posted) it.accentText else it.amber }, 13.sp, bold = true)
            }
            Column(GlanceModifier.fillMaxWidth()) { next.forEach { DayLine(it) } }
        }
        if (ask) {
            if (today.isNotEmpty() || next.isNotEmpty()) Spacer(GlanceModifier.defaultWeight())
            AskLine(context, waiting)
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

    /** One line of a day's list; [both]: the partner's free time inside a free stretch, told under it line by line. */
    private class Line(val time: String, val title: String, val length: String, val kind: Kind, val both: List<String> = emptyList()) {
        val height: Float get() = ROW + ROW_BOTH * both.size
    }

    /** The first of [lines] that fit in [room] dp, and how many more there are when some do not; a Column holds 10 children. */
    private fun fitting(lines: List<Line>, room: Float): List<Line> {
        fun first(room: Float, most: Int): List<Line> { var used = 0f; return lines.take(most).takeWhile { used += it.height; used <= room } }
        first(room, 10).let { if (it.size == lines.size) return it }
        val cut = first(room - ROW, 9)
        val more = lines.size - cut.size
        return if (cut.isEmpty()) cut else cut + Line("", tr("อีก $more รายการ", "$more more"), "", Kind.REST)
    }

    /** What is left of [d] in order: what takes time, the free stretches, and with [bed] bedtime (tomorrow's gives way to the question). */
    private fun lines(d: FreeTime.Day, bed: Boolean = true): List<Line> {
        fun span(a: Int, b: Int) = DayFill.hm(a) + tr(" ถึง ", " to ") + DayFill.hm(b)
        val rows = d.blocks.filter { it.to > d.gone }.map { it.from to Line(if (it.allDay) tr("ทั้งวัน", "All day") else span(it.from, it.to), it.title, "", it.kind) } +
            d.pieces.filter { it.kind == Kind.NAP && it.to > d.gone }.map { it.from to Line(span(it.from, it.to), tr("นอนชดเชย (จากนาฬิกา)", "Sleep (from the watch)"), "", Kind.NAP) } +
            d.free.map { f ->
                val both = d.both.filter { it.from >= f.from && it.to <= f.to }.mapIndexed { i, b -> (if (i == 0) tr("แฟนว่างด้วย ", "Partner free too ") else tr("และ ", "and ")) + span(b.from, b.to) }
                // No pink line on a day still to be answered about: said, as the panel does.
                val theirs = if (d.unsure) listOf(tr("แฟน: ยังไม่แน่ใจ", "Partner: not sure yet")) else emptyList()
                f.from to Line(span(f.from, f.to), FreeTime.name(Kind.FREE), FreeTime.dur(f.len), Kind.FREE, both.take(3) + theirs)
            } +
            listOfNotNull(if (bed && d.bedKnown && d.bed > d.gone) d.bed to Line(DayFill.hm(d.bed), tr("เข้านอน", "Bedtime"), "", Kind.REST) else null)
        return rows.sortedBy { it.first }.map { it.second }
    }

    @Composable
    private fun DayLine(l: Line) = Row(GlanceModifier.fillMaxWidth().height(l.height.dp), verticalAlignment = Alignment.CenterVertically) {
        val free = l.kind == Kind.FREE
        val ink = cp { if (free) it.freeTime.text else it.text2 }
        Box(GlanceModifier.width(4.dp).height((l.height - 9f).dp).cornerRadius(2.dp).background(cp { color(it, l.kind) })) {}
        Column(GlanceModifier.defaultWeight().padding(start = 8.dp)) {
            Row(GlanceModifier.fillMaxWidth()) {
                Label(l.time, ink, 13.sp, bold = free, modifier = GlanceModifier.width(108.dp))
                Label(l.title, ink, 13.sp, bold = free, modifier = GlanceModifier.defaultWeight())
                Label(l.length, ink, 13.sp, bold = true)
            }
            l.both.forEach { Label(it, cp { it.freeTime.both }, 12.sp, modifier = GlanceModifier.padding(start = 108.dp)) }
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
    private fun Bar(pieces: List<FreeTime.Piece>, width: Float, height: Float) {
        val whole = pieces.sumOf { it.to - it.from }.toFloat()
        Row(GlanceModifier.width(width.dp).height(height.dp).cornerRadius(7.dp)) {
            pieces.chunked(8).forEach { group ->
                Row(GlanceModifier.fillMaxHeight()) {
                    group.forEach { p ->
                        val w = (p.to - p.from) / whole * width
                        // The 2 dp between stretches are the card showing through.
                        Box(GlanceModifier.width(w.dp).fillMaxHeight().padding(end = if (p === pieces.last() || w < 5f) 0.dp else 2.dp)) {
                            Box(GlanceModifier.fillMaxSize().background(cp { color(it, p.kind) }), contentAlignment = Alignment.Center) {
                                val text = FreeTime.short(p.kind)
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
        Kind.REST, Kind.SLEEP, Kind.PAST -> p.freeTime.rest
    }

    companion object {
        private val SMALL = 200.dp
        private const val ROW = 25f
        private const val ROW_BOTH = 17f
        private const val HEADING = 28f
        private const val ASK = 40f
        private const val PREFS = "omni-freetime"
        private const val NEXT = "next"

        /** What the picture test draws instead of the phone's own calendar. */
        internal var sample: FreeTimeSource.Read? = null
        internal var sampleNow: LocalDateTime? = null

        suspend fun refresh(context: Context) {
            runCatching { LiveWidgets.refresh(context, ::FreeTimeWidget, FreeTimeWidgetReceiver::class.java) }.onFailure { Log.w("FreeTime", "widget not redrawn", it) }
        }

        /** When the widget's big line stops being true, as kept by its last drawing; null without a widget. */
        fun nextChange(context: Context): LocalDateTime? =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(NEXT, null)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }

        internal fun forgetNextChange(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(NEXT).apply()

        private fun keepNextChange(context: Context, source: Source) {
            val n = (source.read as? FreeTimeSource.Read.Ok)?.let { FreeTime.now(it.days, source.now) } ?: return
            val at = n.day.date.atStartOfDay().plusMinutes(n.until.toLong())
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
