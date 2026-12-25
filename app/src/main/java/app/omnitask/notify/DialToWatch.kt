package app.omnitask.notify

import android.content.Context
import android.util.Log
import app.omnitask.data.CalendarReader
import app.omnitask.model.Profile
import app.omnitask.model.WatchDial
import app.omnitask.model.WatchTodo
import app.omnitask.time.*
import app.omnitask.ui.CalendarStyles
import androidx.compose.ui.graphics.toArgb
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import java.io.ByteArrayOutputStream
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

/**
 * Keeps the calendar watch face told of the events and the timed tasks ([WatchDial]). Sent with every refresh of the
 * widgets, so whatever changes them changes the face. Wear OS keeps what is written for a watch out of reach, and
 * sends nothing when it is the same as before.
 */
object DialToWatch {
    private const val TAG = "DialToWatch"

    /** Wear OS takes 100 KB in one item; the rest is room for its own words. */
    private const val MOST_BYTES = 90_000
    private const val SETTLE_MS = 1_500L
    private const val ENOUGH_MS = 8_000L
    private const val PUT_SECONDS = 5L
    private const val SENT = "sent"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var waiting: Job? = null

    /** One at a time, so that a slow reading never lands on top of a newer one. */
    private val turn = Mutex()

    /** Sends a moment from now, once for several calls: nobody who redraws the widgets waits for the watch. */
    @Synchronized
    fun soon(context: Context) {
        waiting?.cancel()
        waiting = scope.launch {
            delay(SETTLE_MS)
            withContext(NonCancellable) { send(context.applicationContext) }
        }
    }

    /**
     * Sends now, for work in the background that ends with its caller, and waits until Wear OS has it, but no longer than
     * [ENOUGH_MS]: a slow reading goes on by itself. False when it was not done by then.
     */
    suspend fun sendNow(context: Context): Boolean {
        synchronized(this) { waiting?.cancel() }
        val job = scope.launch { send(context.applicationContext) }
        return withTimeoutOrNull(ENOUGH_MS) { job.join() } != null
    }

    private suspend fun send(context: Context) = turn.withLock { read(context) }

    private fun read(context: Context) {
        // Ticks the watch sent while the notes could not be read are tried again here.
        TicksFromWatch.work(context)
        // When the calendar or the vault cannot be read, the watch keeps what it has: an empty dial would say "free".
        val plan = runCatching { plan(context) }.onFailure { Log.w(TAG, "the schedule could not be read; the watch keeps its last one", it) }.getOrNull() ?: return
        runCatching {
            val request = PutDataMapRequest.create(WatchDial.PATH).apply { dataMap.putByteArray(WatchDial.KEY, packed(plan, ::startOfDay)) }.asPutDataRequest().setUrgent()
            Tasks.await(Wearable.getDataClient(context).putDataItem(request), PUT_SECONDS, TimeUnit.SECONDS)
            // With no watch in reach it waits on the phone, so the time stays that of the last one that could arrive.
            val inReach = Tasks.await(Wearable.getNodeClient(context).connectedNodes, PUT_SECONDS, TimeUnit.SECONDS).isNotEmpty()
            if (inReach) prefs(context).edit().putLong(SENT, System.currentTimeMillis()).apply()
        }.onFailure { Log.w(TAG, "the schedule did not go to the watch", it) }
    }

    private fun millis(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun startOfDay(day: Int) = millis(LocalDate.fromEpochDays(day).atStartOfDay())

    /** The schedule as the watch gets it, read from the phone now. Throws when the calendar or the vault cannot be read. */
    internal fun plan(context: Context): WatchDial.Plan {
        check(CalendarReader.hasPermission(context)) { "no permission to read the calendar" }
        val today = LocalDate.now()
        val from = today.minusDays(WatchDial.DAYS_BACK.toLong())
        val until = today.plusDays(WatchDial.DAYS_AHEAD.toLong())
        // As kept on the phone, not the screens' own state: this runs behind them.
        val kept = CalendarStyles.kept(context)
        val calendars = CalendarReader.calendars(context)
        val shown = CalendarStyles.onWatch(calendars, CalendarReader.hiddenIds(context), kept, profile(context))
        // Only those calendars are read, so the owner's own event is never the one dropped as the same as someone else's.
        val events = CalendarReader.events(context, from.atStartOfDay(), until.atStartOfDay(), calendars = shown, strict = true)
        // The list comes back empty when the phone does not answer, and then nobody's calendar can be told apart.
        check(calendars.any { !it.direct } || CalendarReader.events(context, from.atStartOfDay(), until.atStartOfDay(), strict = true).isEmpty()) { "no list of calendars" }
        val looks = CalendarReader.looks(context, from.atStartOfDay(), until.atStartOfDay())
        // The colour picked in Omni for the calendar (owner, 2026-12-26), else the event's own, as in Google Calendar.
        val picked = kept.mapValues { (_, style) -> style.color?.let(CalendarStyles.PALETTE::getOrNull)?.toArgb() }
        // Before the notes: a tick written in between is then not said to be heard, and the watch keeps showing it as its own.
        val ticks = TicksFromWatch.kept(context)
        val withTasks = CalendarStyles.tasksOnWatch(kept)
        val tasks = if (withTasks) Scheduler.readVaultTasks(context) else emptyList()
        val plan = WatchDial.plan(events, tasks, from, until, ::millis, place = { looks[it.id]?.place.orEmpty() }, taskColor = picked[CalendarStyles.TASKS]) {
            picked[it.calendarId] ?: looks[it.id]?.color
        }
        return plan.copy(
            todos = if (withTasks) WatchTodo.list(tasks, ticks.written, today, until) else emptyList(),
            taskColor = picked[CalendarStyles.TASKS], heard = ticks.heard, refused = ticks.refused,
        )
    }

    /** The owner's shift words, as the punch reminders have them, which say what a shift calendar is. */
    internal fun profile(context: Context): Profile = PunchStore.shiftWords(context)?.let { Profile(shiftWords = it) } ?: Profile()

    /** When the schedule last went out with a watch connected, as epoch milliseconds; null when it never did. */
    fun sentAt(context: Context): Long? = prefs(context).getLong(SENT, 0).takeIf { it > 0 }

    private fun prefs(context: Context) = context.getSharedPreferences("omni-dial", Context.MODE_PRIVATE)

    /** [plan] as it is sent, with fewer days ahead while it is over [most] bytes. */
    internal fun packed(plan: WatchDial.Plan, startOfDay: (Int) -> Long, most: Int = MOST_BYTES): ByteArray {
        var now = plan
        while (true) {
            val bytes = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(now.render().encodeToByteArray()) } }.toByteArray()
            if (bytes.size <= most || now.until - now.from <= WatchDial.DAYS_BACK + 2) return bytes
            val last = now.until - 3
            now = now.upTo(last, startOfDay(last))
        }
    }
}
