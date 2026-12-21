package app.omnitask.widget

import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.runComposition
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Widgets whose composition runs inside the app while they are in use: the month, the Today (several days) and the
 * secretary widgets.
 *
 * Glance's own way draws a widget in a background job (WorkManager), and the owner's phone (OPPO, ColorOS) holds that
 * job while it has frozen the app: the month widget's taps waited about five seconds behind it, the Today widget's
 * ‹ › never moved the page, and a newly placed secretary widget kept Glance's loading circle because its first picture
 * was never drawn (owner, 2026-12-21). Here the composition runs in the app's own process (Glance's [runComposition]),
 * and each new picture goes straight to [AppWidgetManager]. A tap comes through [MonthTapActivity], which the phone
 * starts at once, changes the widget's state and is sent to the composition as an event ([show]); the launcher's own
 * requests are answered from here too ([again], or [keep] when there is no composition yet), so one composition draws
 * each widget.
 */
internal object LiveWidgets {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** A composition that ends by itself is started again while its widget was tapped in the last [KEEP_MS]. */
    private const val KEEP_MS = 90_000L

    /** How long a receiver waits for the first picture of a composition it started, before it lets the app go. */
    private const val FIRST_PICTURE_MS = 8_000L

    private val running = HashMap<Int, Job>()

    /** The picture each widget was given last, to give again when the launcher asks. */
    private val lastViews = HashMap<Int, RemoteViews>()

    /** When each widget was last tapped, in currentTimeMillis. */
    private val tapped = HashMap<Int, Long>()

    /** Completed by the first picture of each widget, for a receiver that waits for it. */
    private val firstPicture = HashMap<Int, CompletableDeferred<Unit>>()

    /** When any kept widget was last tapped, in elapsedRealtime, for the log and for [Stalls]. */
    @Volatile
    var lastTapAt = 0L
        private set

    /** Changes when the vault or the calendar did; a kept composition reads its data again when it sees a new one. */
    val STAMP = longPreferencesKey("stamp")

    fun key(context: Context, id: GlanceId): Int = runCatching { GlanceAppWidgetManager(context).getAppWidgetId(id) }.getOrDefault(-1)

    /** How many sizes the launcher asks this widget for: Glance composes and sends the whole widget once for each. */
    fun sizes(context: Context, widgetId: Int): Int = runCatching {
        if (android.os.Build.VERSION.SDK_INT < 31) return@runCatching 1
        @Suppress("DEPRECATION")
        AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId)
            .getParcelableArrayList<android.util.SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)?.size ?: 1
    }.getOrDefault(-1)

    /**
     * Shows a tap's change on [id]: the kept composition hears of it and draws, or one is started for it. [change]
     * writes the widget's own saved state first (null when the change is kept elsewhere, as the month's place is).
     */
    suspend fun show(context: Context, make: () -> GlanceAppWidget, id: GlanceId, change: ((MutablePreferences) -> Unit)? = null) {
        val app = context.applicationContext
        val widgetId = key(app, id)
        lastTapAt = SystemClock.elapsedRealtime()
        synchronized(running) { tapped[widgetId] = System.currentTimeMillis() }
        if (change != null) runCatching { updateAppWidgetState(app, id) { change(it) } }.onFailure { WidgetLog.add("save failed widget=$widgetId $it") }
        val session = GlanceSessions.session(widgetId)
        WidgetLog.add("tap widget=$widgetId ${make().javaClass.simpleName} session=${session != null}")
        Stalls.watch(app)
        // A change in the saved state reaches a running composition only as an event to its session; without one to
        // send it to, the composition starts again and reads the state afresh.
        if (change != null && session == null) synchronized(running) { running.remove(widgetId) }?.cancel()
        val job = keep(app, make, id, widgetId, null) { views -> publish(app, widgetId, views) }
        if (session != null) scope.launch { runCatching { GlanceSessions.updateGlance(session) }.onFailure { WidgetLog.add("event failed $it") } }
        else WidgetLog.add("no session, job active=${job.isActive}")
    }

    /** Tells a kept composition that its state or data changed; false when this widget has none. */
    fun poke(context: Context, id: GlanceId): Boolean {
        val session = GlanceSessions.session(key(context, id)) ?: return false
        scope.launch { runCatching { GlanceSessions.updateGlance(session) } }
        return true
    }

    /**
     * Sets a new [STAMP] on every widget of [make]'s kind and has each draw with fresh data: a kept composition hears
     * of it, and a widget without one gets one started here, so none waits on Glance's background job.
     */
    suspend fun refresh(context: Context, make: () -> GlanceAppWidget, receiver: Class<out BroadcastReceiver>, stamp: Long = System.currentTimeMillis()) {
        val app = context.applicationContext
        // The launcher's own list, by receiver: Glance's list of its widgets is kept by its own update path, which
        // these widgets no longer take.
        AppWidgetManager.getInstance(app).getAppWidgetIds(ComponentName(app, receiver)).forEach { widgetId ->
            runCatching {
                val id = GlanceAppWidgetManager(app).getGlanceIdBy(widgetId)
                updateAppWidgetState(app, id) { it[STAMP] = stamp }
                if (!poke(app, id)) keep(app, make, id, widgetId, null) { views -> publish(app, widgetId, views) }
            }.onFailure { WidgetLog.add("refresh failed ${make().javaClass.simpleName} $it") }
        }
    }

    /** Gives the launcher the last picture again and has the composition draw afresh; false when there is none yet. */
    fun again(context: Context, widgetId: Int, options: Bundle?): Boolean {
        val views = synchronized(running) { lastViews[widgetId] } ?: return false
        WidgetLog.add("launcher asked widget=$widgetId options=${options != null}")
        runCatching { AppWidgetManager.getInstance(context).updateAppWidget(widgetId, views) }
        val session = GlanceSessions.session(widgetId) ?: return false
        scope.launch { runCatching { if (options != null) GlanceSessions.updateAppWidgetOptions(session, options) else GlanceSessions.updateGlance(session) } }
        return true
    }

    /**
     * Answers the launcher (an update, a new size, a widget just placed) for [widgetIds]: a kept composition gives its
     * picture again, and one is started for a widget without one. The receiver holds the app awake until each started
     * one has drawn its first picture, so the phone does not freeze the app in between.
     */
    fun answer(receiver: BroadcastReceiver, context: Context, make: () -> GlanceAppWidget, widgetIds: IntArray, options: Bundle? = null) {
        val app = context.applicationContext
        val started = widgetIds.filter { !again(app, it, options) }
        if (started.isEmpty()) return
        val pending = receiver.goAsync()
        scope.launch {
            try {
                val waits = started.map { widgetId ->
                    val id = GlanceAppWidgetManager(app).getGlanceIdBy(widgetId)
                    val first = synchronized(running) { firstPicture.getOrPut(widgetId) { CompletableDeferred() } }
                    keep(app, make, id, widgetId, null) { views -> publish(app, widgetId, views) }
                    first
                }
                val drawn = withTimeoutOrNull(FIRST_PICTURE_MS) { waits.forEach { it.await() } } != null
                WidgetLog.add("launcher asked ${make().javaClass.simpleName} ${started.joinToString()} drawn=$drawn")
            } catch (e: Exception) {
                WidgetLog.add("answer failed $e")
            } finally {
                pending.finish()
            }
        }
    }

    /** Ends the kept composition of a widget the owner took off the home screen. */
    fun forget(widgetIds: IntArray) {
        synchronized(running) {
            widgetIds.forEach { widgetId ->
                running.remove(widgetId)?.cancel()
                lastViews.remove(widgetId)
                tapped.remove(widgetId)
                firstPicture.remove(widgetId)?.cancel()
            }
        }
    }

    private fun publish(context: Context, widgetId: Int, views: RemoteViews) {
        val began = SystemClock.elapsedRealtime()
        val first = synchronized(running) {
            lastViews[widgetId] = views
            firstPicture.remove(widgetId)
        }
        val result = runCatching { AppWidgetManager.getInstance(context).updateAppWidget(widgetId, views) }
        first?.complete(Unit)
        WidgetLog.add("drew widget=$widgetId ${WidgetLog.ms(lastTapAt)} ms after the last tap, handing over took ${WidgetLog.ms(began)} ms${result.exceptionOrNull()?.let { " failed $it" } ?: ""}")
    }

    /**
     * Keeps [id]'s composition running and hands each new picture to [publish]; [options] stands in for the launcher's
     * (the emulator test has no launcher). Falls back to Glance's own update when the composition cannot run here.
     */
    @OptIn(ExperimentalGlanceApi::class)
    fun keep(context: Context, make: () -> GlanceAppWidget, id: GlanceId, widgetId: Int, options: Bundle?, publish: (RemoteViews) -> Unit): Job = synchronized(running) {
        running[widgetId]?.takeIf { it.isActive } ?: scope.launch {
            try {
                do {
                    val began = SystemClock.elapsedRealtime()
                    WidgetLog.add("composition starts widget=$widgetId ${make().javaClass.simpleName} sizes=${sizes(context, widgetId)}")
                    val state = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)
                    val sizes = options ?: AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId)
                    var drawn = 0
                    make().runComposition(context, id, options = sizes, state = state).conflate().collect { publish(it); drawn++ }
                    WidgetLog.add("composition ended widget=$widgetId after ${WidgetLog.ms(began)} ms, $drawn pictures")
                    // Nothing drawn here: Glance's own update takes over. One that ends at once would only spin.
                    if (drawn == 0) {
                        make().update(context, id)
                        break
                    }
                    if (WidgetLog.ms(began) < 1_000) break
                } while (System.currentTimeMillis() - (synchronized(running) { tapped[widgetId] } ?: 0L) < KEEP_MS)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                WidgetLog.add("composition failed widget=$widgetId $e")
                runCatching { make().update(context, id) }
            }
        }.also { running[widgetId] = it }
    }
}
