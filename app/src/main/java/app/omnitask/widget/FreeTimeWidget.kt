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
import app.omnitask.model.Planner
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
        // The calendars' labels say whose the partner's one is.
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
                val later = (source.read as FreeTimeSource.Read.Ok).days.filter { it.date > n.day.date }
                // Said, or no pink line would read as never free together.
                if ((source.read as FreeTimeSource.Read.Ok).partner == FreeTimeSource.Partner.UNREAD) Label(tr("อ่านปฏิทินของแฟนไม่ได้", "Partner's calendar not read"), cp { it.amber }, 12.sp)
                Now(n, later, width, small = size.width < SMALL, room = size.height.value - 22f)
            }
        }
    }

    @Composable
    private fun androidx.glance.layout.ColumnScope.Now(n: FreeTime.Now, later: List<FreeTime.Day>, width: Float, small: Boolean, room: Float) {
        Label(FreeTime.headline(n), cp { if (n.free) it.freeTime.text else it.text }, if (small) 18.sp else 23.sp, bold = true, maxLines = if (small) 2 else 1)
        Label(FreeTime.detail(n), cp { it.text2 }, if (small) 12.sp else 13.sp, maxLines = 2)
        // Today's bar under it, then the days after, as many as fit (owner's pick 1, 2026-12-23). Head, big line, what
        // is left (two lines) and the bar take about 140 dp. A narrow widget has no room for the days.
        val rows = if (small) 0 else ((room - 140f) / ROW).toInt().coerceIn(0, minOf(DAYS, later.size))
        if (rows == 0) Spacer(GlanceModifier.defaultWeight())
        val bar = n.bar
        if (bar.isNotEmpty()) Column(GlanceModifier.fillMaxWidth().padding(top = 8.dp)) {
            Bar(bar, width, if (small) 20f else 24f)
            Row(GlanceModifier.fillMaxWidth().padding(top = 2.dp)) {
                Label(DayFill.hm(bar.first().from), cp { it.muted }, 12.sp)
                Spacer(GlanceModifier.defaultWeight())
                Label(DayFill.hm(bar.last().to), cp { it.muted }, 12.sp)
            }
        }
        if (rows > 0) Column(GlanceModifier.fillMaxWidth().padding(top = 8.dp)) {
            Box(GlanceModifier.fillMaxWidth().height(1.dp).background(cp { it.divider })) {}
            later.take(rows).forEach { DayRow(it, width - DAY_NAME - DAY_HOURS) }
        }
    }

    /** A day to come: its name, its bar with the pink line where the partner is free too, and the free hours. */
    @Composable
    private fun DayRow(d: FreeTime.Day, width: Float) = Row(GlanceModifier.fillMaxWidth().height(ROW.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(Planner.SHORT_DAYS[d.date.dayOfWeek.ordinal] + " " + d.date.dayOfMonth, cp { it.text }, 12.sp, modifier = GlanceModifier.width(DAY_NAME.dp))
        Column(GlanceModifier.width(width.dp)) {
            Bar(FreeTime.bar(d), width, 16f, words = false)
            if (d.both.isNotEmpty()) BothLine(d.both, width)
        }
        // Amber while the shifts of that day are not posted: the number is without them.
        val ink = cp { if (d.free.isEmpty()) it.muted else if (!d.posted) it.amber else it.freeTime.text }
        val text = when {
            d.free.isNotEmpty() -> FreeTime.dur(d.total)
            d.away != null -> tr("ไม่อยู่", "Away")
            else -> tr("เต็ม", "Full")
        }
        Row(GlanceModifier.width(DAY_HOURS.dp), horizontalAlignment = Alignment.End) { Label(text, ink, 12.sp) }
    }

    /** Glance has no free drawing: the line is gaps and pink pieces side by side. */
    @Composable
    private fun BothLine(both: List<FreeTime.Span>, width: Float) {
        val dp = width / (FreeTime.BAR_TO - FreeTime.BAR_FROM)
        var at = FreeTime.BAR_FROM
        Row(GlanceModifier.width(width.dp).height(7.dp).padding(top = 3.dp)) {
            // Four stretches at most: a Row holds 10 children.
            both.sortedBy { it.from }.take(4).forEach { s ->
                val from = maxOf(s.from, at)
                val to = minOf(s.to, FreeTime.BAR_TO)
                if (to > from) {
                    Spacer(GlanceModifier.width(((from - at) * dp).dp))
                    Box(GlanceModifier.width(((to - from) * dp).dp).height(4.dp).cornerRadius(2.dp).background(cp { it.freeTime.both })) {}
                    at = to
                }
            }
        }
    }

    /** The bar in [width] dp. Glance keeps at most 10 children in a Row, so the stretches sit in groups. */
    @Composable
    private fun Bar(pieces: List<FreeTime.Piece>, width: Float, height: Float, words: Boolean = true) {
        val whole = pieces.sumOf { it.to - it.from }.toFloat()
        Row(GlanceModifier.width(width.dp).height(height.dp).cornerRadius(7.dp)) {
            pieces.chunked(8).forEach { group ->
                Row(GlanceModifier.fillMaxHeight()) {
                    group.forEach { p ->
                        val w = (p.to - p.from) / whole * width
                        // The 2 dp between stretches are the card showing through.
                        Box(GlanceModifier.width(w.dp).fillMaxHeight().padding(end = if (p === pieces.last() || w < 5f) 0.dp else 2.dp)) {
                            Box(GlanceModifier.fillMaxSize().background(cp { color(it, p.kind) }), contentAlignment = Alignment.Center) {
                                val text = if (words) FreeTime.short(p.kind) else ""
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
        private const val ROW = 30f
        private const val DAYS = 5
        private const val DAY_NAME = 46f
        private const val DAY_HOURS = 82f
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
