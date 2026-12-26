package app.omnitask.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.omnitask.model.Projects
import app.omnitask.model.SecretaryBook
import app.omnitask.model.SecretaryDesk
import app.omnitask.model.SecretaryGuide
import app.omnitask.model.SecretaryPretext
import app.omnitask.model.Task
import app.omnitask.model.tr
import kotlinx.coroutines.launch
import app.omnitask.time.*

/**
 * The secretary in the new look: a chat whose answers come from rules (no AI), with the buttons the owner likely
 * wants next above the field. A typed question the rules know is answered the same way; anything else, and the
 * Claude button, hands the chat to Claude in its app with the pretext the owner keeps in "เลขา pretext.md".
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DeskScreen(state: UiState, vm: TaskViewModel, onOpen: (Task) -> Unit, onSettings: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // Once the vault has been read, not on the copy of the tasks shown at the start.
    // Made ready beside Tasks it gets its greeting too, worked out again when it comes in sight.
    val shown = LocalPageShown.current
    val onScreen = LocalPageOnScreen.current
    LaunchedEffect(state.tasksRead, shown, onScreen) { if (state.tasksRead) vm.deskOpen(shown, onScreen) }
    val turns = vm.desk
    val list = rememberLazyListState()
    // The deck of decisions follows the last turn, so a new answer shows with the deck under it.
    LaunchedEffect(turns.size) { if (turns.isNotEmpty()) list.animateScrollToItem(turns.lastIndex) }
    // A question asked with the free time or the running results open: they fold, so the answer is seen.
    val asked = remember { intArrayOf(turns.size) }
    LaunchedEffect(turns.size) { if (turns.drop(asked[0]).any { it.mine != null }) { vm.freeOpen = false; vm.runOpen = false }; asked[0] = turns.size }
    // Steps ticked in a split answer, by turn; all ticked to begin with.
    val picks = remember { mutableStateMapOf<Int, Set<String>>() }
    var claudeOpen by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var chipsOpen by remember { mutableStateOf(false) }
    // When the chat was started over: "undo" shows for a few seconds after.
    var resetAt by remember { mutableStateOf(0L) }
    LaunchedEffect(resetAt) { if (resetAt > 0) { kotlinx.coroutines.delay(6000); resetAt = 0L } }

    // The guide (เลขา คู่มือ.md): read again whenever the chat opens, since it may have changed in Obsidian.
    LaunchedEffect(shown) { vm.refreshGuide() }
    var guideOpen by remember { mutableStateOf(false) }
    var editingBubble by remember { mutableStateOf<SecretaryGuide.Bubble?>(null) }
    var teaching by remember { mutableStateOf<String?>(null) }
    // The sentence on the highlight page of the learning secretary.
    var mlTeaching by remember { mutableStateOf<String?>(null) }

    fun ask(chip: SecretaryDesk.Chip) {
        val handOver = chip.action as? SecretaryGuide.Action.Claude
        if (handOver != null) { vm.deskRun(chip.label, handOver); return }
        if (chip.ask == SecretaryDesk.Ask.CLAUDE) { claudeOpen = true; return }
        val i = turns.indexOfLast { it.reply != null }
        val steps = turns.getOrNull(i)?.reply?.steps.orEmpty()
        vm.deskAsk(chip, picks[i]?.toList() ?: steps)
    }

    var sending by remember { mutableStateOf<Pair<SecretaryPretext.Note, SecretaryPretext.Part?>?>(null) }
    if (claudeOpen) ClaudeSheet(vm, { claudeOpen = false }) { note, part ->
        claudeOpen = false
        sending = note to part
    }
    sending?.let { (note, part) -> SendSheet(vm, note, part) { sending = null } }
    // A bubble or a word that hands over to Claude: straight to the send sheet, with its message as the topic.
    vm.deskClaude?.let { part ->
        LaunchedEffect(part) { sending = vm.pretext() to part; vm.deskClaude = null }
    }
    teaching?.let { said -> TeachSheet(state, vm, said) { teaching = null } }
    mlTeaching?.let { said -> MlTeachSheet(state, vm, said) { mlTeaching = null } }
    editingBubble?.let { b ->
        BubbleSheet(
            state, vm, b.label, b.action, isWord = false,
            onDelete = { vm.editGuide { it.copy(bubbles = it.bubbles.filterNot { x -> x.label == b.label }) }; editingBubble = null },
            onDismiss = { editingBubble = null },
        ) { label, action ->
            vm.editGuide { it.copy(bubbles = it.bubbles.map { x -> if (x.label == b.label) x.copy(label = label, action = action) else x }) }
            editingBubble = null
        }
    }
    var aiSettingsOpen by remember { mutableStateOf(false) }
    if (aiSettingsOpen) AiSettingsSheet(vm, onGuide = { guideOpen = true }) { aiSettingsOpen = false }
    if (onScreen) AiConfirmDialog(vm)
    val hasKey = remember(vm.aiSettingsVersion) { app.omnitask.data.ClaudeSettings.key(context) != null }
    var briefMore by remember { mutableStateOf<SecretaryBook.Brief?>(null) }
    briefMore?.let { b -> BriefMoreSheet(b, state.tasks, vm::toggleDone) { briefMore = null } }
    if (guideOpen) { GuideScreen(state, vm) { guideOpen = false }; return }
    // The review mode (โหมดทบทวนงาน): the first card of the deck opens it over the whole page, always there (owner, 2026-10-28).
    var reviewing by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (reviewing) { ReviewScreen(state, vm) { reviewing = false }; return }
    // The deck's "เลขาถาม" opens the same card on the secretary's questions only (Klui's pick ข, 2026-10-30).
    var askReview by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (askReview) {
        ReviewScreen(state, vm, asks = app.omnitask.model.SecretaryAsk.open(state.secretaryAsks, state.tasks, state.today), onOpen = onOpen) { askReview = false }
        return
    }
    val reviewCount = remember(state.tasks, state.today) { reviewDeck(state).size }

    // Slim mode on a phone: the tray's ball floats over the page, so the chat box goes down to the bottom (owner's pick
    // ข, 2026-12-23) and what scrolls gets room at its end to come out from under the ball.
    val floating = LocalTrayHooks.current != null
    val foot = if (floating) TRAY_BALL_ROOM else 0.dp
    // The page ends above the keyboard, so the chat box stays in sight while typing (the window does not resize itself:
    // the app draws edge to edge).
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.padding(start = 18.dp, end = 14.dp, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(tr("เลขา", "Secretary"), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, color = C.text, fontWeight = FontWeight.SemiBold)
            // Start over: today's greeting only, with a moment to undo it.
            Text(
                tr("เริ่มใหม่", "Start over"),
                Modifier.padding(end = 4.dp).clip(RoundedCornerShape(12.dp)).clickable { vm.deskReset(); resetAt = System.currentTimeMillis() }.padding(horizontal = 12.dp, vertical = 10.dp),
                color = C.accentText, fontSize = TS.body, fontWeight = FontWeight.Medium,
            )
            SquareButton(Ic.gear, tr("ตั้งค่า", "Settings"), onSettings)
        }
        KeyWarning(vm) { aiSettingsOpen = true }
        // The free time (owner, 2026-12-22: "On the top"): a strip, and opened, the panel in the chat's place.
        FreeTimePanel(state, vm, if (vm.freeOpen) Modifier.weight(1f) else Modifier, foot)
        // The running results (Klui, 2026-12-27): a strip under it, that opens in the chat's place the same way.
        if (!vm.freeOpen) RunResultsPanel(vm, state.today, if (vm.runOpen) Modifier.weight(1f) else Modifier, foot)
        if (!vm.freeOpen && !vm.runOpen) LazyColumn(
            Modifier.weight(1f).fillMaxWidth(), state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp + foot),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            itemsIndexed(turns) { i, t ->
                t.mine?.let { Mine(it, t.via) }
                t.ai?.let { AiAnswer(it, vm) }
                t.ml?.let { m ->
                    MlAnswer(
                        m, { g -> vm.mlPick(i, g) }, { mlTeaching = m.question }, { s -> vm.mlPickSlot(m.slotTitle.ifBlank { m.question }, s) },
                        onAskAi = if (hasKey) { { vm.aiStart(m.question, app.omnitask.model.SecretaryAi.Mode.HAIKU, vm.deskEffort, fromTurn = i) } } else null,
                    )
                }
                t.reply?.let { r ->
                    Column {
                        Answer(
                            r, t.done, picks[i] ?: r.steps.toSet(), { picks[i] = it }, onOpen, vm::deskApplyMoves, { teaching = it },
                            onAskAi = if (hasKey) { said -> vm.aiStart(said, app.omnitask.model.SecretaryAi.Mode.HAIKU, vm.deskEffort, fromTurn = i) } else null,
                        ) { claudeOpen = true }
                        r.brief?.let { b -> BriefCard(b, state.tasks, onOpen, vm::toggleDone) { briefMore = b } }
                    }
                }
            }
            // What waits on Klui to decide, after the chat (owner's pick, 2026-10-28): new answers come above it.
            item(key = "deck") { DecisionDeck(state, vm, onOpen, reviewCount, onReview = { reviewing = true }, onAsks = { askReview = true }) }
        }
        // Measured, as it grows with the folded buttons, "undo" and a long question: the floating ball rests above it.
        val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val hooks = LocalTrayHooks.current
        val density = LocalDensity.current
        val bar = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        var footPx by remember { mutableStateOf(0) }
        // Only for the chat in front: the review and guide pages, and Tasks beside it, leave the ball where it is.
        if (hooks != null && onScreen) DisposableEffect(footPx, keyboard) {
            hooks.foot = if (keyboard || footPx == 0) 0.dp else (with(density) { footPx.toDp() } - bar).coerceAtLeast(0.dp)
            onDispose { hooks.foot = 0.dp }
        }
        Column(Modifier.fillMaxWidth().onSizeChanged { footPx = it.height }) {
            if (resetAt > 0) Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(14.dp)).background(C.raised).padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tr("เริ่มใหม่แล้ว", "Started over"), Modifier.weight(1f), color = C.text, fontSize = TS.body)
                Text(
                    tr("เลิกทำ", "Undo"),
                    Modifier.clip(RoundedCornerShape(10.dp)).clickable { vm.deskUndoReset(); resetAt = 0L }.padding(horizontal = 12.dp, vertical = 12.dp),
                    color = C.accentText, fontSize = TS.body, fontWeight = FontWeight.SemiBold,
                )
            }
            // Talking to Claude is the first button, always there and in the accent; the answer's own buttons follow.
            val chips = turns.lastOrNull { it.reply != null }?.reply?.chips.orEmpty().filter { it.ask != SecretaryDesk.Ask.CLAUDE }
            // Talk to Claude and the first two buttons; the rest (the answer's other buttons and
            // the owner's bubbles) fold behind "อีก N" and open in place (owner's pick, 2026-10-27). The pencil is in the chat box.
            val bubbles = vm.guide.shown.distinctBy { it.label }.filter { b -> chips.none { it.label == b.label } }
            val buttons: List<Pair<String, @Composable () -> Unit>> = chips.map { c ->
                ("c:" + c.label) to @Composable { DeskChip(c.label, first = c == chips.first(), onClick = { ask(c) }) }
            } + bubbles.map { b ->
                ("g:" + b.label) to @Composable { DeskChip(b.label, onClick = { ask(SecretaryDesk.Chip.of(b.label, b.action)) }, onLongClick = { editingBubble = b }) }
            }
            val shownFolded = 2
            val talk: @Composable () -> Unit = {
                Row(
                    Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(C.accent).clickable { claudeOpen = true }.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Ic.mic, null, tint = C.onAccent, modifier = Modifier.size(16.dp))
                    Text(tr("คุยกับ Claude", "Talk to Claude"), Modifier.padding(start = 6.dp), color = C.onAccent, fontSize = TS.body, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            if (chipsOpen) androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                talk()
                buttons.forEach { it.second() }
                DeskChip(tr("พับ", "Fold"), more = true, onClick = { chipsOpen = false })
            } else LazyRow(
                Modifier.fillMaxWidth().padding(top = 6.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "talk") { talk() }
                items(buttons.take(shownFolded), key = { it.first }) { it.second() }
                val more = buttons.size - shownFolded
                if (more > 0) item(key = "more") { DeskChip(tr("อีก $more", "$more more"), more = true, onClick = { chipsOpen = true }) }
            }
            // A question cancelled at the cost check comes back into the box.
            LaunchedEffect(vm.deskDraft) { vm.deskDraft?.let { input = it; vm.deskDraftTaken() } }
            // The chat box, like Claude's: the rules by default, a Claude model only when picked here (owner, 2026-10-26).
            ChatBox(
                input, { input = it }, vm,
                bottom = if (keyboard) 8.dp else (if (floating) 8.dp else NavClearance - 12.dp) + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                keyboard = keyboard,
                onSend = { if (input.isNotBlank()) { vm.deskSend(input.trim()); input = "" } },
                onTalk = { claudeOpen = true },
                onSettings = { aiSettingsOpen = true },
                onGuide = { guideOpen = true },
            )
        }
    }
}

/** The owner's sentence, with what a typed one was sent with in small grey under it ([via]). */
@Composable
private fun Mine(text: String, via: String? = null) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
        Text(
            text, Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp)).background(C.accentDeep).padding(horizontal = 12.dp, vertical = 8.dp),
            color = C.text, fontSize = TS.body,
        )
        via?.let { Text(it, Modifier.padding(top = 2.dp, end = 4.dp), color = C.muted, fontSize = TS.caption) }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Answer(
    r: SecretaryDesk.Reply, done: Boolean, picked: Set<String>, onPick: (Set<String>) -> Unit, onOpen: (Task) -> Unit,
    onApplyMoves: (List<SecretaryDesk.Move>) -> Unit, onTeach: (String) -> Unit, onAskAi: ((String) -> Unit)? = null, onClaude: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp)).background(C.card).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val task = r.task
            r.lines.forEachIndexed { i, line ->
                val isTask = task != null && line == task.title
                Text(
                    line,
                    if (task != null && isTask) Modifier.clip(RoundedCornerShape(6.dp)).clickable { onOpen(task) } else Modifier,
                    color = if (i == 0 || isTask) C.text else C.text2, fontSize = TS.body,
                    fontWeight = if (isTask) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
            if (r.moves.isNotEmpty()) {
                // The moves by project, each with its own button, so a long answer reads as a few short ones.
                val groups = r.moves.groupBy { Projects.projectOf(it.task) ?: "" }
                val grouped = groups.size > 1
                groups.forEach { (project, moves) ->
                    Column(Modifier.fillMaxWidth().then(if (grouped) Modifier.padding(top = 4.dp).clip(RoundedCornerShape(12.dp)).background(C.raised).padding(10.dp) else Modifier)) {
                        if (grouped) Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(project.ifEmpty { tr("ยังไม่มีบ้าน", "No project yet") }, Modifier.weight(1f), color = C.accentText, fontSize = TS.body, fontWeight = FontWeight.SemiBold)
                            Text(tr("${moves.size} งาน", "${moves.size} tasks"), color = C.faint, fontSize = TS.caption)
                        }
                        moves.forEach { m ->
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onOpen(m.task) }.padding(vertical = 6.dp)) {
                                Text(m.date.format(SHORT_DATE), Modifier.width(64.dp), color = C.accentText, fontSize = TS.body)
                                Column(Modifier.weight(1f)) {
                                    Text(m.task.title, color = C.text, fontSize = TS.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text(m.note, color = C.muted, fontSize = TS.caption)
                                }
                            }
                        }
                        if (grouped && !done) Text(
                            tr("จัดวันให้ ${moves.size} งาน", "Set dates for ${moves.size}"),
                            Modifier.padding(top = 4.dp).clip(RoundedCornerShape(12.dp)).background(C.accentDeep).clickable { onApplyMoves(moves) }.padding(horizontal = 12.dp, vertical = 8.dp),
                            color = C.text, fontSize = TS.caption,
                        )
                    }
                }
            }
            if (r.steps.isNotEmpty()) Column {
                r.steps.forEach { s ->
                    val on = s in picked
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(enabled = !done) { onPick(if (on) picked - s else picked + s) }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(20.dp).clip(RoundedCornerShape(6.dp)).background(if (on) C.accent else C.card).border(2.dp, if (on) C.accent else C.control, RoundedCornerShape(6.dp)),
                            contentAlignment = Alignment.Center,
                        ) { if (on) Icon(Ic.check, null, tint = C.onAccent, modifier = Modifier.size(14.dp)) }
                        Text(s, Modifier.padding(start = 10.dp), color = C.text, fontSize = TS.body)
                    }
                }
            }
            if (r.items.isNotEmpty()) Column {
                r.items.forEachIndexed { i, it ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onOpen(it.task) }.padding(vertical = 6.dp)) {
                        Text("${i + 1}.", Modifier.width(28.dp), color = C.accentText, fontSize = TS.body)
                        Column(Modifier.weight(1f)) {
                            Text(it.task.title, color = C.text, fontSize = TS.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (it.note.isNotBlank()) Text(it.note, color = C.muted, fontSize = TS.caption)
                        }
                    }
                }
            }
            // A question the rules did not know: teach the word now, or take it to Claude.
            val teach = r.teach
            if (teach != null && !done) androidx.compose.foundation.layout.FlowRow(
                Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(C.accent).clickable { onTeach(teach) }.padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(tr("สอนคำนี้", "Teach this word"), color = C.onAccent, fontSize = TS.body, fontWeight = FontWeight.SemiBold) }
                Box(
                    Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(C.accentDeep).clickable(onClick = onClaude).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(tr("ส่งให้ Claude", "Send to Claude"), color = C.text, fontSize = TS.body) }
                // Haiku only on a tap, and only after its cost is confirmed (owner, 2026-10-26).
                if (onAskAi != null) Box(
                    Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(C.raised).border(1.dp, C.cardBorder, RoundedCornerShape(22.dp))
                        .clickable { onAskAi(teach) }.padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(tr("ถามด้วย Haiku", "Ask Haiku"), color = C.text, fontSize = TS.body) }
            }
            if (done) Text(tr("ทำแล้ว", "Done"), color = C.muted, fontSize = TS.caption)
        }
    }
}

/** [task] as it is now (ticked or not), when it is still in the vault. */
private fun latest(task: Task, tasks: List<Task>): Task = tasks.firstOrNull { it.key == task.key && it.title == task.title } ?: task

/**
 * The morning brief, short (the owner's pick, mock B): one row per thing waiting on the owner, with a circle to tick it
 * and a tap to see where to do it and when it counts as done; then one line for what the secretary closed and what
 * Claude is ready to start, which opens the list with the reasons.
 */
@Composable
private fun BriefCard(b: SecretaryBook.Brief, tasks: List<Task>, onOpen: (Task) -> Unit, onTick: (Task) -> Unit, onMore: () -> Unit) {
    var open by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(16.dp)).background(C.card).border(1.dp, C.cardBorder, RoundedCornerShape(16.dp))
            .padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
    ) {
        b.waiting.forEachIndexed { i, item ->
            val t = latest(item.task, tasks)
            val done = !t.isOpen
            val expanded = open == item.task.key
            if (i > 0) Box(Modifier.fillMaxWidth().padding(start = 48.dp).height(1.dp).background(C.divider))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { open = if (expanded) null else item.task.key }.heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).clickable { onTick(t) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(22.dp).clip(CircleShape).background(if (done) C.lime else C.card).border(2.dp, if (done) C.lime else C.muted, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { if (done) Icon(Ic.check, tr("เสร็จแล้ว", "Done"), tint = C.onAccent, modifier = Modifier.size(14.dp)) }
                }
                Column(Modifier.weight(1f).padding(start = 6.dp, top = 6.dp, bottom = 6.dp)) {
                    Text(
                        t.title, color = if (done) C.muted else C.text, fontSize = TS.body, maxLines = if (expanded) 4 else 2, overflow = TextOverflow.Ellipsis,
                        textDecoration = if (done) TextDecoration.LineThrough else null,
                    )
                    val due = t.due
                    Text(
                        listOfNotNull(item.project, due?.let { tr("กำหนดจริง ", "Due ") + it.format(SHORT_DATE) }).joinToString(", "),
                        color = if (due != null && !done) C.amber else C.muted, fontSize = TS.caption, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(if (expanded) Ic.up else Ic.down, if (expanded) tr("ย่อ", "Less") else tr("ดูรายละเอียด", "More"), tint = C.muted, modifier = Modifier.size(18.dp))
            }
            if (expanded) Column(Modifier.fillMaxWidth().padding(start = 50.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item.where?.let { Text(tr("ที่: ", "Where: ") + it, color = C.text2, fontSize = TS.caption) }
                item.doneWhen?.let { Text(tr("เสร็จเมื่อ: ", "Done when: ") + it, color = C.text2, fontSize = TS.caption) }
                if (item.where == null && item.doneWhen == null) Text(tr("เลขายังไม่ได้เขียนว่าทำที่ไหน", "The secretary has not written where yet"), color = C.muted, fontSize = TS.caption)
                Text(
                    tr("เปิดงาน", "Open"),
                    Modifier.padding(top = 4.dp).heightIn(min = 44.dp).clip(RoundedCornerShape(22.dp)).background(C.accentDeep).border(1.dp, C.accentLine, RoundedCornerShape(22.dp))
                        .clickable { onOpen(t) }.padding(horizontal = 16.dp, vertical = 12.dp),
                    color = C.text, fontSize = TS.body,
                )
            }
        }
        if (b.waiting.isEmpty()) Text(
            tr("วันนี้ไม่มีเรื่องรอคุณ", "Nothing waits on you today"), Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp), color = C.text2, fontSize = TS.body,
        )
        if (b.closed.isNotEmpty() || b.claudeReady.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().padding(start = 8.dp).height(1.dp).background(C.divider))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onMore() }.heightIn(min = 48.dp).padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Ic.check, null, tint = C.lime, modifier = Modifier.size(18.dp))
                Text(
                    listOfNotNull(
                        b.closed.size.takeIf { it > 0 }?.let { tr("ปิดให้แล้ว $it ข้อ", "$it closed for you") },
                        b.claudeReady.size.takeIf { it > 0 }?.let { tr("Claude พร้อมทำ $it เรื่อง", "Claude is ready for $it") },
                    ).joinToString(", "),
                    Modifier.weight(1f).padding(start = 8.dp), color = C.text2, fontSize = TS.caption,
                )
                Text(tr("ดู", "See"), color = C.accentText, fontSize = TS.body, modifier = Modifier.padding(horizontal = 8.dp))
            }
        }
    }
}

/** What the secretary closed, each with its reason and a way to open it again, and the work Claude is ready to start. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BriefMoreSheet(b: SecretaryBook.Brief, tasks: List<Task>, onTick: (Task) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = C.raised) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (b.closed.isNotEmpty()) {
                Text(tr("เลขาปิดให้แล้ว ${b.closed.size} ข้อ", "Closed for you: ${b.closed.size}"), color = C.text, fontSize = TS.title, fontWeight = FontWeight.SemiBold)
                Text(tr("ปิดเฉพาะข้อที่มีหลักฐาน ผิดก็เปิดกลับได้", "Closed only on evidence. Open it again if it was wrong"), color = C.muted, fontSize = TS.caption)
                b.closed.forEach { c ->
                    val t = latest(c.task, tasks)
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.card).border(1.dp, C.cardBorder, RoundedCornerShape(12.dp)).padding(start = 14.dp, end = 6.dp, top = 12.dp)) {
                        Projects.projectOf(t)?.let { Text(it, color = C.muted, fontSize = TS.caption) }
                        Text(t.title, color = if (t.isOpen) C.text else C.text2, fontSize = TS.body, textDecoration = if (t.isOpen) null else TextDecoration.LineThrough)
                        Text(tr("เหตุผล: ", "Why: ") + c.reason, color = C.text, fontSize = TS.caption, modifier = Modifier.padding(top = 2.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            if (t.isOpen) Text(tr("เปิดกลับแล้ว", "Opened again"), color = C.muted, fontSize = TS.caption, modifier = Modifier.padding(12.dp))
                            else TextButton(onClick = { onTick(t) }, modifier = Modifier.heightIn(min = 44.dp)) { Text(tr("เปิดกลับ", "Open again"), color = C.accentText, fontSize = TS.body) }
                        }
                    }
                }
            }
            if (b.claudeReady.isNotEmpty()) {
                Text(
                    tr("Claude พร้อมทำ ${b.claudeReady.size} เรื่อง", "Claude is ready for ${b.claudeReady.size}"),
                    Modifier.padding(top = if (b.closed.isNotEmpty()) 8.dp else 0.dp), color = C.accentText, fontSize = TS.body, fontWeight = FontWeight.SemiBold,
                )
                b.claudeReady.forEachIndexed { i, w -> Text("${i + 1}. $w", color = C.text2, fontSize = TS.body) }
                Text(tr("กด คุยกับ Claude แล้วบอกว่าเริ่มเรื่องไหน", "Tap Talk to Claude and say which one to start"), color = C.muted, fontSize = TS.caption)
            }
        }
    }
}

/**
 * Talking to Claude: every part of the pretext note is here to read and change with its pencil: the base (sent first,
 * every time), each situation, and the ending (sent last); the note in Obsidian changes with it. A tap on a situation
 * (or the button below) picks where the file goes ([onSend] null: only changing, as from Settings).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ClaudeSheet(vm: TaskViewModel, onDismiss: () -> Unit, onSend: ((SecretaryPretext.Note, SecretaryPretext.Part?) -> Unit)?) {
    var note by remember { mutableStateOf<SecretaryPretext.Note?>(null) }
    LaunchedEffect(Unit) { note = vm.pretext() }
    // What is being changed: the base, the ending, or a situation (its old title; null: a new one).
    var editing by remember { mutableStateOf<Pair<String?, SecretaryPretext.Part>?>(null) }
    var which by remember { mutableStateOf("") }
    var previewing by remember { mutableStateOf<String?>(null) }
    var knowsOpen by remember { mutableStateOf(false) }
    val knowsCount by produceState(0, knowsOpen) { value = vm.knows().lines().count { it.startsWith("- ") } }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = C.raised) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (onSend != null) tr("คุยเสียงกับ Claude", "Talk to Claude") else tr("ข้อความที่ส่งให้ Claude", "What is sent to Claude"),
                color = C.text, fontSize = TS.title, fontWeight = FontWeight.SemiBold,
            )
            Text(
                if (onSend != null) tr("แตะเรื่องเพื่อส่ง แตะดินสอเพื่อแก้ ทุกอย่างที่ส่งไปแก้ได้ที่นี่", "Tap a topic to send it, the pencil to change it. Everything that is sent can be changed here")
                else tr("แตะดินสอเพื่อแก้ ทุกอย่างที่ส่งไปแก้ได้ที่นี่ และตรงกับไฟล์ เลขา pretext.md ใน Obsidian", "Tap the pencil to change. It matches the file เลขา pretext.md in Obsidian"),
                color = C.muted, fontSize = TS.caption,
            )
            val n = note
            if (n == null) Text(tr("กำลังอ่าน pretext...", "Reading the pretext..."), color = C.muted, fontSize = TS.body)
            else {
                if (onSend != null) Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.card).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        tr("จะส่ง: พื้นฐาน, เรื่องที่เลือก, Claude รู้จักคุณ $knowsCount ข้อ, งาน, นัด 14 วัน, แชตนี้", "Sends: the base, the topic, what Claude knows of you ($knowsCount lines), tasks, 14 days of events, this chat"),
                        Modifier.weight(1f), color = C.text2, fontSize = TS.caption,
                    )
                    Text(
                        tr("ดูข้อความ", "Preview"),
                        Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).clickable { previewing = "" }.padding(4.dp),
                        color = C.accentText, fontSize = TS.caption, fontWeight = FontWeight.SemiBold,
                    )
                }
                PartRow(tr("พื้นฐาน (ส่งทุกครั้ง)", "Base (always sent)"), n.base.lines().firstOrNull().orEmpty(), null) { which = SecretaryPretext.BASE; editing = SecretaryPretext.BASE to SecretaryPretext.Part(SecretaryPretext.BASE, n.base) }
                n.situations.forEach { p ->
                    PartRow(p.title, p.body.lines().firstOrNull().orEmpty(), onSend?.let { { it(n, p) } }) { which = ""; editing = p.title to p }
                }
                PartRow(tr("ตอนจบ (ส่งทุกครั้ง)", "Ending (always sent)"), n.ending.lines().firstOrNull().orEmpty(), null) { which = SecretaryPretext.ENDING; editing = SecretaryPretext.ENDING to SecretaryPretext.Part(SecretaryPretext.ENDING, n.ending) }
                PartRow(tr("Claude รู้จักคุณ", "What Claude knows of you"), tr("$knowsCount ข้อ อ่านและแก้ได้", "$knowsCount lines, read and change"), null) { knowsOpen = true }
                TextButton(onClick = { which = ""; editing = null to SecretaryPretext.Part("", "") }) { Text(tr("+ เพิ่มเรื่อง", "+ Add topic"), color = C.accentText) }
                if (onSend != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Box(
                        Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(C.accent).clickable { onSend(n, null) },
                        contentAlignment = Alignment.Center,
                    ) { Text(tr("ส่งเป็นไฟล์ .md", "Send as a .md file"), color = C.onAccent, fontSize = TS.body, fontWeight = FontWeight.SemiBold) }
                    Box(
                        Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(C.card).clickable { onSend(n, null) }.padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(tr("ส่งโดยไม่เลือกเรื่อง", "Send without a topic"), color = C.text2, fontSize = TS.body) }
                }
            }
        }
    }
    if (knowsOpen) KnowsDialog(vm) { knowsOpen = false }
    previewing?.let { _ ->
        var text by remember { mutableStateOf<String?>(null) }
        LaunchedEffect(Unit) { note?.let { text = vm.claudePack(it, null, count = false) } }
        AlertDialog(
            onDismissRequest = { previewing = null },
            containerColor = C.raised,
            title = { Text(tr("ข้อความที่จะส่ง", "What will be sent")) },
            text = { Text(text ?: "...", Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), color = C.text2, fontSize = TS.caption) },
            confirmButton = { TextButton(onClick = { previewing = null }) { Text(tr("ปิด", "Close"), color = C.accent) } },
        )
    }
    editing?.let { (old, part) ->
        var title by remember(old) { mutableStateOf(part.title) }
        var body by remember(old) { mutableStateOf(part.body) }
        val fixed = old == SecretaryPretext.BASE || old == SecretaryPretext.ENDING
        AlertDialog(
            onDismissRequest = { editing = null },
            containerColor = C.raised,
            title = { Text(if (fixed) tr("แก้ ${part.title}", "Change ${part.title}") else if (old == null) tr("เพิ่มเรื่อง", "Add a topic") else tr("แก้เรื่อง", "Edit topic")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (fixed) Text(
                        if (old == SecretaryPretext.BASE) tr("ส่งเป็นส่วนแรกทุกครั้ง ไม่ว่าเลือกเรื่องไหน", "Sent first, every time") else tr("ส่งเป็นส่วนท้ายทุกครั้ง", "Sent last, every time"),
                        color = C.muted, fontSize = TS.caption,
                    )
                    else Field(title, { title = it }, tr("ชื่อปุ่ม เช่น ก่อนประชุม", "Button name"), single = true)
                    Field(body, { body = it }, tr("บอก Claude ว่าเรื่องนี้ต้องช่วยแบบไหน", "Tell Claude how to help with this"), single = false)
                }
            },
            confirmButton = {
                TextButton(enabled = (fixed || title.isNotBlank()) && body.isNotBlank(), onClick = {
                    val next = when (old) {
                        SecretaryPretext.BASE -> note?.copy(base = body.trim())
                        SecretaryPretext.ENDING -> note?.copy(ending = body.trim())
                        else -> note?.with(old, SecretaryPretext.Part(title.trim(), body.trim()))
                    }
                    next?.let { note = it; vm.savePretext(it) }
                    editing = null
                }) { Text(tr("บันทึก", "Save"), color = C.accent) }
            },
            dismissButton = {
                Row {
                    if (fixed) {
                        val d = SecretaryPretext.parse(SecretaryPretext.DEFAULT)
                        TextButton(onClick = { body = if (old == SecretaryPretext.BASE) d.base else d.ending }) { Text(tr("ใช้ค่าตั้งต้น", "Use the default"), color = C.amber) }
                    } else if (old != null) TextButton(onClick = { note?.with(old, null)?.let { note = it; vm.savePretext(it) }; editing = null }) { Text(tr("ลบ", "Delete"), color = C.red) }
                    TextButton(onClick = { editing = null }) { Text(tr("ยกเลิก", "Cancel"), color = C.text2) }
                }
            },
        )
    }
}

/** One part of the pretext: its name and first line; a tap on the row does [onTap] (when there is one), the pencil changes it. */
@Composable
private fun PartRow(title: String, line: String, onTap: (() -> Unit)?, onEdit: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.card).border(1.dp, C.cardBorder, RoundedCornerShape(14.dp))
            .then(if (onTap != null) Modifier.clickable(onClick = onTap) else Modifier.clickable(onClick = onEdit))
            .padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = C.text, fontSize = TS.body, fontWeight = FontWeight.Medium)
            Text(line, color = C.muted, fontSize = TS.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(C.raised).clickable(onClick = onEdit), contentAlignment = Alignment.Center) {
            Icon(Ic.pen, tr("แก้", "Edit"), tint = C.text2, modifier = Modifier.size(18.dp))
        }
    }
}

/** What Claude has learned of the owner (Claude รู้จักคุณ.md): the lines, to read and change. */
@Composable
internal fun KnowsDialog(vm: TaskViewModel, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { text = vm.knows() }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.raised,
        title = { Text(tr("Claude รู้จักคุณ", "What Claude knows of you")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("เลขาเติมให้จากที่คุยกัน ข้อที่ไม่ใช่แล้ว ลบหรือแก้ได้เลย", "The secretary adds to it from your talks. Change or delete what is no longer true"), color = C.muted, fontSize = TS.caption)
                text?.let { t -> Field(t, { text = it }, tr("ยังไม่มีข้อ", "Nothing yet"), single = false) }
            }
        },
        confirmButton = { TextButton(enabled = text != null, onClick = { text?.let(vm::saveKnows); onDismiss() }) { Text(tr("บันทึก", "Save"), color = C.accent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("ยกเลิก", "Cancel"), color = C.text2) } },
    )
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String, single: Boolean) {
    BasicTextField(
        value = value, onValueChange = onChange, singleLine = single,
        modifier = Modifier.fillMaxWidth().heightIn(min = if (single) 44.dp else 120.dp).clip(RoundedCornerShape(12.dp)).background(C.card)
            .border(1.dp, C.cardBorder, RoundedCornerShape(12.dp)).padding(12.dp),
        textStyle = TextStyle(color = C.text, fontSize = TS.body, fontFamily = AppFont),
        cursorBrush = SolidColor(C.accent),
        decorationBox = { inner -> Box { if (value.isEmpty()) Text(hint, color = C.faint, fontSize = TS.body); inner() } },
    )
}

/**
 * Where the file for Claude goes: the Claude app (to talk on), the secretary's room (attach it and type "รอบเลขา" for an
 * urgent round), the vault to keep, or plain text when a file cannot be attached.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SendSheet(vm: TaskViewModel, note: SecretaryPretext.Note, part: SecretaryPretext.Part?, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var text by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { text = vm.claudePack(note, part) }
    val name = remember {
        val n = java.time.LocalDateTime.now()
        "เลขา %04d-%02d-%02d %02d%02d.md".format(n.year, n.monthValue, n.dayOfMonth, n.hour, n.minute)
    }
    fun toast(t: String) = android.widget.Toast.makeText(context, t, android.widget.Toast.LENGTH_LONG).show()
    fun asText(t: String) { shareToClaude(context, t); onDismiss() }
    fun file(t: String, claudeApp: Boolean, hint: String?) {
        if (shareFile(context, name, t, claudeApp)) { hint?.let(::toast); onDismiss() } else { toast(tr("แนบไฟล์ไม่ได้ ส่งเป็นข้อความแทน", "Could not attach the file, sending text instead")); asText(t) }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = C.raised) {
        Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (part != null) tr("ส่งเรื่อง ${part.title}", "Send ${part.title}") else tr("ส่งให้ Claude", "Send to Claude"),
                color = C.text, fontSize = TS.title, fontWeight = FontWeight.SemiBold,
            )
            val t = text
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.card).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(name, color = C.text, fontSize = TS.body)
                Text(if (t == null) tr("กำลังเตรียม...", "Preparing...") else tr("${(t.toByteArray().size + 1023) / 1024} KB พร้อมส่ง", "${(t.toByteArray().size + 1023) / 1024} KB, ready"), color = C.muted, fontSize = TS.caption)
            }
            SendOption("1", tr("ส่งไปแอป Claude", "To the Claude app"), tr("แนบไฟล์ .md แล้วคุยเสียงต่อ แนะนำ", "Attach the .md file and talk on (recommended)"), true, t != null) { file(t!!, true, null) }
            SendOption("2", tr("ส่งเข้าห้องเลขา", "To the secretary's room"), tr("แนบไฟล์ แล้วพิมพ์ รอบเลขา สำหรับงานด่วน เลขาจะอ่านทันที", "Attach it and type รอบเลขา for an urgent round"), false, t != null) {
                file(t!!, false, tr("เปิดห้องเลขา แนบไฟล์ แล้วพิมพ์ รอบเลขา", "Open the secretary's room, attach the file and type รอบเลขา"))
            }
            SendOption("3", tr("บันทึกไว้ในคลัง", "Keep in the vault"), tr("เก็บที่ Omni/ส่งเลขา ไว้ดูหรือส่งทีหลัง", "Kept in Omni/ส่งเลขา to read or send later"), false, t != null) {
                vm.keepSendFile(name, t!!); toast(tr("เก็บไว้ที่ Omni/ส่งเลขา แล้ว", "Kept in Omni/ส่งเลขา")); onDismiss()
            }
            SendOption("4", tr("ส่งเป็นข้อความ", "Send as text"), tr("เฉพาะเมื่อแนบไฟล์ไม่ได้ ข้อความยาวอาจถูกตัด", "Only when a file cannot be attached; a long text may be cut"), false, t != null) { asText(t!!) }
        }
    }
}

@Composable
private fun SendOption(n: String, title: String, sub: String, main: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (main) C.accentDeep else C.card).border(1.dp, if (main) C.accentLine else C.cardBorder, RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(if (main) C.accent else C.raised), contentAlignment = Alignment.Center) {
            Text(n, color = if (main) C.onAccent else C.text2, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, color = C.text, fontSize = TS.body, fontWeight = FontWeight.SemiBold)
            Text(sub, color = C.muted, fontSize = TS.caption)
        }
    }
}

/** Shares [text] as a .md file (kept in the cache for a day); to the Claude app when [claudeApp], else wherever the owner picks. False if it cannot. */
internal fun shareFile(context: Context, name: String, text: String, claudeApp: Boolean, chooser: String = tr("ส่งเข้าห้องเลขา", "Send to the secretary's room")): Boolean = runCatching {
    val dir = java.io.File(context.cacheDir, "send").also { it.mkdirs() }
    dir.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86_400_000L }?.forEach { it.delete() }
    val file = java.io.File(dir, name.replace(Regex("[^\\w ก-๙.-]"), "-"))
    file.writeText(text)
    val uri = androidx.core.content.FileProvider.getUriForFile(context, context.packageName + ".files", file)
    val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    share.clipData = android.content.ClipData.newRawUri(name, uri)
    val toClaude = Intent(share).setPackage("com.anthropic.claude").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (claudeApp) {
        try { context.startActivity(toClaude) } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent.createChooser(share, tr("ส่งให้ Claude", "Send to Claude")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    } else context.startActivity(Intent.createChooser(share, chooser).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
}.getOrDefault(false)

/** Opens Claude's app with [text] ready to send; another app can take it when Claude's is not installed. */
internal fun shareToClaude(context: Context, text: String) {
    val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    try {
        context.startActivity(Intent(share).setPackage("com.anthropic.claude").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent.createChooser(share, tr("ส่งให้ Claude", "Send to Claude")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}


/** In Settings, Secretary and AI: the parts of what is sent to Claude, and what it knows, each to open and change. */
@Composable
fun ClaudeSettingsRows(vm: TaskViewModel) {
    var pretext by remember { mutableStateOf(false) }
    var knows by remember { mutableStateOf(false) }
    Card {
        NavRow(tr("ข้อความที่ส่งให้ Claude", "What is sent to Claude"), tr("พื้นฐาน เรื่องที่คุย และตอนจบ แก้ได้ทั้งหมด", "The base, the topics and the ending, all can be changed")) { pretext = true }
        Divider(start = 16.dp)
        NavRow(tr("Claude รู้จักคุณ", "What Claude knows of you"), tr("ที่ Claude เรียนรู้จากการคุย อ่านและแก้ได้", "What Claude learned from your talks, read and change")) { knows = true }
    }
    if (pretext) ClaudeSheet(vm, { pretext = false }, null)
    if (knows) KnowsDialog(vm) { knows = false }
}

/** One button over the chat box: the answer's first button stands out; a long press changes the owner's bubble. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DeskChip(label: String, first: Boolean = false, more: Boolean = false, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    Box(
        Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp)).background(if (first) C.accentDeep else C.raised)
            .border(1.dp, if (first || more) C.accentLine else C.cardBorder, RoundedCornerShape(20.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (more) C.accentText else if (first) C.text else C.text2, fontSize = TS.body, maxLines = 1) }
}
