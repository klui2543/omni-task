package app.omnitask.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/** How far a drag must go before letting go turns to the other page; the calendar's own swipe uses 64dp too. */
private val TURN = 64.dp

/** A flick this fast (dp a second) decides by its direction, however short the drag was. */
private val FLICK = 400.dp

/** How long a page has been still before the one beside it is made, so making it never lands in a slide. */
internal const val WARM_MS = 300L

/** A touch this close to the end of a slide finds it finished: the page looks still, so a tap on it counts. */
private val NEAR = 24.dp

/** How the pages settle: about a third of a second across the screen. */
private const val STIFFNESS = 700f

/** False while a page is made ready beside the one on screen but not in sight; true as soon as a slide shows some of it. */
val LocalPageShown = compositionLocalOf { true }

/**
 * True only for the page on screen, not for the one a slide is bringing in (it may still go back). What one page at a
 * time may do (take the back key, open the keyboard or a dialog, put its buttons in the tray) waits for this.
 */
val LocalPageOnScreen = compositionLocalOf { true }

/** The slide between Tasks and the secretary, for the views inside Tasks that start it; null outside [SidePages]. */
val LocalSideSlide = staticCompositionLocalOf<SideSlide?> { null }

/**
 * One finger's slide from the page on screen to the one beside it. The view under the finger only starts it ([grab]);
 * from then on [SidePages] reads the finger itself, on its own box that stays still, and the views see a used touch.
 */
class SideSlide internal constructor(
    private val toSecretary: Boolean, private val scope: CoroutineScope,
    private val turnPx: Float, private val flickPx: Float, private val nearPx: Float,
    private val onStart: () -> Unit, private val onStay: () -> Unit, private val onTurn: (Boolean) -> Unit,
) {
    /** How far the page on screen is moved: right (above 0) from Tasks, left (below 0) from the secretary. */
    internal var off by mutableFloatStateOf(0f)
        private set
    internal var width = 0f
    internal var touching = false
        private set
    var grabbed = false
        private set
    /** The speed the finger left with, for a start that reaches [grab] just after a very quick flick has ended. */
    private var leftWith: Float? = null
    private var settling: Job? = null
    /** Where the pages are settling to. */
    private var target = 0f

    internal fun down() {
        touching = true
        leftWith = null
        // Caught on its way: the finger holds the pages where they are.
        // Asked of the job, not of [off]: after a hard flick the pages stand at the end while the spring still runs.
        val moving = settling?.isActive == true
        settling?.cancel()
        val near = moving && abs(target - off) < nearPx
        if (near) end()
        grabbed = moving && !near
    }

    /** Takes the drag over for the pages, from [dx] of finger travel; false when it goes the way that has no page. */
    fun grab(dx: Float): Boolean {
        if (grabbed) return true
        if (dx == 0f || (dx > 0f) != toSecretary || (!touching && leftWith == null)) return false
        grabbed = true
        onStart()
        move(dx)
        leftWith?.let { settle(it) }
        return true
    }

    internal fun move(dx: Float) = put(off + dx)

    private fun put(x: Float) {
        off = if (toSecretary) x.coerceIn(0f, width) else x.coerceIn(-width, 0f)
    }

    internal fun up(velocity: Float) {
        touching = false
        leftWith = velocity
        if (grabbed) settle(velocity)
    }

    /** The system took the touch away (its back gesture, a screenshot): not the owner's choice, so the pages go back. */
    internal fun cancel() {
        touching = false
        leftWith = null
        if (grabbed) settle(0f, mayTurn = false)
    }

    private fun end() {
        put(target)
        if (target != 0f) onTurn(toSecretary) else onStay()
    }

    private fun settle(velocity: Float, mayTurn: Boolean = true) {
        // Dragged back all the way: nothing left to move.
        if (off == 0f) { target = 0f; onStay(); return }
        val way = if (toSecretary) 1f else -1f
        val turn = mayTurn && when {
            velocity * way > flickPx -> true
            velocity * way < -flickPx -> false
            else -> off * way > turnPx
        }
        target = if (turn) way * width else 0f
        settling = scope.launch {
            // The threshold ends the spring within a pixel, not after a long invisible tail.
            animate(off, target, velocity, spring(Spring.DampingRatioNoBouncy, STIFFNESS, 1f)) { v, _ -> put(v) }
            end()
        }
    }
}

/**
 * Tasks and the secretary, side by side: a drag to the right on the calendar brings the secretary in with the finger,
 * a drag to the left anywhere on the secretary brings the calendar back (owner, 2026-12-23: "สองหน้าเลื่อนคู่กัน", the
 * real pages, headers and all, in place of an empty page with a name on it). The page beside is made ready, out of
 * sight, once the one on screen is still ([ready] and [WARM_MS]), and made anew after every turn and on a new [day], so
 * each still opens as a new page. [onStart] is told when a slide starts, then [onTurn] or [onStay] how it ended. Without [toSecretary] (the old look) only the way back slides.
 */
@Composable
fun SidePages(
    secretary: Boolean, toSecretary: Boolean, ready: Boolean, day: Any?,
    onStart: (toSecretary: Boolean) -> Unit, onStay: () -> Unit, onTurn: (toSecretary: Boolean) -> Unit,
    tasksPage: @Composable () -> Unit, secretaryPage: @Composable () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val start by rememberUpdatedState(onStart)
    val stay by rememberUpdatedState(onStay)
    val turn by rememberUpdatedState(onTurn)
    // A new slide for each page on screen: it stands still again in the same frame the pages change places.
    val slide = remember(secretary, density) {
        with(density) { SideSlide(!secretary, scope, TURN.toPx(), FLICK.toPx(), NEAR.toPx(), { start(!secretary) }, { stay() }, { turn(it) }) }
    }
    val both = secretary || toSecretary
    var warm by remember(secretary, day) { mutableStateOf(false) }
    LaunchedEffect(secretary, both, ready, day) {
        if (!both || !ready) return@LaunchedEffect
        do delay(WARM_MS) while (slide.touching)
        warm = true
    }
    val sliding by remember(slide) { derivedStateOf { slide.off != 0f } }

    @Composable
    fun Page(isSecretary: Boolean, content: @Composable () -> Unit) {
        val onScreen = isSecretary == secretary
        if (!onScreen && !warm && !sliding) return
        val shown = onScreen || sliding
        Box(
            Modifier.layout { m, c ->
                val p = m.measure(c)
                layout(p.width, p.height) {
                    if (shown) p.placeWithLayer(0, 0) {
                        translationX = slide.off + if (onScreen) 0f else if (isSecretary) -slide.width else slide.width
                    }
                }
            }.then(if (shown) Modifier else Modifier.clearAndSetSemantics { }),
        ) {
            CompositionLocalProvider(LocalPageShown provides shown, LocalPageOnScreen provides onScreen, LocalSideSlide provides slide.takeIf { both }) { content() }
        }
    }

    Box(
        // Clipped, so on a wide screen the page coming in does not draw over the side rail.
        Modifier.fillMaxSize().clipToBounds()
            .layout { m, c -> val p = m.measure(c); slide.width = p.width.toFloat(); layout(p.width, p.height) { p.place(0, 0) } }
            .pointerInput(slide) {
                val speed = VelocityTracker()
                awaitEachGesture {
                    // Before the views (Initial), so a slide under way is never read as a tap or a scroll by one of them.
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    speed.resetTracking()
                    speed.addPointerInputChange(down)
                    slide.down()
                    if (slide.grabbed) down.consume()
                    try {
                        do {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            val c = e.changes.firstOrNull { it.id == down.id }
                            val last = e.changes.none { it.pressed }
                            // A touch the system takes away ends with an up that is used already, before anyone here saw it.
                            if (slide.touching && last && e.changes.any { it.isConsumed }) slide.cancel()
                            if (c != null && slide.touching) {
                                speed.addPointerInputChange(c)
                                if (slide.grabbed) slide.move(c.positionChange().x)
                                // The slide ends with its own finger, even with another still down.
                                if (last || slide.grabbed && !c.pressed) slide.up(speed.calculateVelocity().x)
                                // Lifted without a slide, another finger still down: that one is not followed, so it may not start one.
                                else if (!c.pressed) slide.cancel()
                            }
                            if (slide.grabbed) e.changes.forEach { it.consume() }
                        } while (!last)
                    } finally {
                        if (slide.touching) slide.cancel()
                    }
                }
            }
            // The secretary's rows that scroll sideways, its field and its list take their drags first; what is left starts the slide.
            .pointerInput(slide) {
                if (secretary) detectHorizontalDragGestures { change, dx -> if (slide.grab(dx)) change.consume() }
            },
    ) {
        key("tasks") { Page(false, tasksPage) }
        key("secretary") { Page(true, secretaryPage) }
    }
}

/** For the task views' [pager]: a drag to the right that its first page has no use for slides to the secretary. */
internal class SlideFromPager(private val pager: PagerState, private val slide: SideSlide) : NestedScrollConnection {
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (source == NestedScrollSource.UserInput && available.x > 0f && !pager.canScrollBackward && slide.grab(available.x)) Offset(available.x, 0f) else Offset.Zero

    /** The slide has its own ending; the pager must not turn or stretch as well. */
    override suspend fun onPreFling(available: Velocity): Velocity = if (slide.grabbed) available else Velocity.Zero
}
