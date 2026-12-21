package app.omnitask.widget

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.glance.appwidget.GlanceAppWidgetManager
import app.omnitask.R
import app.omnitask.data.CalendarReader
import app.omnitask.model.Lang
import app.omnitask.model.load
import app.omnitask.model.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import app.omnitask.time.now

/**
 * The month widget's reload button, as a short foreground service: pulling Google Calendar and reading the vault again
 * can take seconds, and a foreground service is not frozen while it runs. Day and month taps go through
 * [MonthTapActivity] instead (see there for why); one sent here is still taken.
 *
 * The service stays [LINGER_MS] after the last start, then ends. Android shows a foreground service's notification
 * once it has run for ten seconds, so a silent one shows in the shade while it runs.
 */
class MonthTapService : Service() {
    private val main = Handler(Looper.getMainLooper())

    /** Reloads still running; the service waits for them before it ends. */
    private var busy = 0

    /** The newest start: ending by it leaves the service running when a tap has arrived meanwhile. */
    private var lastStart = 0

    private val stop = Runnable { if (busy == 0) stopSelf(lastStart) else later() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        WidgetLog.attach(this)
        lastStart = startId
        toFront()
        intent?.let(::take)
        later()
        return START_NOT_STICKY
    }

    private fun take(intent: Intent) {
        WidgetLog.add("service started widget=${intent.getIntExtra(EXTRA_WIDGET, -1)} reload=${intent.getBooleanExtra(EXTRA_RELOAD, false)}")
        val app = applicationContext
        if (intent.getBooleanExtra(EXTRA_RELOAD, false)) {
            busy++
            LiveWidgets.scope.launch {
                try {
                    withContext(Dispatchers.IO) { runCatching { CalendarReader.requestSync(app, force = true) } }
                    OmniWidgets.refresh(app)
                    WidgetLog.add("reload asked on the widget")
                } catch (e: Exception) {
                    WidgetLog.add("reload failed $e")
                } finally {
                    main.post { busy--; later() }
                }
            }
            return
        }
        tapNow(app, intent)
    }

    /** Ends the service [LINGER_MS] from now, unless it is started again first. */
    private fun later() {
        main.removeCallbacks(stop)
        main.postDelayed(stop, LINGER_MS)
    }

    private fun toFront() {
        if (front) return
        runCatching {
            Lang.load(this)
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, tr("ปฏิทินบนหน้าจอหลัก", "Month widget"), NotificationManager.IMPORTANCE_MIN).apply { setShowBadge(false) },
            )
            val note = NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle(tr("กำลังโหลดปฏิทินใหม่", "Reloading the calendar"))
                .setSilent(true)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
                .build()
            if (Build.VERSION.SDK_INT >= 34) startForeground(NOTE_ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
            else startForeground(NOTE_ID, note)
            front = true
        }.onFailure { WidgetLog.add("foreground failed $it") }
    }

    // A short foreground service may run three minutes at a time; the next tap starts it again.
    @Deprecated("Android 15 calls the one with the service type")
    override fun onTimeout(startId: Int) = timedOut()

    override fun onTimeout(startId: Int, fgsType: Int) = timedOut()

    private fun timedOut() {
        WidgetLog.add("tap service ran its three minutes")
        stopForeground(STOP_FOREGROUND_REMOVE)
        front = false
        stopSelf(lastStart)
    }

    override fun onDestroy() {
        main.removeCallbacks(stop)
        front = false
        super.onDestroy()
    }

    companion object {
        /**
         * Shows a tap from [intent] on its widget: a day or ‹ › on the month widget, ‹ › or "วันนี้" on the Today widget
         * ([EXTRA_PAGE]), a question or "‹ คำถามอื่น" on the secretary widget ([EXTRA_ASK]), a task's ring on any widget
         * ([EXTRA_TICK]). A tap's own work runs off the main thread; the job ends once the widget shows it.
         */
        internal fun tapNow(app: android.content.Context, intent: Intent): Job {
            val widgetId = intent.getIntExtra(EXTRA_WIDGET, -1)
            val day = intent.getStringExtra(EXTRA_TAP_DAY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            val delta = if (intent.hasExtra(EXTRA_DELTA)) intent.getIntExtra(EXTRA_DELTA, 0) else null
            val page = if (intent.hasExtra(EXTRA_PAGE)) intent.getIntExtra(EXTRA_PAGE, 0) else null
            val ask = intent.getStringExtra(EXTRA_ASK)
            val tick = intent.getStringExtra(EXTRA_TICK)
            // Waits from before the change, so the picture that shows it is the one waited for.
            val drawn = LiveWidgets.nextPicture(widgetId)
            return LiveWidgets.scope.launch {
                try {
                    // A tick needs no widget: it is written even when the widget's id is gone.
                    if (tick != null) tickTask(app, tick)
                    else {
                        val id = GlanceAppWidgetManager(app).getGlanceIdBy(widgetId)
                        when {
                            day != null -> MonthWidget.act(app, id) { nav, now -> nav.tapDay(day, LocalDate.now(), now) }
                            delta != null -> MonthWidget.act(app, id) { nav, now -> if (delta == 0) nav.home(now) else nav.shift(delta, now) }
                            page != null -> TodayWidget.go(app, id, page)
                            ask != null -> AssistantWidget.ask(app, id, ask)
                        }
                    }
                    // A widget the app does not keep (the overdue widget) is drawn by Glance's own job, which has no
                    // picture to wait for here: it is given a moment while the app is still in front.
                    val shown = LiveWidgets.kept(widgetId) && settle(widgetId, drawn, if (tick != null) TICK_SETTLE_MS else SETTLE_MS)
                    if (!shown) {
                        LiveWidgets.stopWaiting(widgetId, drawn)
                        if (!LiveWidgets.kept(widgetId)) delay(GLANCE_MS)
                    }
                    WidgetLog.add("tap shown widget=$widgetId picture=$shown")
                } catch (e: CancellationException) {
                    LiveWidgets.stopWaiting(widgetId, drawn)
                    throw e
                } catch (e: Exception) {
                    LiveWidgets.stopWaiting(widgetId, drawn)
                    WidgetLog.add("tap failed $e")
                }
            }
        }

        /**
         * Waits for [first] and then until [widgetId]'s pictures stop coming: a change draws at once with the data the
         * composition had (a tick's new stamp, or a picture of the tap before this one), and again once it has read the
         * new data. False when no picture came in [KEPT_MS].
         */
        private suspend fun settle(widgetId: Int, first: kotlinx.coroutines.CompletableDeferred<Unit>, quiet: Long): Boolean {
            val until = SystemClock.elapsedRealtime() + KEPT_MS
            if (withTimeoutOrNull(KEPT_MS) { first.await() } == null) return false
            while (true) {
                val left = until - SystemClock.elapsedRealtime()
                if (left <= 0) return true
                val next = LiveWidgets.nextPicture(widgetId)
                if (withTimeoutOrNull(minOf(quiet, left)) { next.await() } == null) {
                    LiveWidgets.stopWaiting(widgetId, next)
                    return true
                }
            }
        }

        /** How long without a new picture counts as drawn. */
        private const val SETTLE_MS = 400L

        /**
         * The same after a tick: the widget first draws again with the data it had, then reads the vault and the
         * calendar again (several hundred ms or more, not measured on the owner's phone) before the ticked picture.
         */
        private const val TICK_SETTLE_MS = 1_500L

        /** How long a tap waits for its kept widget's new picture. */
        private const val KEPT_MS = 5_000L

        /** How long a tap on a widget Glance draws keeps the app in front after its work is done. */
        private const val GLANCE_MS = 1_500L

        /** How long the service stays after the last start; a reload's own work keeps it longer. */
        private const val LINGER_MS = 3_000L
        private const val CHANNEL = "month-widget"
        private const val NOTE_ID = 4203

        internal const val EXTRA_WIDGET = "widget"
        internal const val EXTRA_TAP_DAY = "day"
        internal const val EXTRA_RELOAD = "reload"
        internal const val EXTRA_DELTA = "delta"
        /** The Today widget's page to show. */
        internal const val EXTRA_PAGE = "page"
        /** The secretary widget's question to answer on it; empty shows the buttons again. */
        internal const val EXTRA_ASK = "ask"
        /** The raw line of a task ticked on a widget's ring. */
        internal const val EXTRA_TICK = "tick"

        /**
         * A tap on a kept widget ([LiveWidgets]) that [MonthTapActivity] takes: the phone starts an activity at once,
         * where a broadcast to the app waited, or never came, while the phone had frozen the app. [extras] says what
         * was tapped; [path] keeps each button's PendingIntent its own.
         */
        internal fun tapAction(context: android.content.Context, widgetId: Int, path: String, extras: Intent.() -> Unit) =
            androidx.glance.appwidget.action.actionStartActivity(
                Intent(context, MonthTapActivity::class.java)
                    // A task of its own, so the app's task is not brought up, and no animation for an activity never
                    // seen. A new task every time: otherwise a second tap on the same button, while the first one's
                    // activity is still starting (as when the phone has just woken the app), only brings that task up
                    // and is lost.
                    .addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION or
                            Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS,
                    )
                    .putExtra(EXTRA_WIDGET, widgetId)
                    .apply(extras)
                    .setData(android.net.Uri.parse("omnitask://widget/$widgetId/tap/$path")),
            )

        /** Whether the service is running in the foreground, for the widget log. */
        @Volatile
        var front = false
            private set
    }
}

/**
 * Notes in the widget log when the app was held still while the widget is in use, for a minute after each tap: the
 * whole app (the phone froze it, or the screen went off) or only its main thread, where a tap is taken.
 */
internal object Stalls {
    private const val WATCH_MS = 60_000L
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    private var watching = false

    @Volatile
    private var probing = false

    fun watch(context: android.content.Context) {
        if (watching) return
        watching = true
        val power = context.applicationContext.getSystemService(PowerManager::class.java)
        LiveWidgets.scope.launch {
            try {
                var last = SystemClock.elapsedRealtime()
                while (last - LiveWidgets.lastTapAt < WATCH_MS) {
                    if (!probing) {
                        probing = true
                        val posted = SystemClock.elapsedRealtime()
                        main.post {
                            probing = false
                            val waited = WidgetLog.ms(posted)
                            if (waited > 500) WidgetLog.add("main thread was busy for $waited ms")
                        }
                    }
                    delay(250)
                    val now = SystemClock.elapsedRealtime()
                    if (now - last > 1_500) {
                        WidgetLog.add("the app did not run for ${now - last - 250} ms${if (power?.isInteractive == false) " (screen off)" else ""}")
                    }
                    last = now
                }
            } finally {
                watching = false
            }
        }
    }
}
