package app.omnitask.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import app.omnitask.R
import app.omnitask.model.DayPlan
import app.omnitask.model.tr

/**
 * The overdue list on the home screen (owner picked W1, 2026-12-21): the work [DayPlan.lateTasks] returns, the same set
 * the Today widget and the Focus card count, oldest first. The circle ticks a task through [TickAction] (the Today
 * widget's way), the title opens the app, and rows are 40 dp so a thumb hits them. It never scrolls (in a launcher stack
 * a swipe changes the widget), so what does not fit is one line that opens the app.
 */
class OverdueWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = WidgetData.load(context)
        val late = DayPlan.lateTasks(data.plan, data.today)
        provideContent {
            val height = LocalSize.current.height.value
            // Rows take what the card's padding and header leave; when some do not fit, the "more" line takes one more slot.
            val room = height - PAD - HEADER
            val all = (room / ROW).toInt().coerceAtLeast(0)
            val shown = if (late.size <= all) late.size else ((room - MORE) / ROW).toInt().coerceAtLeast(0)
            Column(
                GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(cp { it.card }).padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 6.dp),
            ) {
                Row(GlanceModifier.fillMaxWidth().height(HEADER.dp).clickable(open(context)), verticalAlignment = Alignment.CenterVertically) {
                    Label(tr("⚠ เลยกำหนด", "⚠ Overdue"), cp { it.red }, 15.sp, bold = true, modifier = GlanceModifier.padding(start = 4.dp))
                    if (late.isNotEmpty()) Label("${late.size}", cp { it.muted }, 13.sp, modifier = GlanceModifier.padding(start = 8.dp))
                }
                if (late.isEmpty()) {
                    Box(GlanceModifier.fillMaxSize().clickable(open(context)), contentAlignment = Alignment.Center) {
                        Label(tr("ไม่มีงานเลยกำหนด", "Nothing overdue"), cp { it.faint }, 13.sp)
                    }
                } else {
                    late.take(shown).forEach { OverdueRow(context, it) }
                    if (late.size > shown) {
                        Box(GlanceModifier.fillMaxWidth().height(MORE.dp).padding(start = 4.dp).clickable(open(context)), contentAlignment = Alignment.CenterStart) {
                            Label(tr("อีก ${late.size - shown} งาน แตะเพื่อเปิดในแอป", "${late.size - shown} more, tap to open the app"), cp { it.accentText }, 12.sp)
                        }
                    }
                }
            }
        }
    }

    companion object {
        /** The card's padding top and bottom, in dp. */
        private const val PAD = 14f
        private const val HEADER = 36f
        /** A task row, at least the 40 dp a finger hits easily. */
        private const val ROW = 40f
        private const val MORE = 28f
    }
}

/** One overdue task: the ring to tick it, the title (opens the app), and how late it is on the right. */
@Composable
private fun OverdueRow(context: Context, late: DayPlan.LateTask) {
    // One day late is yellow, longer is red (owner's mock).
    val soon = late.days <= 1
    Row(GlanceModifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            GlanceModifier.size(40.dp).clickable(actionRunCallback<TickAction>(actionParametersOf(RAW to late.task.raw))),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                ImageProvider(R.drawable.ic_w_ring), tr("ติ๊กเสร็จ", "Mark done"), GlanceModifier.size(20.dp),
                colorFilter = ColorFilter.tint(if (soon) cp { it.amber } else cp { it.red }),
            )
        }
        Label(late.task.title, cp { it.text }, 14.sp, modifier = GlanceModifier.defaultWeight().padding(start = 2.dp).clickable(open(context)))
        Label(
            if (late.days == 1) tr("เมื่อวาน", "Yesterday") else tr("เลย ${late.days} วัน", "${late.days} days late"),
            if (soon) cp { it.amber } else cp { it.red }, 12.sp, bold = true, modifier = GlanceModifier.padding(start = 6.dp, end = 4.dp),
        )
    }
}

class OverdueWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OverdueWidget()
}
