package app.omnitask.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Bundle
import androidx.glance.LocalGlanceId
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import app.omnitask.MainActivity
import app.omnitask.R
import app.omnitask.data.CalendarReader
import app.omnitask.model.SecretaryCard
import app.omnitask.model.SecretaryDesk
import app.omnitask.model.SecretaryGuide
import app.omnitask.model.tr
import app.omnitask.notify.CalendarEvent
import app.omnitask.notify.Scheduler
import app.omnitask.ui.CalendarStyles
import app.omnitask.ui.NewLook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime
import app.omnitask.time.*

/**
 * The secretary on the home screen (owner picked ก, 2026-12-21, mock https://claude.ai/artifact/D4Q5JJpjgtD5wFTt6fyGv3):
 * the guide's bubbles as buttons ([SecretaryCard.bubbles]); a tap answers on the widget itself, by the chat's rules
 * ([SecretaryCard.answer]), with work as rows to tick. "‹ คำถามอื่น" goes back to the buttons, "เปิดในแอป" opens the
 * chat with the same question asked, and "ถามเลขา..." opens the chat to type (a widget cannot take typing). It never
 * scrolls (in a launcher stack a swipe changes the widget), so rows that do not fit become one "more" line. It is
 * drawn by a composition kept in the app, and its questions come through [MonthTapActivity] ([LiveWidgets]).
 */
class AssistantWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override val stateDefinition = PreferencesGlanceStateDefinition

    /** What the widget answers from: the tasks and calendar, and the guide's bubbles. */
    private class Source(val ctx: SecretaryDesk.Ctx, val guide: SecretaryGuide.Guide, val stamp: Long)

    private suspend fun load(context: Context, stamp: Long): Source = withContext(Dispatchers.IO) {
        val data = WidgetData.load(context)
        NewLook.load(context)
        CalendarStyles.load(context)
        val guide = SecretaryGuide.parse(runCatching { Scheduler.readVaultFile(context, SecretaryGuide.PATH) }.getOrNull())
        // Through the end of next month, for "next month"; the week and the day need less.
        val today = data.today
        val end = today.plusDays((today.lengthOfMonth() - today.dayOfMonth + 1).toLong()).plusMonths(1)
        val events: List<CalendarEvent> = runCatching { CalendarReader.events(context, today.atStartOfDay(), end.atStartOfDay()) }.getOrDefault(data.eventsAhead)
        val ctx = SecretaryDesk.Ctx(
            data.tasks, events, today, LocalDateTime.now(), NewLook.skippedFor(today),
            othersEvent = { CalendarStyles.label(it.calendarId) != null },
        )
        Source(ctx, guide, stamp)
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // Loaded with the saved stamp, so the composition does not load a second time on its first run.
        val first = load(context, getAppWidgetState(context, PreferencesGlanceStateDefinition, id)[STAMP] ?: 0L)
        provideContent {
            val state = currentState<Preferences>()
            val stamp = state[STAMP] ?: 0L
            var source by remember { mutableStateOf(first) }
            // A tick, an edit in the app or a calendar change sets a new stamp (see [LiveWidgets.refresh]): read everything again.
            LaunchedEffect(stamp) { if (stamp != source.stamp) source = load(context, stamp) }
            val bubbles = SecretaryCard.bubbles(source.guide)
            val asked = state[ASKED]?.let { label -> bubbles.firstOrNull { it.label == label } }
            val answer = asked?.let { SecretaryCard.answer(it, source.ctx, source.guide) }
            val size = LocalSize.current
            Column(
                GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(cp { it.card }).padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            ) {
                if (asked != null && answer != null) AnswerView(context, asked.label, answer, size.height.value)
                else Buttons(context, bubbles, size.width.value - 20, size.height.value)
            }
        }
    }

    companion object {
        /** The label of the bubble answered on the widget; absent shows the buttons. */
        internal val ASKED = stringPreferencesKey("asked")
        /** Changes when the vault or the calendar did, so the answer is worked out again (set by [LiveWidgets.refresh]). */
        internal val STAMP = LiveWidgets.STAMP

        private const val HEADER = 28f
        private const val CHIP_ROW = 42f
        private const val FIELD = 44f
        private const val LINE = 22f
        private const val WORK = 40f
        private const val BUTTONS = 44f
        /** Glance keeps at most 10 children in a Column. */
        private const val MAX_ROWS = 8

        /** Answers [label] on the widget, or shows the buttons again for an empty one (a tap, through [MonthTapActivity]). */
        internal suspend fun ask(context: Context, id: GlanceId, label: String) = LiveWidgets.show(context, ::AssistantWidget, id) {
            if (label.isEmpty()) it.remove(ASKED) else it[ASKED] = label
        }

        /** A tap that answers [label] on the widget, or shows the buttons again for an empty one (see [ask]). */
        @Composable
        private fun askAction(context: Context, label: String): androidx.glance.action.Action {
            val widgetId = LiveWidgets.key(context, LocalGlanceId.current)
            return MonthTapService.tapAction(context, widgetId, "ask/" + android.net.Uri.encode(label)) { putExtra(MonthTapService.EXTRA_ASK, label) }
        }

        /** Thai vowel and tone marks above or below a letter take no width of their own. */
        private fun spacing(c: Char) = c != '\u0E31' && c !in '\u0E34'..'\u0E3A' && c !in '\u0E47'..'\u0E4E'

        /** The bubbles packed into rows that fit [width] dp, by an estimate of each label's width. */
        internal fun rows(labels: List<String>, width: Float): List<List<Int>> {
            val rows = mutableListOf<MutableList<Int>>()
            var used = 0f
            labels.forEachIndexed { i, l ->
                val w = 24f + l.count(::spacing) * 7f + 6f
                if (rows.isEmpty() || used + w > width) { rows.add(mutableListOf()); used = 0f }
                rows.last().add(i)
                used += w
            }
            return rows
        }

        @Composable
        private fun ColumnScope.Buttons(context: Context, bubbles: List<SecretaryGuide.Bubble>, width: Float, height: Float) {
            Row(GlanceModifier.fillMaxWidth().height(HEADER.dp).clickable(open(context, MainActivity.ACTION_ASSISTANT)), verticalAlignment = Alignment.CenterVertically) {
                Label(tr("เลขา", "Secretary"), cp { it.accentText }, 13.sp, bold = true, modifier = GlanceModifier.padding(start = 4.dp))
            }
            val fit = ((height - 16 - HEADER - FIELD) / CHIP_ROW).toInt().coerceIn(0, MAX_ROWS)
            val order = withWeekShown(bubbles, width, fit)
            Column(GlanceModifier.fillMaxWidth().defaultWeight()) {
                rows(order.map { it.label }, width).take(fit).forEach { row ->
                    Row(GlanceModifier.fillMaxWidth().height(CHIP_ROW.dp), verticalAlignment = Alignment.CenterVertically) {
                        row.take(9).forEach { i -> Chip(context, order[i]) }
                    }
                }
            }
            Box(
                GlanceModifier.fillMaxWidth().height(40.dp).cornerRadius(14.dp).background(cp { it.raised })
                    .clickable(open(context, MainActivity.ACTION_ASSISTANT)).padding(start = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) { Label(tr("ถามเลขา...", "Ask the secretary..."), cp { it.faint }, 13.sp) }
        }

        /**
         * The owner asked for "this week" on the widget: when the rows that fit would leave it out, it takes the last
         * place that shows (what does not fit is one tap away in the chat).
         */
        internal fun withWeekShown(bubbles: List<SecretaryGuide.Bubble>, width: Float, fit: Int): List<SecretaryGuide.Bubble> {
            val week = bubbles.indexOfFirst { it.action == SecretaryGuide.Action.App(SecretaryGuide.Builtin.WEEK) }
            val visible = rows(bubbles.map { it.label }, width).take(fit).sumOf { minOf(it.size, 9) }
            if (week < 0 || week < visible || visible == 0) return bubbles
            val rest = bubbles.toMutableList().also { it.removeAt(week) }
            return rest.take(visible - 1) + bubbles[week] + rest.drop(visible - 1)
        }

        @Composable
        private fun Chip(context: Context, b: SecretaryGuide.Bubble) {
            // A bubble for Claude, or one only the app answers, opens the chat with it asked.
            val action = if (b.action is SecretaryGuide.Action.Claude || (b.action as? SecretaryGuide.Action.App)?.builtin == SecretaryGuide.Builtin.MORE) openAsked(context, b.label)
            else askAction(context, b.label)
            Box(GlanceModifier.height(CHIP_ROW.dp).padding(end = 6.dp), contentAlignment = Alignment.Center) {
                Box(
                    GlanceModifier.height(34.dp).cornerRadius(17.dp).background(cp { it.raised }).clickable(action).padding(start = 12.dp, end = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Label(b.label, cp { it.text }, 13.sp) }
            }
        }

        @Composable
        private fun ColumnScope.AnswerView(context: Context, label: String, a: SecretaryCard.Answer, height: Float) {
            Row(GlanceModifier.fillMaxWidth().height(HEADER.dp), verticalAlignment = Alignment.CenterVertically) {
                Label(a.title, cp { it.accentText }, 13.sp, bold = true, modifier = GlanceModifier.defaultWeight().padding(start = 4.dp))
            }
            // Rows take what the header and the buttons leave; the "more" line takes one slot when some do not fit.
            var room = height - 16 - HEADER - BUTTONS
            val shown = mutableListOf<SecretaryCard.Row>()
            for (r in a.rows) {
                val h = if (r is SecretaryCard.Row.Work) WORK else LINE
                val left = a.rows.size - shown.size - 1
                val reserve = if (left > 0) LINE else 0f
                if (room - h < reserve || shown.size >= MAX_ROWS) break
                shown.add(r)
                room -= h
            }
            val hidden = a.rows.size - shown.size
            Column(GlanceModifier.fillMaxWidth().defaultWeight()) {
                shown.forEach { r ->
                    when (r) {
                        is SecretaryCard.Row.Line -> Box(GlanceModifier.fillMaxWidth().height(LINE.dp).padding(start = 4.dp), contentAlignment = Alignment.CenterStart) {
                            Label(r.text, cp { it.text }, 13.sp)
                        }
                        is SecretaryCard.Row.Work -> WorkRow(context, r)
                    }
                }
                if (hidden > 0) Box(GlanceModifier.fillMaxWidth().height(LINE.dp).padding(start = 4.dp).clickable(openAsked(context, label)), contentAlignment = Alignment.CenterStart) {
                    Label(tr("อีก $hidden รายการ แตะเพื่อดูในแอป", "$hidden more, tap to see in the app"), cp { it.accentText }, 12.sp)
                }
            }
            Row(GlanceModifier.fillMaxWidth().height(BUTTONS.dp), verticalAlignment = Alignment.Bottom) {
                Pill(tr("‹ คำถามอื่น", "‹ Other questions"), askAction(context, ""), GlanceModifier.defaultWeight())
                Spacer(GlanceModifier.width(6.dp))
                Pill(tr("เปิดในแอป", "Open in app"), openAsked(context, label), GlanceModifier.defaultWeight())
            }
        }

        @Composable
        private fun Pill(text: String, action: androidx.glance.action.Action, modifier: GlanceModifier) {
            Box(modifier.height(38.dp).cornerRadius(14.dp).background(cp { it.raised }).clickable(action), contentAlignment = Alignment.Center) {
                Label(text, cp { it.text }, 12.5.sp)
            }
        }

        /** A task in an answer: the ring ticks it (the Today widget's way), the title opens the app, the note on the right. */
        @Composable
        private fun WorkRow(context: Context, r: SecretaryCard.Row.Work) {
            Row(GlanceModifier.fillMaxWidth().height(WORK.dp).clickable(open(context)), verticalAlignment = Alignment.CenterVertically) {
                Box(GlanceModifier.size(36.dp).clickable(actionRunCallback<TickAction>(actionParametersOf(RAW to r.task.raw))), contentAlignment = Alignment.Center) {
                    Image(ImageProvider(R.drawable.ic_w_ring), tr("ติ๊กเสร็จ", "Mark done"), GlanceModifier.size(18.dp), colorFilter = ColorFilter.tint(cp { it.accent }))
                }
                Label(r.task.title, cp { it.text }, 13.sp, modifier = GlanceModifier.defaultWeight())
                if (r.note.isNotBlank()) Label(r.note, cp { it.muted }, 11.5.sp, modifier = GlanceModifier.padding(start = 6.dp, end = 4.dp))
            }
        }

        /** Opens the secretary's chat with [label] asked there. */
        private fun openAsked(context: Context, label: String) = actionStartActivity(
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_ACTION, MainActivity.ACTION_ASSISTANT)
                .putExtra(MainActivity.EXTRA_ASK, label)
                // Distinct data keeps each question's PendingIntent separate.
                .setData(android.net.Uri.parse("omnitask://widget/ask/" + android.net.Uri.encode(label))),
        )
    }
}

class AssistantWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AssistantWidget()

    // The launcher asks for the widget (the widget just placed, its schedule, a new size): drawn in the app, not by
    // Glance's background job, which the phone holds while the app is frozen, so a new widget kept Glance's loading
    // circle (owner, 2026-12-21; see LiveWidgets).
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) =
        LiveWidgets.answer(this, context, ::AssistantWidget, appWidgetIds)

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) =
        LiveWidgets.answer(this, context, ::AssistantWidget, intArrayOf(appWidgetId), newOptions)

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        LiveWidgets.forget(appWidgetIds)
        super.onDeleted(context, appWidgetIds)
    }
}
