package app.omnitask.wear.face

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.omnitask.model.Countdown
import app.omnitask.model.WatchAgenda
import app.omnitask.model.tr
import app.omnitask.wear.Label
import app.omnitask.wear.W
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/**
 * A week of days to pick one from, and what is on it (owner, 2026-12-26: "If over 7 days switch to weekly to select the date
 * we want to see like Samsung calendar on Galaxy watch"). A swipe along the days turns the week, the bezel goes a day at a
 * time, and a swipe to the right below them goes back.
 */
class WeekActivity : AgendaScreen() {
    @Composable
    override fun Screen(view: WatchAgenda.View) = Week(view, onOpen = ::open, onHeld = ::held)
}

/** The Sunday that [day]'s week starts with, as in the phone's month. Day 0 was a Thursday. */
internal fun sunday(day: Int): Int = day - Math.floorMod(day + 4, 7)

@Composable
internal fun Week(view: WatchAgenda.View, onOpen: (WatchAgenda.Row) -> Unit, onHeld: (WatchAgenda.Row) -> Unit) {
    val days = view.days
    val first = sunday(days.first)
    var picked by rememberSaveable { mutableIntStateOf(view.today) }
    // The days known move on with a new list.
    val day = picked.coerceIn(days)
    val page = (sunday(day) - first) / 7
    val pager = rememberPagerState(page) { (sunday(days.last) - first) / 7 + 1 }
    val now by rememberUpdatedState(Triple(day, page, days))
    // Only a finger on the strip moves the day along with the week; the bezel moves the week along with the day.
    var dragged by remember { mutableStateOf(false) }
    LaunchedEffect(pager) { pager.interactionSource.interactions.collect { if (it is DragInteraction.Start) dragged = true } }
    LaunchedEffect(pager) {
        // The page it comes to rest on; settledPage is already the new one while the strip still glides.
        snapshotFlow { if (pager.isScrollInProgress) null else pager.currentPage }.collect { rest ->
            if (rest == null) return@collect
            val (at, from, known) = now
            if (!dragged) {
                // The bezel was turned while a swiped strip still glided: the strip goes to the day's own week.
                if (rest != from) this@LaunchedEffect.launch { pager.animateScrollToPage(from) }
                return@collect
            }
            dragged = false
            picked = (at + (rest - from) * 7).coerceIn(known)
        }
    }
    LaunchedEffect(page) { if (!dragged && pager.currentPage != page) pager.animateScrollToPage(page) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(
        Modifier.fillMaxSize().background(Color.Black)
            .onRotaryScrollEvent { e ->
                if (e.verticalScrollPixels != 0f) {
                    dragged = false
                    picked = (now.first + if (e.verticalScrollPixels > 0) 1 else -1).coerceIn(days)
                }
                true
            }
            .focusRequester(focus).focusable(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val date = LocalDate.fromEpochDays(day)
        Label("${Countdown.monthShort(date)} ${date.year}", size = 13, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
        HorizontalPager(pager, Modifier.padding(top = 2.dp).height(58.dp).fillMaxWidth().padding(horizontal = 14.dp)) { week ->
            Row(Modifier.fillMaxSize()) {
                for (d in first + week * 7 until first + week * 7 + 7) Day(view, d, d == day, d in days, Modifier.weight(1f)) { dragged = false; picked = d }
            }
        }
        key(day) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 17.dp, end = 17.dp, top = 4.dp, bottom = 55.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val rows = remember(view) { view.on(day) }
                rows.forEach { row -> key(row.item.id) { AgendaRow(view, row, onOpen, onHeld, inDay = true) } }
                if (rows.isEmpty()) Label(tr("ว่าง ไม่มีงานหรือนัด", "Free, no tasks or events"), W.muted, 13, modifier = Modifier.padding(top = 24.dp))
            }
        }
    }
}

@Composable
private fun Day(view: WatchAgenda.View, day: Int, picked: Boolean, known: Boolean, modifier: Modifier, onPick: () -> Unit) {
    val date = LocalDate.fromEpochDays(day)
    val color = if (picked) Color(0xFF0E0E10) else if (day == view.today) Sky else W.text
    Column(
        modifier.fillMaxHeight().alpha(if (known) 1f else .3f).clickable(enabled = known, onClick = onPick).semantics(mergeDescendants = true) {
            selected = picked
            contentDescription = Countdown.day(date)
        },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Label(Countdown.weekdayShort(date).removeSuffix("."), if (day == view.today) Sky else W.muted, 10, maxLines = 1)
        Box(Modifier.size(26.dp).clip(CircleShape).background(if (picked) Color(0xFFECECF1) else Color.Transparent), contentAlignment = Alignment.Center) {
            Label("${date.dayOfMonth}", color, 14, if (day == view.today) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
        }
        val dots = remember(view) { if (known) view.dots(day) else emptyList() }
        Row(Modifier.padding(top = 2.dp).height(5.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            dots.forEach { Box(Modifier.size(5.dp).clip(CircleShape).background(Color(it))) }
        }
    }
}

private val Sky = Color(0xFF4FC0F5)
