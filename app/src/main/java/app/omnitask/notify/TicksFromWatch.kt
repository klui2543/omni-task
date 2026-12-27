package app.omnitask.notify

import android.content.Context
import android.net.Uri
import android.util.Log
import app.omnitask.data.BehaviorLog
import app.omnitask.data.RecurHistory
import app.omnitask.data.TaskLine
import app.omnitask.data.VaultRepository
import app.omnitask.model.Behavior
import app.omnitask.model.Task
import app.omnitask.model.WatchDial
import app.omnitask.model.WatchTodo
import app.omnitask.time.*
import app.omnitask.widget.OmniWidgets
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

/**
 * Writes the tasks ticked on the watch into their notes, the way a tick on a widget is, or takes such a tick back
 * ([WatchTodo]). What the watch sent is kept until it is done, so notes that cannot be read now are tried again with the
 * next schedule ([DialToWatch]).
 */
object TicksFromWatch {
    private const val TAG = "TicksFromWatch"
    private const val INBOX = "inbox"
    private const val KEPT = "kept"

    private fun prefs(context: Context) = context.getSharedPreferences("omni-watch-ticks", Context.MODE_PRIVATE)

    /** What was heard, written lately and refused, as the next schedule tells the watch. */
    fun kept(context: Context): WatchTodo.Kept = WatchTodo.parseKept(prefs(context).getString(KEPT, null)).since(LocalDate.now().toEpochDays())

    internal fun keep(context: Context, text: String?) {
        prefs(context).edit().putString(INBOX, text).commit()
    }

    /** Ticks from the watch, maybe made a while ago. Ends when the watch was told, as the phone may freeze the app after it. */
    fun received(context: Context, text: String?) {
        keep(context, text)
        work(context)
        runBlocking { DialToWatch.sendNow(context) }
    }

    /** Does what the watch sent and was not done yet. */
    @Synchronized
    fun work(context: Context, read: () -> List<Task> = { Scheduler.readVaultTasks(context) }, redraw: () -> Unit = { redraw(context) }) {
        val ticks = WatchTodo.parse(prefs(context).getString(INBOX, null))
        val kept = kept(context)
        if (ticks.none { it.at > kept.heard }) return
        val repo = VaultRepository(context)
        runCatching {
            WatchTodo.hear(
                kept, ticks, LocalDate.now().toEpochDays(),
                read = read,
                write = { task, tick -> attempt("tick") { write(context, repo, task, tick) } },
                takeBack = { attempt("undo") { takeBack(context, repo, it) } != null },
                keep = { prefs(context).edit().putString(KEPT, it.render()).commit() },
            )
        }.onFailure { Log.w(TAG, "the notes could not be read; the ticks wait", it) }
        // Nothing done, nothing to redraw; the redrawing sends a schedule, which would come straight back here.
        if (kept(context).heard == kept.heard) return
        redraw()
    }

    private fun redraw(context: Context) {
        runCatching { Scheduler.reschedule(context, Scheduler.loadVaultTasks(context)) }.onFailure { Log.w(TAG, "the alarms were not set again", it) }
        runBlocking { runCatching { OmniWidgets.refresh(context) }.onFailure { Log.w(TAG, "the widgets were not redrawn", it) } }
    }

    private fun <T : Any> attempt(what: String, act: () -> T?): T? =
        runCatching(act).onFailure { Log.w(TAG, "the $what was not written", it) }.getOrNull()

    private fun write(context: Context, repo: VaultRepository, task: Task, tick: WatchTodo.Tick): WatchTodo.Written? {
        // The day it was ticked, however late it comes; a watch whose clock is far off has no say in it.
        val now = LocalDateTime.now()
        val day = LocalDate.fromEpochDays(tick.day).takeIf { it <= now.date && it >= now.date.minusDays(WatchDial.DAYS_AHEAD.toLong()) } ?: now.date
        var change: VaultRepository.BlockChange? = null
        if (task.recurrence != null) repo.completeRecurring(task, day) { change = it }
        else change = repo.rewriteLineRecorded(task) { TaskLine.setDone(it, true, day) }
        val done = change ?: return null
        val event = Behavior.of(Behavior.DONE, task, if (day == now.date) now else day.atTime(23, 59), BehaviorLog.SRC)
        BehaviorLog.record(context, event)
        return WatchTodo.Written(
            tick.id, task.title, day.toEpochDays(), tick.late, done.fileUri, done.filePath, done.index, done.before, done.after,
            recurring = task.recurrence != null, event = event.id, writtenOn = now.date.toEpochDays(), listed = WatchTodo.isListed(task, day),
        )
    }

    private fun takeBack(context: Context, repo: VaultRepository, w: WatchTodo.Written) {
        repo.swapBlock(VaultRepository.BlockChange(w.fileUri, w.filePath, w.index, w.before, w.after), undo = true)
        if (w.recurring) RecurHistory.remove(context, w.title, LocalDate.fromEpochDays(w.day))
        val vault = Scheduler.vault(context) ?: return
        // The task is open again either way; only the log of what was done would keep a word too many.
        w.event?.let { id -> runCatching { BehaviorLog.forget(context, repo, vault, setOf(id)) }.onFailure { Log.w(TAG, "the log kept a tick taken back", it) } }
    }
}
