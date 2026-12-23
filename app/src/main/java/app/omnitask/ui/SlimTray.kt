@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.omnitask.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.omnitask.model.tr
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

/**
 * What the Tasks page hands to the floating tray in slim mode (owner's pick, 2026-12-01): its search and, in the calendar
 * view, the pencil to the frames and emoji page. A page that has the action sets it while it is on screen and clears it
 * on leaving, so the tray shows exactly the buttons the page in front has.
 */
class TrayHooks {
    var search by mutableStateOf<(() -> Unit)?>(null)
    /** Whether search is open, so its button shows as pressed. */
    var searchOn by mutableStateOf(false)
    var pencil by mutableStateOf<(() -> Unit)?>(null)
    /** What stands at the bottom of the page in front, above the system bar, that the ball rests above: the secretary's buttons and chat box. */
    var foot by mutableStateOf(0.dp)
}

/** Set only in slim mode on the phone's layout; null everywhere else, where the pages keep their own buttons. */
val LocalTrayHooks = staticCompositionLocalOf<TrayHooks?> { null }

/** Room the lists leave at the bottom for the tray's round button (56 dp and its margin): the ball starts 72 dp above the bottom; since 2026-12-02 it can be dragged elsewhere, and then this room stays empty. */
val SLIM_TRAY_CLEARANCE = 130.dp

/** Room at the end of a page that scrolls under the ball, so its last lines can be read. */
val TRAY_BALL_ROOM = 72.dp

/**
 * Slim mode's ⋯ ball (owner's picks, 2026-12-01): one round button that opens a row of round buttons: search, the pencil
 * (calendar view only) and add a task. It replaces the bottom bar, which held only the add button. Holding add still
 * notes by voice, as it did on the bar. Since 2026-12-02 (owner, mock way ข) it can be dragged anywhere on the screen,
 * like a chat bubble, stays where it is dropped and is remembered on the phone; a tap still opens the row, which opens
 * toward the side with more room. Since 2026-12-22 the row also has a folder that opens the saved links, with how many
 * are not seen yet ([unseen]).
 */
@Composable
fun SlimTray(hooks: TrayHooks, onAdd: () -> Unit, onVoice: () -> Unit, onBookmarks: () -> Unit, unseen: Int, modifier: Modifier = Modifier, keepClear: Dp = 0.dp) {
    var open by rememberSaveable { mutableStateOf(false) }
    // The tray steps aside while the keyboard is up, so it never covers the field being typed in; but while search is
    // open it stays, riding above the keyboard, so search can still be closed from it.
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    if (keyboard && !hooks.searchOn) return
    val actions = Places.trayActions(slim = true, rail = false, hasSearch = hooks.search != null, hasPencil = hooks.pencil != null)
    val context = LocalContext.current
    val density = LocalDensity.current
    BoxWithConstraints(
        // Kept clear of the status bar and the camera hole too, not only the bottom bar (reviewer, 2026-12-02).
        modifier.fillMaxSize()
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom))
            .windowInsetsPadding(WindowInsets.statusBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    ) {
        val areaW = constraints.maxWidth.toFloat()
        val areaH = constraints.maxHeight.toFloat()
        val ballPx = with(density) { 56.dp.toPx() }
        val margin = with(density) { 8.dp.toPx() }
        val gap = with(density) { 10.dp.toPx() }
        var spot by remember { mutableStateOf<TrayPlace.Spot?>(null) }
        // First the saved place (a share of the room), else the corner it always had: 14 dp from the right, 72 dp up.
        // What the page has at its bottom that the ball must not sit on; the saved place itself is left as it is.
        val lowest = areaH - with(density) { keepClear.toPx() }
        val here = TrayPlace.clamp(
            spot ?: TrayBallStore.read(context)?.let { TrayPlace.fromShare(it, areaW, areaH, ballPx, margin) }
                ?: TrayPlace.default(areaW, areaH, ballPx, with(density) { 14.dp.toPx() }, with(density) { 72.dp.toPx() }),
            areaW, lowest, ballPx, margin,
        )
        // The drag handler outlives this pass; it reads the place as it is now, not as it was when it was made.
        val hereNow by rememberUpdatedState(here)
        val room by rememberUpdatedState(TrayPlace.Spot(areaW, areaH))
        val low by rememberUpdatedState(lowest)
        val toLeft = TrayPlace.trayToLeft(here, areaW, ballPx)
        var trayW by remember { mutableStateOf(0) }
        var trayH by remember { mutableStateOf(0) }
        AnimatedVisibility(
            visible = open,
            modifier = Modifier
                .offset {
                    // Kept on the screen even when the ball sits near the middle of a narrow screen.
                    val want = if (toLeft) here.x - gap - trayW else here.x + ballPx + gap
                    val x = want.coerceIn(0f, (areaW - trayW).coerceAtLeast(0f))
                    val h = if (trayH > 0) trayH.toFloat() else ballPx
                    IntOffset(x.roundToInt(), (here.y + (ballPx - h) / 2).roundToInt())
                }
                .onSizeChanged { trayW = it.width; trayH = it.height },
            enter = fadeIn() + expandHorizontally(expandFrom = if (toLeft) Alignment.End else Alignment.Start),
            exit = fadeOut() + shrinkHorizontally(shrinkTowards = if (toLeft) Alignment.End else Alignment.Start),
        ) {
            Row(
                Modifier.clip(CircleShape).background(C.card).border(1.dp, C.cardBorder, CircleShape).padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                actions.forEach { a ->
                    when (a) {
                        Places.TrayAction.SEARCH -> TrayButton(Ic.search, tr("ค้นหา", "Search"), on = hooks.searchOn, onClick = { open = false; hooks.search?.invoke() })
                        Places.TrayAction.PENCIL -> TrayButton(Ic.pen, tr("ใส่กรอบและ Emoji", "Frames and emoji"), onClick = { open = false; hooks.pencil?.invoke() })
                        Places.TrayAction.BOOKMARKS -> Box {
                            TrayButton(Ic.folder, tr("บุ๊กมาร์ก ยังไม่ดู $unseen", "Bookmarks, $unseen not seen"), onClick = { open = false; onBookmarks() })
                            if (unseen > 0) Text(
                                if (unseen > 99) "99+" else "$unseen",
                                Modifier.align(Alignment.TopEnd).clip(CircleShape).background(C.red).padding(horizontal = 5.dp),
                                color = C.onAccent, fontSize = TS.micro, maxLines = 1,
                            )
                        }
                        Places.TrayAction.ADD -> TrayButton(
                            Ic.plus, tr("เพิ่มงาน", "New task"), onClick = { open = false; onAdd() },
                            onLongClick = { open = false; onVoice() }, longLabel = tr("จดด้วยเสียง", "Note by voice"),
                        )
                    }
                }
            }
        }
        Box(
            Modifier
                .offset { IntOffset(here.x.roundToInt(), here.y.roundToInt()) }
                .size(56.dp).clip(CircleShape).background(if (C.calm) C.raised else C.accent)
                .pointerInput(Unit) {
                    // Starts from where the ball is drawn now (clamped to the room it has now), so a ball squeezed up
                    // by the keyboard moves at once; the room is read fresh, so a changing room never cuts a drag off.
                    fun save() { spot?.let { TrayBallStore.write(context, TrayPlace.toShare(it, room.x, room.y, ballPx)) } }
                    detectDragGestures(
                        onDragStart = { open = false; spot = hereNow },
                        onDragEnd = { save() },
                        onDragCancel = { save() },
                    ) { change, drag ->
                        change.consume()
                        val from = spot ?: hereNow
                        spot = TrayPlace.clamp(TrayPlace.Spot(from.x + drag.x, from.y + drag.y), room.x, low, ballPx, margin)
                    }
                }
                .combinedClickable(onClick = { open = !open }),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                if (open) Ic.close else Ic.more,
                if (open) tr("ปิด", "Close") else tr("เครื่องมือ", "Tools"),
                tint = if (C.calm) C.accentText else C.onAccent, modifier = Modifier.size(24.dp),
            )
        }
    }
}

/** The ball's last place on this phone, as shares of the room (see [TrayPlace]); null until it was first moved. */
private object TrayBallStore {
    private const val PREFS = "slim_tray"

    fun read(context: android.content.Context): TrayPlace.Spot? {
        val p = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
        if (!p.contains("x") || !p.contains("y")) return null
        return TrayPlace.Spot(p.getFloat("x", 1f), p.getFloat("y", 1f))
    }

    fun write(context: android.content.Context, share: TrayPlace.Spot) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE).edit()
            .putFloat("x", share.x).putFloat("y", share.y).apply()
    }
}

@Composable
private fun TrayButton(
    icon: ImageVector, description: String, onClick: () -> Unit,
    on: Boolean = false, onLongClick: (() -> Unit)? = null, longLabel: String? = null,
) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(if (on) C.accentSoft else Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, onLongClickLabel = longLabel),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, description, tint = if (on) C.accentText else C.text2, modifier = Modifier.size(20.dp)) }
}
