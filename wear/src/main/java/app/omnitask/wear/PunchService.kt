package app.omnitask.wear

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import app.omnitask.model.PunchClock
import app.omnitask.model.PunchWatch
import app.omnitask.model.tr
import app.omnitask.time.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.LocalDateTime

/** What keeps the punch reminder's screen from coming up over the watch face ([PunchService.missing]). */
enum class Missing { NOTIFICATIONS, CHANNEL, FULL_SCREEN }

/**
 * Rings the punch clock reminder on the watch: buzzes, with the alarm sound too where [PunchSound] is on, and opens
 * [PunchRingActivity] over the watch face, until a button is tapped here or on the phone, or [PunchWatch.RING_MINUTES] pass.
 */
class PunchService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private var wake: PowerManager.WakeLock? = null
    private var light: PowerManager.WakeLock? = null
    private var lastStart = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        PunchBell.words()
        live = this
        lastStart = startId
        val id = intent?.data?.schemeSpecificPart
        if (id != null) {
            val now = LocalDateTime.now()
            val done = intent.action == ACTION_DONE
            PunchBell.tap(this, if (done) PunchWatch.punched(id, now) else PunchWatch.Tap(id, now, now.plusMinutes(PunchBell.watch(this).snoozeMinutes.toLong())))
            check()
            // Quiet for the button held; whatever still rings buzzes on.
            if (state.value.isNotEmpty()) Buzz.hush(this, false)
            if (done) Buzz.tick(this)
            return START_NOT_STICKY
        }
        val now = LocalDateTime.now()
        val due = PunchBell.watch(this).due(now)
        val fresh = due.filter { d -> state.value.none { it.id == d.id } }
        // On a lit screen Android pops the reminder up instead of opening it. Asked first, as the notification lights it.
        if (due.isNotEmpty()) litUntil = if (getSystemService(PowerManager::class.java).isInteractive) SystemClock.elapsedRealtime() + LIT_MS else 0
        state.value += fresh
        // Every start from the receiver must go foreground, even one with nothing left to ring.
        ServiceCompat.startForeground(this, NOTIFICATION, notification(state.value.firstOrNull()), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        // Marked as rung whatever comes of it, so the alarm set next is a later one.
        PunchBell.update(this) { it.rangAt(due.map { d -> d.id }, now) }
        if (state.value.isEmpty()) end()
        else if (due.isNotEmpty()) ring()
        return START_NOT_STICKY
    }

    private fun ring() {
        quiet()
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "omni:punch").apply { acquire(RING_MS + 60_000L) }
        Buzz.start(this, this, pastScreenOff = true)
        // The wake alarm already sounds the same.
        if (!RingService.ringing.value) PunchSound.start(this)
        handler.postDelayed(::end, RING_MS)
        handler.postDelayed(::lightUp, LIGHT_AFTER_MS)
    }

    /**
     * The full-screen notification did not bring the screen up (owner, 2026-12-24, with the battery saver on): it comes
     * anew, as Android opens the screen only for a new one, and the screen is lit and the reminder opened from here.
     * Where all of that is refused, a new one on the lit screen at least pops up and says why the watch buzzes.
     */
    private fun lightUp() {
        // The wake alarm's screen is not covered.
        if (up(this) || litUntil > 0 || RingService.ringing.value) return
        val item = state.value.firstOrNull() ?: return
        val notes = getSystemService(NotificationManager::class.java)
        notes.notify(AGAIN, notification(item))
        handler.postDelayed({
            // Still dark: the new one had its moment, which a screen lit at once would have taken from it.
            if (up(this)) return@postDelayed
            runCatching {
                @Suppress("DEPRECATION")
                val flags = PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP
                light = getSystemService(PowerManager::class.java).newWakeLock(flags, "omni:punch-screen").apply { acquire(LIGHT_MS) }
            }.onFailure { Log.w(TAG, "could not light the screen", it) }
            runCatching { startActivity(screenIntent()) }.onFailure { Log.w(TAG, "could not open the reminder", it) }
        }, 300)
        handler.postDelayed({ notes.cancel(AGAIN) }, 1_000)
        handler.postDelayed({
            state.value.firstOrNull()?.takeIf { !up(this) }?.let { notes.notify(AGAIN, notification(it)) }
        }, 1_200)
    }

    private fun screenIntent() = Intent(this, PunchRingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** Drops what is over; the ringing ends with the last one. */
    private fun check() {
        val watch = PunchBell.watch(this)
        val now = LocalDateTime.now()
        val before = state.value
        // Each as the phone has it now: with the day off, a round keeps only its shift.
        val left = before.filterNot { watch.over(it.id, now) }.map { old -> watch.plan.items.firstOrNull { it.id == old.id } ?: old }
        state.value = left
        if (left.isEmpty()) end()
        // Posted again only for a change the notification shows, not each time the phone marks a ring.
        else if (left.map { it.id to it.block } != before.map { it.id to it.block }) {
            val notes = getSystemService(NotificationManager::class.java)
            notes.cancel(AGAIN)
            notes.notify(NOTIFICATION, notification(left.first()))
        }
    }

    private fun notification(item: PunchWatch.Item?): Notification {
        ensureChannel(this)
        val b = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            // Gone by itself should the app end mid ring.
            .setTimeoutAfter(RING_MS)
        if (item == null) return b.setContentTitle(tr("ทาบบัตร", "Punch clock")).build()
        val screen = PendingIntent.getActivity(
            this, 4, screenIntent(),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val watch = PunchBell.watch(this)
        val ask = watch.asks(item)
        return b.setContentTitle(PunchClock.title(item.kind, ask))
            .setContentText(item.now?.let { "${it.name} ${it.hours}" } ?: PunchClock.mainLine(item.kind, item.block, LocalDateTime.now()))
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setFullScreenIntent(screen, true)
            .setContentIntent(screen)
            // Held, which only the screen can do.
            .addAction(0, PunchClock.doneLabel(ask), screen)
            .addAction(0, PunchClock.laterLabel(ask, watch.snoozeMinutes), action(ACTION_SNOOZE, item.id))
            .build()
    }

    private fun action(name: String, id: String): PendingIntent =
        PendingIntent.getService(this, 0, intent(this, name, id), PendingIntent.FLAG_IMMUTABLE)

    private fun quiet() {
        handler.removeCallbacksAndMessages(null)
        Buzz.stop(this, this)
        PunchSound.stop()
        wake?.takeIf { it.isHeld }?.release()
        wake = null
        light?.takeIf { it.isHeld }?.release()
        light = null
        // Only the ring's own notification stays.
        getSystemService(NotificationManager::class.java).cancel(AGAIN)
    }

    private fun end() {
        quiet()
        state.value = emptyList()
        // A ring already on its way here keeps the service, which Android would otherwise end the app for.
        if (stopSelfResult(lastStart)) ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() {
        quiet()
        state.value = emptyList()
        live = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_DONE = "app.omnitask.wear.PUNCH_DONE"
        const val ACTION_SNOOZE = "app.omnitask.wear.PUNCH_SNOOZE"
        const val CHANNEL = "punch"
        private const val NOTIFICATION = 2
        private const val AGAIN = 5
        private const val TAG = "PunchService"

        // Time for the full-screen notification to do it alone, and for the owner to read the lit screen.
        private const val LIGHT_AFTER_MS = 800L
        private const val LIT_MS = 10_000L
        private const val LIGHT_MS = 15_000L

        // A little short, so the ring is over, and its screen can open anew, when the phone's next comes ten minutes on.
        private const val RING_MS = PunchWatch.RING_MINUTES * 60_000L - 10_000L

        private val state = MutableStateFlow<List<PunchWatch.Item>>(emptyList())

        /** The reminders ringing now; the ring screen shows the first and closes when there is none. */
        val ringing: StateFlow<List<PunchWatch.Item>> = state

        /** Whether reminder [id] rings here now. */
        fun rings(id: String): Boolean = state.value.any { it.id == id }

        /** Set by [PunchRingActivity] while it is in front. */
        @Volatile
        var inFront = false

        private fun up(context: Context) = inFront && context.getSystemService(PowerManager::class.java).isInteractive

        /**
         * The screen was lit when the ring came, where the reminder pops up over what the owner is looking at: until when
         * that counts (elapsed time), as a later question may be about the next ring. 0 when it was dark.
         */
        @Volatile
        private var litUntil = 0L

        /** Whether reminder [id] rings here now where the owner can see why: its screen up, or popped up on a lit one. */
        fun shows(context: Context, id: String): Boolean = rings(id) && (SystemClock.elapsedRealtime() < litUntil || up(context))

        private fun ensureChannel(context: Context) = context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, tr("ทาบบัตร", "Punch clock"), NotificationManager.IMPORTANCE_HIGH).apply {
                // The service buzzes and sounds itself; the channel stays silent so the two don't double.
                setSound(null, null)
                enableVibration(false)
            },
        )

        /**
         * The first thing that is off: notifications, the reminder's channel (below high), or full screen (Android 14
         * turns that off for an app installed from a file); null when the screen can come up. Without them the watch
         * buzzes and nothing says why (owner, 2026-12-24).
         */
        fun missing(context: Context): Missing? {
            ensureChannel(context)
            val nm = context.getSystemService(NotificationManager::class.java)
            val high = (nm.getNotificationChannel(CHANNEL)?.importance ?: 0) >= NotificationManager.IMPORTANCE_HIGH
            return when {
                !nm.areNotificationsEnabled() -> Missing.NOTIFICATIONS
                !high -> Missing.CHANNEL
                Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent() -> Missing.FULL_SCREEN
                else -> null
            }
        }

        private var live: PunchService? = null

        /** The snooze length changed here: the notification's button says the new one. */
        fun relabel() {
            live?.let { s -> state.value.firstOrNull()?.let { s.getSystemService(NotificationManager::class.java).notify(NOTIFICATION, s.notification(it)) } }
        }

        /** The phone sent something: whatever rings here may be over. */
        fun recheck() {
            Handler(Looper.getMainLooper()).post { live?.check() }
        }

        /** A button for reminder [id]; the id is in the data, so two reminders' buttons stay apart. */
        fun intent(context: Context, action: String, id: String): Intent =
            Intent(context, PunchService::class.java).setAction(action).setData(Uri.fromParts("omnitask", id, null))
    }
}
