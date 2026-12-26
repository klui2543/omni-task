package app.omnitask.notify

import android.content.Context
import android.util.Log
import app.omnitask.data.CalendarReader
import app.omnitask.data.FreeTimeSource
import app.omnitask.model.Profile
import app.omnitask.model.Task
import app.omnitask.model.WatchAgenda
import app.omnitask.model.WatchDial
import app.omnitask.model.WatchFree
import app.omnitask.model.WatchTodo
import app.omnitask.model.tr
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
 * Keeps the calendar watch face told of the events and the timed tasks ([WatchDial]), and the watch's list and widget of
 * every task and event with its details ([WatchAgenda]). Sent with every refresh of the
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
        // Before the reading: an answer that comes in between is then not said to be heard.
        val answered = AnswersFromWatch.heard(context)
        // When the calendar or the vault cannot be read, the watch keeps what it has: an empty dial would say "free".
        val known = runCatching { known(context) }.onFailure { Log.w(TAG, "the schedule could not be read; the watch keeps its last one", it) }.getOrNull() ?: return
        runCatching {
            put(context, WatchDial.PATH, WatchDial.KEY, packed(plan(known).copy(open = open(context, known.today), answered = answered), ::startOfDay))
            // With no watch in reach it waits on the phone, so the time stays that of the last one that could arrive.
            val inReach = Tasks.await(Wearable.getNodeClient(context).connectedNodes, PUT_SECONDS, TimeUnit.SECONDS).isNotEmpty()
            if (inReach) prefs(context).edit().putLong(SENT, System.currentTimeMillis()).apply()
        }.onFailure { Log.w(TAG, "the schedule did not go to the watch", it) }
        runCatching { put(context, WatchAgenda.PATH, WatchAgenda.KEY, packed(agenda(context, known), ::startOfDay)) }.onFailure { Log.w(TAG, "the list did not go to the watch", it) }
    }

    private fun millis(t: LocalDateTime) = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private fun startOfDay(day: Int) = millis(LocalDate.fromEpochDays(day).atStartOfDay())

    private fun put(context: Context, path: String, key: String, bytes: ByteArray) {
        val request = PutDataMapRequest.create(path).apply { dataMap.putByteArray(key, bytes) }.asPutDataRequest().setUrgent()
        Tasks.await(Wearable.getDataClient(context).putDataItem(request), PUT_SECONDS, TimeUnit.SECONDS)
    }

    /** What both messages are made from, read at one moment. [events] reach as far as the agenda does. */
    private class Known(
        val today: LocalDate, val events: List<CalendarEvent>, val names: Map<Long, String>, val looks: Map<Long, CalendarReader.Look>?,
        val picked: Map<Long, Int?>, val ticks: WatchTodo.Kept, val tasksOnFace: Boolean, readTasks: () -> List<Task>,
    ) {
        private val read by lazy { runCatching(readTasks) }

        /** Fails when the notes cannot be read. */
        val tasks: List<Task> get() = read.getOrThrow()
        val from: LocalDate get() = today.minusDays(WatchAgenda.DAYS_BACK.toLong())
        val until: LocalDate get() = today.plusDays(WatchAgenda.DAYS_AHEAD.toLong())
        val taskColor get() = picked[CalendarStyles.TASKS]
        fun color(e: CalendarEvent): Int? = picked[e.calendarId] ?: looks?.get(e.id)?.color
    }

    /** The schedule as the watch gets it, read from the phone now. Throws when the calendar or the vault cannot be read. */
    internal fun plan(context: Context): WatchDial.Plan = plan(known(context))

    private fun known(context: Context): Known {
        check(CalendarReader.hasPermission(context)) { "no permission to read the calendar" }
        val today = LocalDate.now()
        val from = today.minusDays(WatchAgenda.DAYS_BACK.toLong()).atStartOfDay()
        val until = today.plusDays(WatchAgenda.DAYS_AHEAD.toLong()).atStartOfDay()
        // As kept on the phone, not the screens' own state: this runs behind them.
        val kept = CalendarStyles.kept(context)
        val calendars = CalendarReader.calendars(context)
        val shown = CalendarStyles.onWatch(calendars, CalendarReader.hiddenIds(context), kept, profile(context))
        // Only those calendars are read, so the owner's own event is never the one dropped as the same as someone else's.
        val events = CalendarReader.events(context, from, until, calendars = shown, strict = true)
        // The list comes back empty when the phone does not answer, and then nobody's calendar can be told apart.
        check(calendars.any { !it.direct } || CalendarReader.events(context, from, until, strict = true).isEmpty()) { "no list of calendars" }
        val looks = CalendarReader.looks(context, from, until, shown)
        // The colour picked in Omni for the calendar (owner, 2026-12-26), else the event's own, as in Google Calendar.
        val picked = kept.mapValues { (_, style) -> style.color?.let(CalendarStyles.PALETTE::getOrNull)?.toArgb() }
        // Before the notes: a tick written in between is then not said to be heard, and the watch keeps showing it as its own.
        val ticks = TicksFromWatch.kept(context)
        return Known(today, events, calendars.associate { it.id to it.name }, looks, picked, ticks, CalendarStyles.tasksOnWatch(kept)) { Scheduler.readVaultTasks(context) }
    }

    private fun plan(known: Known): WatchDial.Plan {
        val from = known.today.minusDays(WatchDial.DAYS_BACK.toLong())
        val until = known.today.plusDays(WatchDial.DAYS_AHEAD.toLong())
        val events = known.events.filter { it.begin < until.atStartOfDay() }
        val tasks = if (known.tasksOnFace) known.tasks else emptyList()
        val plan = WatchDial.plan(events, tasks, from, until, ::millis, place = { known.looks?.get(it.id)?.place.orEmpty() }, taskColor = known.taskColor, color = known::color)
        return plan.copy(
            todos = if (known.tasksOnFace) WatchTodo.list(tasks, known.ticks.written, known.today, until) else emptyList(),
            taskColor = known.taskColor, heard = known.ticks.heard, refused = known.ticks.refused,
        )
    }

    /** The free time as the panel and the widget have it; null, and then no lines on the dial, when it cannot be told. */
    private fun open(context: Context, today: LocalDate): List<WatchFree.Day>? = runCatching {
        val read = FreeTimeSource.load(context, LocalDateTime.now(), partner = true) as? FreeTimeSource.Read.Ok ?: return@runCatching null
        val until = today.plusDays(WatchDial.DAYS_AHEAD.toLong())
        val theirs = read.theirs.takeIf { read.partner == FreeTimeSource.Partner.READ }
        val looks = theirs?.let { t -> CalendarReader.looks(context, today.atStartOfDay(), until.atStartOfDay(), t.map { it.calendarId }.toSet()) }
        WatchFree.days(read.days, theirs, today, until, place = { looks?.get(it.id)?.place.orEmpty() }, millis = ::millis)
    }.onFailure { Log.w(TAG, "the free time could not be read", it) }.getOrNull()

    /**
     * Every task and event with its details; an event whose details could not be read says so. All the tasks are here, also
     * when they are switched off on the face.
     */
    private fun agenda(context: Context, known: Known): WatchAgenda.Agenda {
        val reminders = runCatching { CalendarReader.reminders(context, known.events.map { it.id }) }.onFailure { Log.w(TAG, "reminders unreadable", it) }.getOrNull()
        val unread = tr("อ่านรายละเอียดบางส่วนไม่ได้ ดูใน Google ปฏิทินบนมือถือ", "Some details could not be read. See Google Calendar on the phone")
        return WatchAgenda.of(
            known.events, known.tasks, known.ticks.written, known.today, known.from, known.until, ::millis,
            taskColor = known.taskColor, heard = known.ticks.heard, refused = known.ticks.refused, kinds = Scheduler.customKinds(context),
        ) { e ->
            val look = known.looks?.get(e.id)
            // An event read from Google itself, not from the phone's calendar, comes with its title and time only.
            val notes = if (e.id >= 0 && (known.looks == null || reminders == null)) listOfNotNull(look?.notes?.ifBlank { null }, unread).joinToString("\n\n")
            else look?.notes ?: tr("ดูรายละเอียดได้ใน Google ปฏิทินบนมือถือ", "See the details in Google Calendar on the phone")
            WatchAgenda.About(known.color(e), look?.place.orEmpty(), notes, reminders?.get(e.id).orEmpty(), look?.repeats == true, known.names[e.calendarId].orEmpty())
        }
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
            val bytes = gzip(now.render())
            if (bytes.size <= most || now.until - now.from <= WatchDial.DAYS_BACK + 2) return bytes
            val last = now.until - 3
            now = now.upTo(last, startOfDay(last))
        }
    }

    /** [agenda] as it is sent, with shorter details, and then fewer days ahead, while it is over [most] bytes. */
    internal fun packed(agenda: WatchAgenda.Agenda, startOfDay: (Int) -> Long, most: Int = MOST_BYTES): ByteArray =
        WatchAgenda.fit(agenda, startOfDay, { gzip(it.render()) }) { it.size <= most }

    private fun gzip(text: String): ByteArray = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(text.encodeToByteArray()) } }.toByteArray()
}
