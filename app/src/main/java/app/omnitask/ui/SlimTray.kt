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
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import app.omnitask.model.tr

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
}

/** Set only in slim mode on the phone's layout; null everywhere else, where the pages keep their own buttons. */
val LocalTrayHooks = staticCompositionLocalOf<TrayHooks?> { null }

/** Room the lists leave at the bottom for the tray's round button (56 dp and its margin, raised to 72 dp above the bottom: owner picked way ก, then asked for higher, mock way ข, 2026-12-02). */
val SLIM_TRAY_CLEARANCE = 130.dp

/**
 * Slim mode's bottom corner (owner's picks, 2026-12-01): one round ⋯ button that opens a row of round buttons to its left:
 * search, the pencil (calendar view only) and add a task. It replaces the bottom bar, which held only the add button.
 * Holding add still notes by voice, as it did on the bar.
 */
@Composable
fun SlimTray(hooks: TrayHooks, onAdd: () -> Unit, onVoice: () -> Unit, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    // The tray steps aside while the keyboard is up, so it never covers the field being typed in; but while search is
    // open it stays, riding above the keyboard, so search can still be closed from it.
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    if (keyboard && !hooks.searchOn) return
    val actions = Places.trayActions(slim = true, rail = false, hasSearch = hooks.search != null, hasPencil = hooks.pencil != null)
    Row(
        modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)).padding(end = 14.dp, bottom = 72.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedVisibility(
            visible = open,
            enter = fadeIn() + expandHorizontally(expandFrom = Alignment.End),
            exit = fadeOut() + shrinkHorizontally(shrinkTowards = Alignment.End),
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
                        Places.TrayAction.ADD -> TrayButton(
                            Ic.plus, tr("เพิ่มงาน", "New task"), onClick = { open = false; onAdd() },
                            onLongClick = { open = false; onVoice() }, longLabel = tr("จดด้วยเสียง", "Note by voice"),
                        )
                    }
                }
            }
        }
        Box(
            Modifier.size(56.dp).clip(CircleShape).background(if (C.calm) C.raised else C.accent)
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
