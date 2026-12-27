package app.omnitask.wear.face

import android.content.Context
import android.graphics.Color
import android.util.Log
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders.Box
import androidx.wear.protolayout.LayoutElementBuilders.Column
import androidx.wear.protolayout.LayoutElementBuilders.FONT_WEIGHT_BOLD
import androidx.wear.protolayout.LayoutElementBuilders.FONT_WEIGHT_NORMAL
import androidx.wear.protolayout.LayoutElementBuilders.FontStyle
import androidx.wear.protolayout.LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER
import androidx.wear.protolayout.LayoutElementBuilders.HORIZONTAL_ALIGN_START
import androidx.wear.protolayout.LayoutElementBuilders.LayoutElement
import androidx.wear.protolayout.LayoutElementBuilders.Row
import androidx.wear.protolayout.LayoutElementBuilders.Spacer
import androidx.wear.protolayout.LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE_END
import androidx.wear.protolayout.LayoutElementBuilders.Text
import androidx.wear.protolayout.LayoutElementBuilders.VERTICAL_ALIGN_CENTER
import androidx.wear.protolayout.LayoutElementBuilders.VERTICAL_ALIGN_TOP
import androidx.wear.protolayout.ModifiersBuilders.Background
import androidx.wear.protolayout.ModifiersBuilders.Clickable
import androidx.wear.protolayout.ModifiersBuilders.Corner
import androidx.wear.protolayout.ModifiersBuilders.Modifiers
import androidx.wear.protolayout.ModifiersBuilders.Padding
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import app.omnitask.model.WatchAgenda
import app.omnitask.model.tr
import app.omnitask.wear.PunchBell
import com.google.common.util.concurrent.ListenableFuture
import java.time.LocalDate
import java.time.ZoneId

/**
 * The widget a swipe from the watch face opens (owner's pick, 2026-12-26: "2 แถวใหญ่"): the two things that come next and
 * how many there are in all. A tap opens the details or the list. Nothing here ticks: a widget cannot tell a held finger
 * from a tap, and a tap may be a slip (owner: "Holding for prevent accidentally touch").
 */
class AgendaTile : TileService() {
    override fun onTileRequest(request: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> = now {
        PunchBell.words()
        val time = System.currentTimeMillis()
        val view = DialStore.agenda(this, time)
        TileBuilders.Tile.Builder().setResourcesVersion(NO_PICTURES)
            .setTileTimeline(Timeline.fromLayoutElement(layout(packageName, view)))
            // Until something in it changes by itself; a new list or a tick asks for it anew ([refresh]).
            .setFreshnessIntervalMillis((view?.changesIn(midnight()) ?: HOUR_MS).coerceIn(MINUTE_MS, HOUR_MS))
            .build()
    }

    override fun onTileResourcesRequest(request: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        now { ResourceBuilders.Resources.Builder().setVersion(NO_PICTURES).build() }

    private fun <T : Any> now(make: () -> T): ListenableFuture<T> = CallbackToFutureAdapter.getFuture { it.set(make()); "agenda" }

    private fun midnight() = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    companion object {
        private const val NO_PICTURES = "0"
        private const val MINUTE_MS = 60_000L
        private const val HOUR_MS = 3_600_000L

        private const val ROWS = 2
        private val WHITE = 0xFFECECF1.toInt()
        private val GREY = 0xFFA3A3AD.toInt()
        private val ROW = 0xFF1C1C20.toInt()
        private val BLUE = 0xFF0F6FA3.toInt()

        /** Has the watch draw the widget again, if it is on it. */
        fun refresh(context: Context) {
            runCatching { getUpdater(context).requestUpdate(AgendaTile::class.java) }.onFailure { Log.w("AgendaTile", "the widget was not told to redraw", it) }
        }

        internal fun layout(app: String, view: WatchAgenda.View?): LayoutElement {
            val all = open(app, TodoActivity::class.java.name, null)
            val column = Column.Builder().setWidth(expand()).setHorizontalAlignment(HORIZONTAL_ALIGN_CENTER)
            fun gap(height: Float) = column.addContent(Spacer.Builder().setHeight(dp(height)).build())
            gap(20f)
            val next = view?.next.orEmpty().take(ROWS)
            column.addContent(words(tr("ต่อไป", "Next"), 14f, WHITE, bold = true))
            gap(6f)
            if (view == null || next.isEmpty()) {
                gap(24f)
                val text = if (view == null) tr("อัปเดต Omni บนมือถือ แล้วเปิด 1 ครั้ง\nเพื่อส่งงานและนัดมาที่นี่", "Update Omni on the phone and open it once\nto send tasks and events here") else tr("เสร็จหมดแล้ว", "All done")
                column.addContent(words(text, 14f, GREY, lines = 3))
                gap(30f)
            }
            next.forEach { row ->
                column.addContent(row(app, view!!, row))
                gap(4f)
            }
            gap(2f)
            if (view != null) column.addContent(
                Box.Builder().setHeight(dp(36f)).setVerticalAlignment(VERTICAL_ALIGN_CENTER).setModifiers(
                    Modifiers.Builder().setClickable(all).setBackground(fill(BLUE, 18f)).setPadding(Padding.Builder().setStart(dp(18f)).setEnd(dp(18f)).build()).build(),
                ).addContent(words(tr("ทั้งหมด ${view.left}", "All ${view.left}"), 14f, WHITE)).build(),
            )
            return Box.Builder().setWidth(expand()).setHeight(expand()).setVerticalAlignment(VERTICAL_ALIGN_TOP)
                .setModifiers(Modifiers.Builder().setBackground(fill(Color.BLACK, 0f)).setClickable(all).build())
                .addContent(column.build()).build()
        }

        private fun row(app: String, view: WatchAgenda.View, row: WatchAgenda.Row): LayoutElement {
            val small = view.small(row)
            val text = Column.Builder().setWidth(expand()).setHorizontalAlignment(HORIZONTAL_ALIGN_START).addContent(words(row.item.title, 14f, WHITE))
            if (small.isNotEmpty()) text.addContent(words(small, 11f, GREY))
            val bar = Box.Builder().setWidth(dp(5f)).setHeight(dp(26f)).setModifiers(Modifiers.Builder().setBackground(fill(view.color(row), 3f)).build()).build()
            val inside = Row.Builder().setWidth(expand()).setVerticalAlignment(VERTICAL_ALIGN_CENTER)
                .addContent(bar).addContent(Spacer.Builder().setWidth(dp(12f)).build()).addContent(text.build()).build()
            val pill = Box.Builder().setWidth(expand()).setHeight(dp(50f)).setVerticalAlignment(VERTICAL_ALIGN_CENTER).setModifiers(
                Modifiers.Builder().setClickable(open(app, ItemActivity::class.java.name, row.item.id)).setBackground(fill(ROW, 18f))
                    .setPadding(Padding.Builder().setStart(dp(13f)).setEnd(dp(12f)).build()).build(),
            ).addContent(inside).build()
            return Box.Builder().setWidth(expand()).setModifiers(Modifiers.Builder().setPadding(Padding.Builder().setStart(dp(17f)).setEnd(dp(17f)).build()).build()).addContent(pill).build()
        }

        private fun fill(color: Int, corner: Float) = Background.Builder().setColor(argb(color)).setCorner(Corner.Builder().setRadius(dp(corner)).build()).build()

        private fun words(text: String, size: Float, color: Int, bold: Boolean = false, lines: Int = 1): LayoutElement =
            Text.Builder().setText(text).setMaxLines(lines).setOverflow(TEXT_OVERFLOW_ELLIPSIZE_END)
                .setFontStyle(FontStyle.Builder().setSize(sp(size)).setColor(argb(color)).setWeight(if (bold) FONT_WEIGHT_BOLD else FONT_WEIGHT_NORMAL).build()).build()

        private fun open(app: String, screen: String, id: String?): Clickable {
            val activity = ActionBuilders.AndroidActivity.Builder().setPackageName(app).setClassName(screen)
            if (id != null) activity.addKeyToExtraMapping(ItemActivity.ID, ActionBuilders.stringExtra(id))
            return Clickable.Builder().setId(id ?: "all").setOnClick(ActionBuilders.LaunchAction.Builder().setAndroidActivity(activity.build()).build()).build()
        }
    }
}
