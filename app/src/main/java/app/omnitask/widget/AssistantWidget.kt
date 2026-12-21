package app.omnitask.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Bundle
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
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.state.PreferencesGlanceStateDefinition
import app.omnitask.MainActivity
import app.omnitask.model.Appearance
import app.omnitask.model.Lang
import app.omnitask.model.load
import app.omnitask.model.SecretaryCard
import app.omnitask.model.SecretaryGuide
import app.omnitask.model.tr
import app.omnitask.notify.Scheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The secretary on the home screen: the guide's bubbles as buttons ([SecretaryCard.bubbles]). A tap opens the chat
 * in the app with that question asked; the widget no longer answers on itself (owner, 2026-12-21: "touch then just
 * go to the app is fine", after answers on the widget kept lagging). "ถามเลขา..." opens the chat to type. It never
 * scrolls (in a launcher stack a swipe changes the widget). It is drawn by a composition kept in the app ([LiveWidgets]).
 * [ASKED] and [ask] stay only so a widget placed before this change, or a tap already queued, still lands on the buttons.
 */
class AssistantWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact
    override val stateDefinition = PreferencesGlanceStateDefinition

    /** What the widget draws from: the guide's bubbles (it no longer answers, so it reads no tasks or calendar). */
    private class Source(val guide: SecretaryGuide.Guide, val stamp: Long)

    private suspend fun load(context: Context, stamp: Long): Source = withContext(Dispatchers.IO) {
        Lang.load(context)
        Appearance.load(context)
        Source(SecretaryGuide.parse(runCatching { Scheduler.readVaultFile(context, SecretaryGuide.PATH) }.getOrNull()), stamp)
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
            val size = LocalSize.current
            Column(
                GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(cp { it.card }).padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            ) {
                Buttons(context, bubbles, size.width.value - 20, size.height.value)
            }
        }
    }

    companion object {
        /** Kept from when the widget answered on itself; cleared, never read for drawing. */
        internal val ASKED = stringPreferencesKey("asked")
        /** Changes when the vault or the calendar did, so the answer is worked out again (set by [LiveWidgets.refresh]). */
        internal val STAMP = LiveWidgets.STAMP

        private const val HEADER = 28f
        private const val CHIP_ROW = 42f
        private const val FIELD = 44f
        /** Glance keeps at most 10 children in a Column. */
        private const val MAX_ROWS = 8

        /** A tap queued through [MonthTapActivity] before answers left the widget: shows the buttons. */
        internal suspend fun ask(context: Context, id: GlanceId, label: String) = LiveWidgets.show(context, ::AssistantWidget, id) {
            it.remove(ASKED)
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
            // Every bubble opens the chat with it asked: answering on the widget was dropped (owner, 2026-12-21:
            // "touch then just go to the app is fine").
            val action = openAsked(context, b.label)
            Box(GlanceModifier.height(CHIP_ROW.dp).padding(end = 6.dp), contentAlignment = Alignment.Center) {
                Box(
                    GlanceModifier.height(34.dp).cornerRadius(17.dp).background(cp { it.raised }).clickable(action).padding(start = 12.dp, end = 12.dp),
                    contentAlignment = Alignment.Center,
                ) { Label(b.label, cp { it.text }, 13.sp) }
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
