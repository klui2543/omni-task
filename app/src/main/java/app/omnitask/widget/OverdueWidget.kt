package app.omnitask.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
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
import androidx.glance.layout.Spacer
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.unit.ColorProvider
import app.omnitask.MainActivity
import app.omnitask.R
import app.omnitask.model.DayPlan
import app.omnitask.model.Task
import app.omnitask.model.tr

/**
 * The overdue list on the home screen (owner picked W1, 2026-12-21): the work [DayPlan.lateTasks] returns, the same set
 * the Today widget and the Focus card count, oldest first. The circle ticks a task through [TickAction] (the Today
 * widget's way), the title opens that task, the head opens the app's task list with overdue on top, and rows are 40 dp tall (44 with their gap) so a thumb hits them. It never scrolls (in a launcher stack
 * a swipe changes the widget), so what does not fit is one line that opens that list too.
 */
class OverdueWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = WidgetData.load(context)
        val late = DayPlan.lateTasks(data.plan, data.today)
        provideContent {
            val height = LocalSize.current.height.value
            // Rows take what the card's padding and header leave; when some do not fit, the "more" line takes one slot.
            // Glance keeps at most 10 children in a Column, so the rows sit in their own Column with at most
            // MAX_ROWS of them and the "more" line, and the "more" count is what is hidden by size or by that cap.
            val room = height - PAD - HEADER
            val all = (room / ROW).toInt().coerceAtLeast(0)
            val fit = if (late.size <= all) late.size else ((room - MORE) / ROW).toInt().coerceAtLeast(0)
            val shown = minOf(fit, MAX_ROWS)
            Column(
                GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(cp { it.card }).padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 6.dp),
            ) {
                Row(GlanceModifier.fillMaxWidth().height(HEADER.dp).clickable(open(context, MainActivity.ACTION_OVERDUE)), verticalAlignment = Alignment.CenterVertically) {
                    Label(tr("เลยกำหนด", "Overdue"), cp { it.red }, 15.sp, bold = true, modifier = GlanceModifier.padding(start = 4.dp))
                    Spacer(GlanceModifier.defaultWeight())
                    // The count is a red pill with white text (the mock the owner picked).
                    if (late.isNotEmpty()) Box(
                        GlanceModifier.cornerRadius(11.dp).background(cp { it.red }).padding(start = 9.dp, end = 9.dp, top = 2.dp, bottom = 2.dp),
                        contentAlignment = Alignment.Center,
                    ) { Label("${late.size}", ColorProvider(Color.White), 13.sp, bold = true) }
                    Spacer(GlanceModifier.width(4.dp))
                }
                if (late.isEmpty()) {
                    Box(GlanceModifier.fillMaxSize().clickable(open(context, MainActivity.ACTION_OVERDUE)), contentAlignment = Alignment.Center) {
                        Label(tr("ไม่มีงานเลยกำหนด", "Nothing overdue"), cp { it.faint }, 13.sp)
                    }
                } else {
                    Column(GlanceModifier.fillMaxWidth()) {
                        late.take(shown).forEach { OverdueRow(context, it) }
                        if (late.size > shown) {
                            Box(GlanceModifier.fillMaxWidth().height(MORE.dp).padding(start = 4.dp).clickable(open(context, MainActivity.ACTION_OVERDUE)), contentAlignment = Alignment.CenterStart) {
                                Label(tr("อีก ${late.size - shown} งาน แตะเพื่อเปิดในแอป", "${late.size - shown} more, tap to open the app"), cp { it.accentText }, 12.sp)
                            }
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
        /** A task row: 40 dp a finger hits easily, and 4 dp of gap under it. */
        private const val ROW = 44f
        private const val MORE = 28f
        /** Rows shown at most: with the "more" line that is 9 children, under Glance's 10. */
        private const val MAX_ROWS = 8
    }
}

/** One overdue task: how late it is on the right, amber for one day and red for longer (owner's mock). */
@Composable
internal fun OverdueRow(context: Context, late: DayPlan.LateTask) = TaskRow(
    late.task, actionStartActivity(taskIntent(context, late.task)), if (late.days <= 1) cp { it.amber } else cp { it.red },
    if (late.days == 1) tr("เมื่อวาน", "Yesterday") else tr("เลย ${late.days} วัน", "${late.days} days late"),
)

/** A task on a raised rounded row, 44 dp with its gap: a 3 dp bar, the ring to tick it, the title ([open] on a tap), [right] in [tone]. */
@Composable
internal fun TaskRow(task: Task, open: Action, tone: ColorProvider, right: String, bold: Boolean = true) {
    Box(GlanceModifier.fillMaxWidth().height(44.dp).padding(bottom = 4.dp)) {
        Row(GlanceModifier.fillMaxSize().cornerRadius(12.dp).background(cp { it.raised }).clickable(open), verticalAlignment = Alignment.CenterVertically) {
            Spacer(GlanceModifier.width(6.dp))
            Box(GlanceModifier.width(3.dp).height(24.dp).cornerRadius(2.dp).background(tone)) {}
            Box(
                GlanceModifier.size(40.dp).clickable(actionRunCallback<TickAction>(actionParametersOf(RAW to task.raw))),
                contentAlignment = Alignment.Center,
            ) {
                Image(ImageProvider(R.drawable.ic_w_ring), tr("ติ๊กเสร็จ", "Mark done"), GlanceModifier.size(20.dp), colorFilter = ColorFilter.tint(tone))
            }
            Label(task.title, cp { it.text }, 14.sp, modifier = GlanceModifier.defaultWeight().padding(start = 2.dp))
            Label(right, tone, 12.sp, bold = bold, modifier = GlanceModifier.padding(start = 6.dp, end = 8.dp))
        }
    }
}

class OverdueWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OverdueWidget()
}
