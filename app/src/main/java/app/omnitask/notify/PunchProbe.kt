package app.omnitask.notify

import android.app.AlarmManager
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import app.omnitask.R
import app.omnitask.model.Lang
import app.omnitask.model.load
import app.omnitask.model.tr
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/**
 * Finds where a try's alarm stops with the screen locked (owner's pick C, 2026-12-24: record first, change nothing about
 * how the reminder rings). Only "ลองเตือนตอนนี้" starts it ([start]), and it only keeps steps in [PunchLog]:
 * two more alarms after the try's own, one set as an alarm clock and one that starts a service instead of a broadcast;
 * how long the app was held still meanwhile ([Held]); and other wakes that ran long, which a broadcast waits behind.
 * The two come well after the try's own alarm, since either may wake the app and let a waiting one through.
 */
object PunchProbe {
    private const val TAG = "PunchProbe"
    const val EXTRA_AT = "at"
    private const val CLOCK_MS = 30_000L
    private const val SERVICE_MS = 45_000L
    private const val WATCH_MS = 75_000L
    private const val BEAT_MS = 500L

    /** A wake shorter than this holds nothing up. */
    private const val LONG_WAKE_MS = 2_000L

    /** The newest try watched; an older watch ends without a word. */
    private val watch = AtomicLong()

    /** The try being watched, for the wakes that end meanwhile. */
    @Volatile
    private var watched: String? = null

    private class Wake(val label: String, val since: Long)

    private val wakes = ConcurrentHashMap<Long, Wake>()
    private val wakeIds = AtomicLong()

    /** Sets the two alarms and watches the app for try [id], pressed just now. Never throws: the try goes on without it. */
    fun start(context: Context, id: String) {
        val app = context.applicationContext
        watchApp(app, id)
        try {
            val now = System.currentTimeMillis()
            val clock = now + CLOCK_MS
            val service = now + SERVICE_MS
            val am = app.getSystemService(AlarmManager::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            am.setAlarmClock(AlarmManager.AlarmClockInfo(clock, null), PendingIntent.getBroadcast(app, 0, intent(app, PunchProbeReceiver::class.java, id, clock), flags))
            am.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP, service, PendingIntent.getForegroundService(app, 0, intent(app, PunchProbeService::class.java, id, service), flags),
            )
            PunchLog.add(app, id, PunchLog.Step.PROBES_SET, "$clock $service")
        } catch (e: Exception) {
            Log.e(TAG, "the two extra alarms could not be set", e)
            PunchLog.add(app, id, PunchLog.Step.PROBES_SET, "${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun intent(context: Context, to: Class<*>, id: String, at: Long) =
        Intent(context, to).putExtra(Scheduler.EXTRA_ID, id).putExtra(EXTRA_AT, at)

    private fun watchApp(context: Context, id: String) {
        val mine = watch.incrementAndGet()
        watched = id
        thread(name = "punch-probe") {
            val begin = SystemClock.elapsedRealtime()
            val held = Held(begin, SystemClock.uptimeMillis(), System.currentTimeMillis())
            while (SystemClock.elapsedRealtime() - begin < WATCH_MS) {
                Thread.sleep(BEAT_MS)
                held.beat(SystemClock.elapsedRealtime(), SystemClock.uptimeMillis(), System.currentTimeMillis())
                if (watch.get() != mine) return@thread
            }
            wakes.values.forEach { w ->
                val ms = SystemClock.elapsedRealtime() - w.since
                if (ms >= LONG_WAKE_MS) PunchLog.add(context, id, PunchLog.Step.LONG_WAKE, "${w.label}+ $ms")
            }
            PunchLog.add(context, id, PunchLog.Step.HELD, held.note())
            if (watch.get() == mine) watched = null
        }
    }

    /** [AlarmReceiver] began a wake; give the result to [wakeEnded]. */
    fun wakeBegan(label: String): Long = wakeIds.incrementAndGet().also { wakes[it] = Wake(label, SystemClock.elapsedRealtime()) }

    /** The wake is over: kept when it ran long while a try is watched, started before the try or not. */
    fun wakeEnded(context: Context, wake: Long) {
        val w = wakes.remove(wake) ?: return
        val id = watched ?: return
        val ms = SystemClock.elapsedRealtime() - w.since
        if (ms >= LONG_WAKE_MS) PunchLog.add(context, id, PunchLog.Step.LONG_WAKE, "${w.label} $ms")
    }

    /** One of the two extra alarms came. */
    internal fun came(context: Context, intent: Intent?, step: PunchLog.Step) {
        val id = intent?.getStringExtra(Scheduler.EXTRA_ID) ?: return
        PunchLog.add(context, id, step, intent.getLongExtra(EXTRA_AT, 0L).toString())
    }

    /**
     * The longest time the app did not run between two beats: [ms] in all, of which [asleepMs] the whole phone slept
     * (the uptime clock stops then); in the rest the phone ran and held only the app. [at] is when it began.
     */
    class Held(private var elapsed: Long, private var uptime: Long, private var wall: Long) {
        var ms = 0L
            private set
        var asleepMs = 0L
            private set
        var at = 0L
            private set

        fun beat(elapsedNow: Long, uptimeNow: Long, wallNow: Long) {
            val gap = elapsedNow - elapsed
            if (gap >= MIN_MS && gap > ms) {
                ms = gap
                asleepMs = (gap - (uptimeNow - uptime)).coerceAtLeast(0)
                at = wall
            }
            elapsed = elapsedNow
            uptime = uptimeNow
            wall = wallNow
        }

        fun note() = "$ms $asleepMs $at"

        private companion object {
            /** Beats are half a second apart; one a little late is not held. */
            const val MIN_MS = 2_000L
        }
    }
}

/** The extra alarm set as an alarm clock. */
class PunchProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = PunchProbe.came(context, intent, PunchLog.Step.PROBE_CLOCK)
}

/** The extra alarm that starts a service: keeps that it came and ends at once, before its notification would show. */
class PunchProbeService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        PunchProbe.came(this, intent, PunchLog.Step.PROBE_SERVICE)
        Lang.load(this)
        PunchCountdown.ensureChannel(this)
        val note: Notification = NotificationCompat.Builder(this, PunchCountdown.CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(tr("ลองเตือน", "Test"))
            .setSilent(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTE_ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
        else startForeground(NOTE_ID, note)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
        return START_NOT_STICKY
    }

    private companion object {
        const val NOTE_ID = 7_432
    }
}
