package app.omnitask.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.channels.Channel
import androidx.compose.foundation.MutatePriority
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.State
import kotlinx.coroutines.CoroutineScope
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.omnitask.model.AgendaGroups
import app.omnitask.model.AgendaItem
import app.omnitask.model.Countdown
import app.omnitask.model.DateBucket
import app.omnitask.notify.CalendarEvent
import androidx.compose.ui.text.style.TextOverflow
import app.omnitask.model.GroupBy
import app.omnitask.model.Priority
import app.omnitask.model.Projects
import app.omnitask.model.SortBy
import app.omnitask.model.Status
import app.omnitask.model.Task
import app.omnitask.model.TaskKind
import app.omnitask.model.TaskQuery
import app.omnitask.model.label
import app.omnitask.model.tr
import app.omnitask.time.now
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

private enum class Sheet { FILTER, SORT }

/**
 * The task list and the views over the same filtered tasks (Kanban, Matrix, Gantt, calendar) behind one switch at the
 * top. [layout] is null for the list. A view takes the whole screen, so on wide screens only the list keeps a reading width.
 */
@Composable
fun TasksScreen(
    state: UiState, vm: TaskViewModel, onOpen: (Task) -> Unit, onSecretary: () -> Unit, onSettings: (() -> Unit)? = null,
    /** Slim mode on the side rail: the app's menu (vault folder, reload), which Focus carries otherwise. */
    menu: (@Composable () -> Unit)? = null,
) {
    val q = state.query
    // In the old look the view last used stays while the app is open, kept by the view model as the tab comes and goes.
    val layout = state.tasksLayout
    // A date opened from the widget or a reminder shows the calendar for now; the view kept for next time stays.
    LaunchedEffect(state.calendarDay) { if (state.calendarDay != null) vm.setTasksLayout(Mode.CALENDAR, keep = false) }
    // The new look turns the views into pages (see [TASK_PAGES]); the pager follows [layout] and the other way round.
    // Each time the tab opens it starts on the calendar, the main view (the owner's word); keep = false leaves the
    // view the old look saved. The pages wait for this one effect so they never first show the previous layout.
    // [started] is saved with the screen: a fold, rotation or theme change recreates the activity and must not send
    // the user back to the calendar, while leaving the tab drops the saved state so the next entry resets again.
    val pager = if (NewLook.on) rememberPagerState(initialPage = FIRST_VIEW_PAGE) { FIRST_VIEW_PAGE + TASK_PAGES.size } else null
    var pagesReady by remember { mutableStateOf(pager == null) }
    var started by rememberSaveable { mutableStateOf(false) }
    if (pager != null) LaunchedEffect(Unit) {
        if (!started) {
            vm.setTasksLayout(Mode.CALENDAR, keep = false)
            started = true
        }
        pagesReady = true
        app.omnitask.widget.WidgetLog.add("tasks tab: pages ready, layout ${vm.state.value.tasksLayout}")
    }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var searching by remember { mutableStateOf(q.text.isNotEmpty()) }
    val listState = rememberLazyListState()
    // Opening search puts the cursor in the field, so finding a task is one tap and then typing.
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(searching) { if (searching) runCatching { searchFocus.requestFocus() } }
    // Typing in search swaps the view for the results page; the filters and views come back when the field is empty.
    val showingResults = searching && q.text.isNotBlank()
    // After an event in the results was tapped: the search to go back to, the event, and the view that was open.
    var backTo by remember { mutableStateOf<Triple<String, CalendarEvent, Mode?>?>(null) }
    var onTop by remember { mutableStateOf(false) }
    // The overdue widget asked for the list. After the effect above, so a tab just opened ends on the list, not on the calendar.
    LaunchedEffect(state.overdueAsk) {
        if (state.overdueAsk) {
            searching = false
            backTo = null
            sheet = null
            vm.showOverdueList()
            listState.requestScrollToItem(0)
            onTop = true
            vm.requestOverdue(false)
        }
    }
    // The notes are read again as the app comes back: an overdue group new since then (the app stood open overnight)
    // goes in above the first group, and the list would stay on that one. Until read, and unless scrolled, stay on top.
    LaunchedEffect(onTop) {
        if (onTop) listState.interactionSource.interactions.collect { if (it is DragInteraction.Start) onTop = false }
    }
    LaunchedEffect(onTop, state.tasks, state.today, state.loading) {
        if (!onTop) return@LaunchedEffect
        listState.requestScrollToItem(0)
        if (!state.loading) onTop = false
    }
    val openEvent: (CalendarEvent) -> Unit = { e ->
        backTo = Triple(q.text, e, layout)
        searching = false
        vm.setQuery(q.copy(text = ""))
        vm.requestCalendar(e.begin.date)
    }

    // Search and its pressed look, for the tray's button while the tray stands in for the header's.
    val trayHooks = LocalTrayHooks.current
    val toggleSearch = {
        searching = !searching
        backTo = null
        if (!searching) vm.setQuery(q.copy(text = ""))
    }
    if (trayHooks != null) {
        val toggleNow by rememberUpdatedState(toggleSearch)
        DisposableEffect(trayHooks) {
            trayHooks.search = { toggleNow() }
            onDispose { trayHooks.search = null; trayHooks.searchOn = false }
        }
        SideEffect { trayHooks.searchOn = searching }
    }

    val header: @Composable () -> Unit = {
        Column {
            Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("งาน", "Tasks"), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, color = C.text)
                // Slim mode on a phone: search is a button of the floating tray (SlimTray) instead.
                if (trayHooks == null) SquareButton(Ic.search, tr("ค้นหา", "Search"), toggleSearch, filled = searching)
                // Slim mode: Settings has no tab, so its gear sits here (see Places.gearOnTasks).
                onSettings?.let { SquareButton(Ic.gear, tr("ตั้งค่า", "Settings"), it) }
                menu?.invoke()
            }
            if (searching) {
                BasicTextField(
                    value = q.text,
                    onValueChange = { vm.setQuery(q.copy(text = it)) },
                    singleLine = true,
                    textStyle = TextStyle(color = C.text, fontSize = TS.body, fontFamily = AppFont),
                    cursorBrush = SolidColor(C.accent),
                    modifier = Modifier.padding(top = 10.dp).fillMaxWidth().focusRequester(searchFocus).clip(RoundedCornerShape(12.dp)).background(C.card)
                        .border(1.dp, C.cardBorder, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
                    decorationBox = { inner ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) {
                                if (q.text.isEmpty()) Text(tr("ค้นหางานและปฏิทิน", "Search tasks and calendar"), color = C.faint, fontSize = TS.body)
                                inner()
                            }
                            if (q.text.isNotEmpty()) Icon(
                                Ic.close, tr("ล้างคำค้น", "Clear"), tint = C.muted,
                                modifier = Modifier.padding(start = 8.dp).size(18.dp).clip(CircleShape).clickable { vm.setQuery(q.copy(text = "")) },
                            )
                        }
                    },
                )
            }
            // One row: the filter, the views to choose from (one at a time), and sorting where it applies.
            if (!showingResults) Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val active = q.activeFilters + if (q.text.isNotBlank()) 1 else 0
                ToolButton(if (active > 0) tr("กรอง $active", "Filter $active") else tr("กรอง", "Filter"), active > 0, Ic.filter) { sheet = Sheet.FILTER }
                val views = listOf<Pair<Mode?, String>>(null to tr("รายการ", "List")) + Mode.entries.map { it to it.label }
                if (NewLook.on) {
                    // The new look: one button for the view (the owner's pick over page name tabs, 2026-12-21); a
                    // swipe left goes through the same views in turn, and a swipe right from the calendar opens the secretary.
                    // Listed in the pages' order, the calendar (the default) first; the button is lit off the default.
                    var choosing by remember { mutableStateOf(false) }
                    Box(Modifier.weight(1f)) {
                        ToolButton(tr("มุมมอง: ", "View: ") + views.first { it.first == layout }.second, layout != Mode.CALENDAR) { choosing = true }
                        androidx.compose.material3.DropdownMenu(choosing, { choosing = false }, containerColor = C.raised) {
                            TASK_PAGES.map { m -> views.first { it.first == m } }.forEach { (m, label) ->
                                androidx.compose.material3.DropdownMenuItem(
                                    text = { Text(label, color = if (m == layout) C.accentText else C.text, fontSize = TS.body, fontWeight = if (m == layout) FontWeight.SemiBold else FontWeight.Normal) },
                                    onClick = { choosing = false; vm.setTasksLayout(m) },
                                )
                            }
                        }
                    }
                } else Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    views.forEach { (m, label) ->
                        Chip(label, m == layout, { vm.setTasksLayout(m) })
                    }
                }
                // Sorting and grouping apply to the list and to Kanban's columns only.
                if (layout == null || layout == Mode.KANBAN) SquareButton(Ic.sort, tr("เรียงและจัดกลุ่ม", "Sort and group"), { sheet = Sheet.SORT })
            }
            if (!showingResults) ActiveFilters(state, vm, Modifier.padding(top = 8.dp))
        }
    }

    val mode = layout
    if (mode == null && !searching && pager == null) {
        TaskList(listState, state, vm, onOpen, header)
    } else {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                // While searching the field stays in this one place whatever shows below it, so typing never
                // rebuilds it (which closed the keyboard).
                Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 8.dp)) { header() }
                Box(Modifier.weight(1f)) {
                    if (showingResults) {
                        SearchResults(state, vm, q.text, onOpen, openEvent)
                    } else if (pager != null) {
                        if (pagesReady) TaskPages(pager, listState, state, vm, onOpen, onSecretary)
                    } else if (mode == null) {
                        TaskList(listState, state, vm, onOpen, null)
                    } else {
                        // Every view honours the same filters as the list. Kanban shows all statuses as its columns,
                        // so the status filter only narrows the other views, and only when it differs from the default.
                        val pool = state.tasks.filter { q.copy(statuses = emptySet()).matches(it, state.today) }
                        // "Hide done" (on by default) keeps finished and cancelled work out of every view.
                        val narrowed = (if (q.statuses == TaskQuery.DEFAULT.statuses) pool else pool.filter { it.status in q.statuses })
                            .filter { !q.hideDone || it.isOpen }
                        ViewBody(mode, state, pool, narrowed, vm, onOpen)
                    }
                }
            }
            val back = backTo
            if (back != null && mode == Mode.CALENDAR && !searching) {
                BackToSearch(
                    back.second,
                    onBack = {
                        backTo = null
                        vm.setTasksLayout(back.third)
                        vm.setQuery(state.query.copy(text = back.first))
                        searching = true
                    },
                    onDismiss = { backTo = null },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(start = 14.dp, end = 14.dp, bottom = NavClearance + FabClearance),
                )
            }
        }
    }

    when (sheet) {
        Sheet.FILTER -> FilterSheet(state, vm) { sheet = null }
        Sheet.SORT -> SortSheet(q, vm::setQuery, groupable = layout == null) { sheet = null }
        null -> Unit
    }
}

/**
 * The new look's Tasks tab as pages: the calendar first, then the list, Kanban, Matrix and Timeline to its right
 * (owner, B2 2026-12-21), chosen by the "View" button rather than name tabs (owner, 2026-12-21). null is the list, as
 * in [TaskViewModel.setTasksLayout].
 */
private val TASK_PAGES: List<Mode?> = listOf(Mode.CALENDAR, null, Mode.KANBAN, Mode.MATRIX, Mode.GANTT)

/**
 * The page left of the calendar is the way to the secretary (owner: swipe right to the secretary, swipe left to the
 * other views, 2026-12-21): settling on it opens the Secretary tab. So the views start at this page index.
 */
private const val FIRST_VIEW_PAGE = 1

/** How wide the band is, just inside the system's back-gesture strip at each side, where a drag moves the pages over a view that pages by itself. */
private val EDGE = 24.dp

/** How far an edge drag must go to turn the page; the calendar's own swipe uses 64dp. */
private val EDGE_TURN = 56.dp

/** The views that take sideways drags themselves, where the edges move the pages instead. */
private fun pagesItself(m: Mode?, span: CalendarSpan) = m == Mode.KANBAN || m == Mode.GANTT || (m == Mode.CALENDAR && span != CalendarSpan.MONTH)

/**
 * The pages themselves. A swipe to a page and a pick in the View button both end in the view model's layout, so what
 * reads it (the date from the widget, the way back to a search) still works: the layout moves the pager, the pager
 * moves the layout. Kanban, the day and week calendar and the timeline take sideways drags themselves, so on those a
 * drag that starts at a screen edge ([edgeSwipe]) moves the pages instead.
 */
@Composable
private fun TaskPages(pager: PagerState, listState: LazyListState, state: UiState, vm: TaskViewModel, onOpen: (Task) -> Unit, onSecretary: () -> Unit) {
    val q = state.query
    val scope = rememberCoroutineScope()
    // True while the layout is moving the pager, so those settles are not mistaken for the user's own swipe.
    val moving = remember { booleanArrayOf(false) }
    LaunchedEffect(pager) {
        // Only a settle after the first value counts: the first one is the pager as it was when this page came back
        // (from a search, say), and the layout was already set to something else on purpose.
        snapshotFlow { pager.settledPage }.drop(1).collect { p ->
            if (p < FIRST_VIEW_PAGE) {
                // The tab changes first: a touch that cuts the snap back below must not stop the secretary opening.
                onSecretary()
                try { pager.scrollToPage(FIRST_VIEW_PAGE) } catch (_: kotlinx.coroutines.CancellationException) {
                    // The tab is gone and the pager with it; the next entry starts on the calendar anyway.
                }
                return@collect
            }
            val m = TASK_PAGES[p - FIRST_VIEW_PAGE]
            if (!moving[0] && m != vm.state.value.tasksLayout) vm.setTasksLayout(m)
        }
    }
    LaunchedEffect(state.tasksLayout) {
        val i = TASK_PAGES.indexOf(state.tasksLayout)
        if (i >= 0 && pager.targetPage != i + FIRST_VIEW_PAGE) {
            moving[0] = true
            try { pager.animateScrollToPage(i + FIRST_VIEW_PAGE) } finally { moving[0] = false }
        }
    }
    // Every view honours the same filters as the list. Kanban shows all statuses as its columns, so the status filter
    // only narrows the other views, and only when it differs from the default.
    val pool = state.tasks.filter { q.copy(statuses = emptySet()).matches(it, state.today) }
    val narrowed = (if (q.statuses == TaskQuery.DEFAULT.statuses) pool else pool.filter { it.status in q.statuses })
        .filter { !q.hideDone || it.isOpen }
    // The system's back gesture owns a strip at each side (gesture navigation); the edge band starts inside it.
    val density = LocalDensity.current
    val dir = LocalLayoutDirection.current
    val gestures = WindowInsets.systemGestures
    val insetL = with(density) { gestures.getLeft(density, dir).toDp() }
    val insetR = with(density) { gestures.getRight(density, dir).toDp() }
    // From the settled page, which holds still during a drag (the page nearest the finger flips half way across).
    val settled = TASK_PAGES.getOrNull(pager.settledPage - FIRST_VIEW_PAGE)
    val edges = rememberUpdatedState(pager.settledPage >= FIRST_VIEW_PAGE && pagesItself(settled, state.calendarSpan))
    HorizontalPager(pager, Modifier.fillMaxSize().edgeSwipe(edges, insetL, insetR, EDGE, EDGE_TURN, pager, scope)) { page ->
        if (page < FIRST_VIEW_PAGE) {
            SecretaryPeek()
            return@HorizontalPager
        }
        val m = TASK_PAGES[page - FIRST_VIEW_PAGE]
        if (m == null) TaskList(listState, state, vm, onOpen, null) else ViewBody(m, state, pool, narrowed, vm, onOpen)
    }
}

/** What shows while the calendar is dragged right, before the Secretary tab opens. */
@Composable
private fun SecretaryPeek() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(tr("เลขา", "Secretary"), color = C.muted, fontSize = TS.body)
    }
}

/**
 * When [on] at the touch, a sideways drag that starts in the [edge] band just inside the system gesture strips
 * ([insetL], [insetR]) is taken from the view under it (seen before the view, and consumed once it passes touch slop):
 * the pages follow the finger inside a real user scroll (so the settled page holds still and a running page animation
 * stops), and on release turn one page when it went past [turn], or settle back. A tap there is never consumed, so the
 * view still gets it; a second finger (a pinch on the timeline) gives the gesture back.
 */
private fun Modifier.edgeSwipe(on: State<Boolean>, insetL: Dp, insetR: Dp, edge: Dp, turn: Dp, pager: PagerState, scope: CoroutineScope): Modifier =
    pointerInput(insetL, insetR, edge, turn) {
        awaitEachGesture {
            val down = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.pressed } ?: return@awaitEachGesture
            if (!on.value) return@awaitEachGesture
            val l0 = insetL.toPx()
            val l1 = l0 + edge.toPx()
            val r1 = size.width - insetR.toPx()
            val r0 = r1 - edge.toPx()
            val x0 = down.position.x
            if (!(x0 in l0..l1 || x0 in r0..r1)) return@awaitEachGesture
            val from = pager.settledPage
            var dx = 0f
            var dy = 0f
            var drag: Channel<Float>? = null
            var to = from
            while (true) {
                val e = awaitPointerEvent(PointerEventPass.Initial)
                if (e.changes.count { it.pressed } > 1) break
                val c = e.changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed) {
                    if (drag != null) {
                        c.consume()
                        if (kotlin.math.abs(dx) > turn.toPx()) to = (from + if (dx > 0) -1 else 1).coerceIn(0, pager.pageCount - 1)
                    }
                    break
                }
                val step = c.position.x - c.previousPosition.x
                dx += step
                dy += c.position.y - c.previousPosition.y
                if (drag == null && kotlin.math.abs(dx) > viewConfiguration.touchSlop) {
                    if (kotlin.math.abs(dy) > kotlin.math.abs(dx)) break
                    val ch = Channel<Float>(Channel.UNLIMITED)
                    drag = ch
                    scope.launch { pager.scroll(MutatePriority.UserInput) { for (d in ch) scrollBy(d) } }
                }
                if (drag != null) {
                    c.consume()
                    drag.trySend(-step)
                }
            }
            // Released, or given back part way (a second finger, a lost pointer): end the drag, then settle on a page.
            drag?.let { ch ->
                ch.close()
                scope.launch { pager.animateScrollToPage(to) }
            }
        }
    }

@Composable
private fun TaskList(listState: LazyListState, state: UiState, vm: TaskViewModel, onOpen: (Task) -> Unit, header: (@Composable () -> Unit)?) {
    val q = state.query
    // The date grouping lays the calendar's events among the tasks of each day, like the home widget (owner,
    // 2026-12-21: "ข1"); with a filter or search on, or another grouping, it is the tasks alone as before.
    val groups = AgendaGroups.of(q.run(state.allTasks, state.today), state.events, state.today, AgendaGroups.showsEvents(q), if (AgendaGroups.showsEvents(q)) state.bookmarks else emptyList())
    val blocked = Projects.blocked(state.tasks)
    var editingLink by rememberSaveable { mutableStateOf<String?>(null) }
    BookmarkEditSheet(editingLink, state, vm) { editingLink = null }
    // The clock moves each minute so "ended" and "on now" follow it while the list stays open.
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(60_000L); now = LocalDateTime.now() } }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            Modifier.widthIn(max = 760.dp).fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = if (header != null) 14.dp else 4.dp, bottom = NavClearance + FabClearance),
            verticalArrangement = Arrangement.spacedBy(if (NewLook.on) 18.dp else 10.dp),
        ) {
            if (header != null) item { header() }

            if (groups.isEmpty()) {
                item { Card { Text(tr("ไม่มีงานตรงตัวกรอง", "No tasks match the filters"), Modifier.padding(16.dp), color = C.muted) } }
            }
            groups.forEach { g ->
                item(key = "g:" + g.label) {
                    // Tap a group's head to fold it to one line, as in TaskForge; folds are remembered per grouping.
                    // "Later" starts folded, so a stored fold opens it.
                    val foldKey = q.groupBy.name + ":" + g.label
                    val folded = (foldKey in state.foldedGroups) != g.foldedByDefault
                    val count = if (g.events + g.links > 0) g.countText else "${g.tasks}"
                    val rows: @Composable () -> Unit = {
                        var day: LocalDate? = null
                        g.items.forEachIndexed { i, item ->
                            if (g.dayHeads && item.day != null && item.day != day) {
                                day = item.day
                                Text(
                                    Countdown.day(item.day!!), Modifier.padding(start = 48.dp, top = 8.dp, bottom = 2.dp),
                                    color = C.muted, fontSize = TS.caption, fontWeight = FontWeight.Medium,
                                )
                            } else if (i > 0) Divider(start = 44.dp)
                            when (item) {
                                is AgendaItem.Of -> TaskRow(
                                    item.task, state.today, { vm.toggleDone(item.task) }, { onOpen(item.task) },
                                    blockedBy = if (item.task in blocked) Projects.waitingOn(item.task, state.tasks) else null,
                                    progress = state.progressOf(item.task),
                                )
                                is AgendaItem.At -> AgendaEventRow(item.event, item.day, now) { vm.requestCalendar(item.day) }
                                // A saved link with this day to look at it, as in the calendar's list (owner, 2026-12-22).
                                is AgendaItem.See -> LinkRow(item.link, { vm.toggleBookmark(item.link) }, onEdit = { editingLink = item.link.key })
                            }
                        }
                    }
                    // The new look: no card around a group, a small head over a hairline, rows split by thin lines.
                    if (NewLook.on) Column {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { vm.toggleGroup(foldKey) }.padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(g.label, color = C.muted, fontSize = TS.caption, fontWeight = FontWeight.SemiBold)
                            Text(count, Modifier.padding(start = 6.dp).weight(1f), color = C.faint, fontSize = TS.caption)
                            Icon(
                                Ic.next, if (folded) tr("เปิด", "Open") else tr("พับ", "Fold"), tint = C.faint,
                                modifier = Modifier.size(18.dp).padding(3.dp).rotate(if (folded) 0f else 90f),
                            )
                        }
                        Box(Modifier.fillMaxWidth().height(1.dp).background(C.divider))
                        if (!folded) rows()
                    } else Card {
                        Row(
                            Modifier.fillMaxWidth().clickable { vm.toggleGroup(foldKey) }
                                .padding(start = 10.dp, end = 12.dp, top = 10.dp, bottom = if (folded) 10.dp else 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Ic.next, if (folded) tr("เปิด", "Open") else tr("พับ", "Fold"), tint = C.muted,
                                modifier = Modifier.size(22.dp).padding(5.dp).rotate(if (folded) 0f else 90f),
                            )
                            Text(g.label, Modifier.weight(1f).padding(start = 6.dp), color = g.tone.color, style = MaterialTheme.typography.titleSmall)
                            Text(count, color = C.muted, fontSize = TS.caption, fontWeight = FontWeight.Medium)
                        }
                        if (!folded) rows()
                    }
                }
            }
        }
    }
}

/**
 * A calendar event among the tasks of a day (the list view like the widget): a thin bar, the title and its time on
 * the right. An event that has ended is faded and one on now has a red bar; a tap opens the calendar on its day.
 */
@Composable
private fun AgendaEventRow(e: CalendarEvent, day: LocalDate, now: LocalDateTime, onClick: () -> Unit) {
    val over = !e.allDay && e.end <= now
    val on = !e.allDay && e.begin <= now && now < e.end && day == now.date
    Row(
        Modifier.fillMaxWidth().alpha(if (over && day == now.date) 0.55f else 1f).padding(horizontal = 4.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(9.dp)).background(C.raised).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.width(3.dp).height(16.dp).clip(RoundedCornerShape(2.dp)).background(if (on) C.red else CalendarStyles.color(e.calendarId) ?: C.teal))
        Text(e.title, Modifier.weight(1f), color = C.text, fontSize = TS.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(e.timeText(), color = C.muted, fontSize = TS.caption, maxLines = 1)
    }
}

/** The bar under the calendar after an event in the search results was opened there: its name and the way back. */
@Composable
private fun BackToSearch(e: CalendarEvent, onBack: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.widthIn(max = 760.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.accentDeep)
            .border(1.dp, C.accentLine, RoundedCornerShape(12.dp)).padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Ic.calendar, null, tint = C.tealChip, modifier = Modifier.size(18.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, color = C.text, fontSize = TS.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val time = e.timeText()
            Text(Countdown.day(e.begin.date) + "  " + time, color = C.muted, fontSize = TS.caption, maxLines = 1)
        }
        Text(
            tr("กลับไปผลค้นหา", "Back to results"), color = C.accentText, fontSize = TS.caption,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).border(1.dp, C.accentLine, RoundedCornerShape(8.dp)).clickable(onClick = onBack)
                .padding(horizontal = 10.dp, vertical = 9.dp),
        )
        Icon(Ic.close, tr("ปิด", "Close"), tint = C.muted, modifier = Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onDismiss).padding(10.dp))
    }
}

/** The active filters as chips that remove themselves. */
@Composable
private fun ActiveFilters(state: UiState, vm: TaskViewModel, modifier: Modifier = Modifier) {
    val chips = state.query.activeChips()
    if (chips.isEmpty()) return
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        chips.forEach { (label, without) ->
            Row(
                Modifier.height(30.dp).clip(RoundedCornerShape(15.dp)).background(C.accentSoft)
                    .clickable { vm.setQuery(without) }.padding(start = 11.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(label, color = C.accentText, fontSize = TS.caption, maxLines = 1)
                Icon(Ic.close, tr("เอาออก", "Remove"), tint = C.accentText, modifier = Modifier.size(11.dp))
            }
        }
    }
}

@Composable
private fun ToolButton(label: String, active: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    Row(
        Modifier.height(36.dp).clip(RoundedCornerShape(12.dp)).background(if (active) C.accentDeep else C.card)
            .border(1.dp, if (active) C.accentLine else C.cardBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = if (active) C.accentText else C.text2, modifier = Modifier.size(14.dp))
        Text(label, color = if (active) C.accentText else C.text2, fontSize = TS.body)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetFrame(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    if (LocalPane.current) {
        // Beside the list on a wide screen: same content, a close button instead of a swipe-down sheet.
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 10.dp), horizontalArrangement = Arrangement.End) {
                SquareButton(Ic.close, tr("ปิด", "Close"), onDismiss)
            }
            Column(Modifier.weight(1f).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
                CompositionLocalProvider(LocalPane provides false) { content() }
            }
        }
        return
    }
    // No half-open stop: the sheet snaps back to it whenever its height changes (the keyboard opening, a
    // subtask added), which made it jump and hid the field being typed in.
    ModalBottomSheet(
        onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = C.card, contentColor = C.text, scrimColor = Color(0x99000000),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            content()
        }
    }
}

/** True while a sheet is shown as a side pane (wide screens); nested sheets inside it still open normally. */
val LocalPane = staticCompositionLocalOf { false }

@Composable
fun FilterSheet(state: UiState, vm: TaskViewModel, onDismiss: () -> Unit) {
    val q = state.query
    var naming by remember { mutableStateOf(false) }
    var bubbling by remember { mutableStateOf(false) }
    var more by rememberSaveable { mutableStateOf(moreInUse(q) > 0) }
    val shown = state.allTasks.count { q.matches(it, state.today) }
    SheetFrame(onDismiss) {
        FilterHead({ vm.setQuery(q.cleared()) })
        FilterBody(q, vm::setQuery, state, vm, more, { more = it }, onSave = { naming = true }, shown = shown, onShow = onDismiss, hideDone = true, withFolders = true)
        // The same filter as a bubble in the secretary chat (เลขา คู่มือ.md), one tap away from there.
        if (q.activeFilters > 0 || q.text.isNotBlank()) Row(
            Modifier.padding(top = 12.dp).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(14.dp)).background(C.accentDeep)
                .border(1.dp, C.accentLine, RoundedCornerShape(14.dp)).clickable { bubbling = true },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
        ) {
            Icon(Ic.chat, null, tint = C.accentText, modifier = Modifier.size(18.dp))
            Text(tr("บันทึกเป็นบอลลูนในห้องเลขา", "Save as a secretary bubble"), Modifier.padding(start = 8.dp), color = C.text, fontSize = TS.body)
        }
        // Folded, the sheet still says how many tasks are left and closes with one tap.
        if (!more) PrimaryButton(tr("แสดง $shown งาน", "Show $shown tasks"), onDismiss, Modifier.padding(top = 16.dp).fillMaxWidth())
    }
    if (naming) NameDialog(tr("ตั้งชื่อตัวกรอง", "Name this filter"), { vm.saveFilter(it); naming = false }) { naming = false }
    if (bubbling) NameDialog(tr("ชื่อบอลลูน", "Bubble name"), { vm.addFilterBubble(it, q); bubbling = false }) { bubbling = false }
}

@Composable
fun NameDialog(title: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.raised,
        title = { Text(title) },
        text = {
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = TextStyle(color = C.text, fontSize = TS.body, fontFamily = AppFont),
                cursorBrush = SolidColor(C.accent),
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.sunken).padding(14.dp),
                decorationBox = { inner ->
                    Box {
                        if (text.isEmpty()) Text(tr("เช่น งานเวรวันนี้", "e.g. Today's shift work"), color = C.faint, fontSize = TS.body)
                        inner()
                    }
                },
            )
        },
        confirmButton = { TextButton(onClick = { if (text.isNotBlank()) onSave(text) }, enabled = text.isNotBlank()) { Text(tr("บันทึก", "Save"), color = C.accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("ยกเลิก", "Cancel"), color = C.text2) } },
    )
}

/** Sort by several levels: the first decides, each next one breaks ties. The list also groups here ([groupable]). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SortSheet(q: TaskQuery, onChange: (TaskQuery) -> Unit, groupable: Boolean = false, onDismiss: () -> Unit) {
    val levels = q.sorts
    fun set(list: List<Pair<SortBy, Boolean>>) {
        if (list.isEmpty()) return
        onChange(q.copy(sortBy = list.first().first, ascending = list.first().second, thenBy = list.drop(1)))
    }
    SheetFrame(onDismiss) {
        Text(if (groupable) tr("เรียงและจัดกลุ่ม", "Sort and group") else tr("เรียงลำดับ", "Sort"), style = MaterialTheme.typography.titleMedium)
        if (groupable) {
            Label(tr("จัดกลุ่มตาม", "Group by"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GroupBy.entries.forEach { g -> Chip(g.label, g == q.groupBy, { onChange(q.copy(groupBy = g)) }) }
            }
        }
        levels.forEachIndexed { i, (by, asc) ->
            Column(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.sunken).padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (i == 0) tr("เรียงตาม", "Sort by") else tr("แล้วตามด้วย", "Then by"), Modifier.weight(1f), color = C.muted, fontSize = TS.caption)
                    Text(
                        if (asc) tr("↑ น้อยไปมาก", "↑ Ascending") else tr("↓ มากไปน้อย", "↓ Descending"),
                        Modifier.clip(RoundedCornerShape(10.dp)).clickable { set(levels.toMutableList().also { it[i] = by to !asc }) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        color = C.accentText, fontSize = TS.caption,
                    )
                    if (levels.size > 1) SquareButton(Ic.close, tr("เอาออก", "Remove"), { set(levels.filterIndexed { j, _ -> j != i }) })
                }
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // A field already used by another level is left out, so each level adds something.
                    SortBy.entries.filter { it == by || levels.none { l -> l.first == it } }.forEach { f ->
                        Chip(f.label, f == by, { set(levels.toMutableList().also { it[i] = f to asc }) })
                    }
                }
            }
        }
        if (levels.size < 3) {
            val next = SortBy.entries.firstOrNull { f -> levels.none { it.first == f } }
            if (next != null) {
                GhostButton(tr("+ เรียงต่อด้วย", "+ Then by"), { set(levels + (next to true)) }, Modifier.padding(top = 12.dp).fillMaxWidth())
            }
        }
        Text(tr("ถ้ายังเท่ากัน เรียงตามความสำคัญ แล้วชื่องาน", "Ties fall back to priority, then title"), Modifier.padding(top = 10.dp), color = C.muted, fontSize = TS.caption)
    }
}

@Composable
fun <T> OptionSheet(title: String, options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit, onDismiss: () -> Unit) {
    SheetFrame(onDismiss) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        options.forEach { (v, label) -> OptionRow(label, v == selected) { onPick(v); onDismiss() } }
    }
}

@Composable
private fun OptionRow(label: String, on: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(50.dp).clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = C.text, fontSize = TS.body)
        if (on) Icon(Ic.check, null, tint = C.accent, modifier = Modifier.size(18.dp))
    }
    Divider()
}

@Composable
fun Label(text: String) {
    Text(text, Modifier.padding(top = 18.dp, bottom = 8.dp), color = C.muted, fontSize = TS.body)
}

private fun <T> Set<T>.toggle(v: T): Set<T> = if (v in this) this - v else this + v
