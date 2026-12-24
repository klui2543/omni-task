package app.omnitask.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.omnitask.PunchActivity
import app.omnitask.R
import app.omnitask.model.PunchClock
import app.omnitask.model.tr
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import app.omnitask.time.*

/**
 * The punch clock reminder (owner's mock, look ก): a notification that opens [PunchActivity] full screen, on the lock
 * screen too, and vibrates over and over with no sound until "ลงเวลาแล้ว" or "เลื่อน N นาที" is held on the screen,
 * which the notification's buttons open. Swiped away, it comes back ([swiped]), and one left alone rings
 * again a snooze length later ([PunchClock.plan]) as a new notification, so it never goes quiet for good.
 * Besides the notification's own vibration (which follows the ringer), this object vibrates as an alarm, so silent
 * mode does not quiet it; it is the only owner of that vibration ([ring], [quiet], [cancel], [quietOrphans]), the full
 * screen included. It vibrates only while the notification can be on the screen: checked when it shows, when the
 * app's or the channel's notifications are turned off ([AlarmReceiver]), and at every plan, one of which comes about
 * [RECHECK_SECONDS] after each show.
 */
object PunchAlarm {

    private const val TAG = "PunchAlarm"
    const val CHANNEL = "punch"

    /** The same reminder while the watch rings it, or is asked whether it does: it comes up as high, but the phone stays still. */
    internal const val CHANNEL_STILL = "punch-still"
    const val ACTION_DONE = "app.omnitask.PUNCH_DONE"
    const val ACTION_SKIP = "app.omnitask.PUNCH_SKIP"
    const val ACTION_SNOOZE = "app.omnitask.PUNCH_SNOOZE"
    const val ACTION_SWIPED = "app.omnitask.PUNCH_SWIPED"
    const val ACTION_DAY_OFF = "app.omnitask.PUNCH_DAY_OFF"
    const val ACTION_DAY_ON = "app.omnitask.PUNCH_DAY_ON"
    const val EXTRA_DAY = "day"
    const val EXTRA_MINUTES = "minutes"

    /** The buzz, over and over: the notification's and the alarm vibration's ([ring]). */
    val VIBRATION = longArrayOf(0, 800, 400, 800, 400)

    fun ensureChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, tr("ทาบบัตร", "Punch clock"), NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null)
            enableVibration(true)
            vibrationPattern = VIBRATION
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val still = NotificationChannel(CHANNEL_STILL, tr("ทาบบัตร ตอนนาฬิกาสั่นแทน", "Punch clock, watch buzzing"), NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null)
            enableVibration(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(channel, still))
    }

    fun kindOf(id: String): PunchClock.Kind = if (id.startsWith("punch-in-") || id == testId(PunchClock.Kind.IN)) PunchClock.Kind.IN else PunchClock.Kind.OUT

    /**
     * "ลองเตือนตอนนี้" in the settings ([Scheduler.punchTest]): a reminder of the next real round rings this many
     * seconds later, full screen and vibrating as a real one does, under an id of its own ([testId]) and the
     * notification tag [TEST_TAG]. Its buttons close it and write nothing kept ([PunchStore] stays as it is), and no
     * plan takes it for over: only its buttons, its notification going, or notifications turned off quiet it.
     */
    const val TEST_SECONDS = 10L
    const val TEST_TAG = "punch-test"
    fun testId(kind: PunchClock.Kind): String = "punch-test-${kind.name.lowercase()}"
    val TEST_IDS: List<String> = PunchClock.Kind.entries.map(::testId)
    fun isTest(id: String): Boolean = id in TEST_IDS

    /** The notification tag of alarm [id]: [TEST_TAG] for a try, none for a real one. */
    private fun tag(id: String): String? = if (isTest(id)) TEST_TAG else null

    /**
     * Whether alarm [id] of round text [round] counts as logged: [PunchClock.isLogged] when the round reads (a round that
     * grew when a shift synced late is logged by an earlier punch in too), else only its own id in [PunchClock.State.done].
     * A try ([isTest]) is never in the kept state, so only its own id counts.
     */
    fun isLogged(state: PunchClock.State, id: String, round: String?): Boolean {
        if (isTest(id)) return id in state.done
        val block = PunchClock.Block.decode(round) ?: return id in state.done
        return PunchClock.isLogged(block, kindOf(id), state)
    }

    /**
     * Shows the reminder for alarm [id] of round [encoded] ([PunchClock.Block.encode]), unless it was logged meanwhile.
     * It comes up at once and still, then vibrates unless the watch says that it rings it ([PunchToWatch.rings] waits
     * seconds for the watch, and the owner's OPPO holds the app still again about two seconds after an alarm).
     */
    fun show(context: Context, id: String, encoded: String?) {
        // A plan made while the watch is asked sees this alarm as due and not shown yet, and brings it again.
        if (!synchronized(showing) { showing.add(id) }) return
        try {
            // The same alarm set twice by such a plan, just after the first came up.
            val state = PunchStore.state(context)
            val shown = state.shown[id]
            val since = state.snoozed[id]
            if (!isTest(id) && shown != null && shown > LocalDateTime.now().minusSeconds(50) && (since == null || shown >= since)) return
            showNow(context, id, encoded)
        } finally {
            synchronized(showing) { showing.remove(id) }
        }
        // Tapped on the watch just as it came up here.
        if (snoozedAhead(context, id) || !isTest(id) && isLogged(PunchStore.state(context), id, encoded)) cancel(context, id)
    }

    /** The alarms being shown now. */
    private val showing = HashSet<String>()

    /** Snoozed to a later time; one that is due may be a moment early. */
    private fun snoozedAhead(context: Context, id: String): Boolean =
        !isTest(id) && PunchStore.state(context).snoozed[id]?.let { it > LocalDateTime.now().plusSeconds(5) } == true

    private fun showNow(context: Context, id: String, encoded: String?) {
        val test = isTest(id)
        // Up at once and still, and the watch is asked after. With the still channel turned down it cannot come up there,
        // so the phone vibrates; with the vibrating one turned down it comes up only for a watch that rings it.
        val still = channelHigh(context, CHANNEL_STILL) && (channelHigh(context, CHANNEL) || PunchToWatch.rings(context, id))
        // "เลื่อน" tapped on the watch before it came here.
        if (snoozedAhead(context, id)) return quiet(id)
        if (!test && isLogged(PunchStore.state(context), id, encoded)) {
            PunchLog.add(context, id, PunchLog.Step.SKIPPED_LOGGED)
            return quiet(id)
        }
        val block = PunchClock.Block.decode(encoded)
        if (block == null) Log.w(TAG, "punch alarm $id came without its round; showing the title only")
        val now = LocalDateTime.now()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            // The notification settings list this permission as missing. The try counts as shown, so the plan tries
            // again a snooze length later instead of waking the phone over and over.
            Log.w(TAG, "punch alarm $id not shown: notifications are not allowed")
            PunchLog.add(context, id, PunchLog.Step.NO_PERMISSION)
            quiet(id)
            if (!test) PunchStore.update(context) { it.showedAt(id, now) }
            return
        }
        val nm = NotificationManagerCompat.from(context)
        // A ring again is a new notification, not an update of the one up: Android opens the full screen only for a
        // notification that is added.
        nm.cancel(tag(id), id.hashCode())
        nm.notify(tag(id), id.hashCode(), notification(context, id, encoded, still))
        PunchLog.add(context, id, PunchLog.Step.POSTED)
        // No vibration nobody can stop: with the app's notifications off, or this channel turned down from heads-up and
        // full screen, it cannot come up on the screen.
        if (canShow(context)) {
            ring(context, id, encoded, still)
            // A notification gone within [POSTING_MS] is taken for gone only at a plan; this one-off rescan is one.
            Scheduler.scheduleOneOff(context, PlannedAlarm(AlarmKind.RESCAN, now.plusSeconds(RECHECK_SECONDS), "punch-recheck"))
        } else {
            Log.w(TAG, "punch alarm $id: notifications or the punch channel are turned off or down, so it cannot come up; not vibrating")
            quiet(id)
        }
        if (!test) PunchStore.update(context) { it.showedAt(id, now) }
        if (still && canShow(context) && !PunchToWatch.rings(context, id)) buzzInstead(context, id) { nm.notify(tag(id), id.hashCode(), notification(context, id, encoded, still = false)) }
    }

    /** The reminder for alarm [id] of round [encoded], on the still channel or the vibrating one. */
    private fun notification(context: Context, id: String, encoded: String?, still: Boolean): Notification {
        val block = PunchClock.Block.decode(encoded)
        val kind = kindOf(id)
        val screen = PendingIntent.getActivity(
            context, id.hashCode(), PunchActivity.intent(context, id, encoded),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // "ลงเวลาแล้ว" and "เลื่อน" are held ([PunchClock.HOLD_MS]), which only the screen can do, so the notification's
        // open it (owner, 2026-12-24, "กดค้างทุกทาง"). One that came without its round has no screen and is ended from here.
        val done = if (block != null) screen else action(context, ACTION_DONE, id)
        val snooze = if (block != null) screen else action(context, ACTION_SNOOZE, id)
        val swiped = PendingIntent.getBroadcast(
            context, 0, intent(context, ACTION_SWIPED, id).putExtra(Scheduler.EXTRA_TEXT, encoded),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val ask = id in PunchStore.state(context).claimed
        return NotificationCompat.Builder(context, if (still) CHANNEL_STILL else CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(PunchClock.title(kind, ask))
            .setContentText(block?.let { PunchClock.mainLine(kind, it, LocalDateTime.now()) }.orEmpty())
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setFullScreenIntent(screen, true)
            .setContentIntent(screen)
            .setOngoing(true)
            .setAutoCancel(false)
            .setDeleteIntent(swiped)
            .addAction(0, PunchClock.doneLabel(ask), done)
            .addAction(0, PunchClock.laterLabel(ask, PunchStore.snoozeMinutes(context)), snooze)
            .apply { if (isTest(id)) setSubText(tr("ลองเตือน", "Test")) }
            .build()
            // Vibrates again and again until the notification is cancelled.
            .apply { if (!still) flags = flags or Notification.FLAG_INSISTENT }
    }

    /**
     * The reminder was swiped away, which is no hold: it comes back at once and buzzes on (owner, 2026-12-24). One logged
     * or snoozed stays away.
     */
    fun swiped(context: Context, id: String, encoded: String?) {
        if (!canShow(context) || snoozedAhead(context, id) || !isTest(id) && isLogged(PunchStore.state(context), id, encoded)) return
        // In one piece, so a hold or a tap on the watch meanwhile takes down what comes up here.
        val back = synchronized(this) {
            val still = ringing[id]?.still ?: return@synchronized false
            NotificationManagerCompat.from(context).notify(tag(id), id.hashCode(), notification(context, id, encoded, still))
            ring(context, id, encoded)
            true
        }
        // Not ringing: a hold not kept yet, a round no longer planned, or Android closed the app since. The plan this wake
        // ends with rings it again if it is still due.
        if (!back && !isTest(id)) {
            // Snoozed on the watch this moment: that holds.
            PunchStore.update(context) { s -> if (s.snoozed[id]?.let { it > LocalDateTime.now() } == true) s else s.anew(id) }
        }
    }

    /**
     * The watch does not ring alarm [id]: this phone vibrates for it, unless it was tapped or quieted while the watch was
     * asked. [vibrating] puts the notification on the vibrating channel (an update: the full screen up stays), whose
     * vibration goes on without the app. While a button is held nothing starts; letting go too soon does ([hold]).
     */
    @Synchronized
    private fun buzzInstead(context: Context, id: String, vibrating: () -> Unit) {
        val r = ringing[id] ?: return
        ringing[id] = Ringing(r.since, r.round, still = false)
        // Swiped away while the watch was asked ([swiped] waits for this wake to end); one just posted may not be listed yet.
        val up = context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.tag == tag(id) && it.id == id.hashCode() }
        if (held || !up && r.since < SystemClock.elapsedRealtime() - LISTED_MS) return
        vibrating()
        buzz(context)
    }

    private const val LISTED_MS = 1_500L

    /** Whether this phone does the vibrating for alarm [id], for its test. */
    @Synchronized
    internal fun buzzes(id: String): Boolean = ringing[id]?.still == false

    /**
     * Whether the reminder can come up on the screen: the app's notifications on and the punch channel at high importance
     * (heads-up and full screen). Android tells nothing when this changes but the block broadcasts ([AlarmReceiver]), so
     * every plan checks it too ([quietOrphans]).
     */
    fun canShow(context: Context): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled() && channelHigh(context, CHANNEL)

    private fun channelHigh(context: Context, id: String): Boolean {
        val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(id)
        return channel != null && channel.importance >= NotificationManager.IMPORTANCE_HIGH
    }

    /** Android 14 lets the owner turn off full-screen reminders per app; before that, every app may show them. */
    fun canFullScreen(context: Context): Boolean =
        Build.VERSION.SDK_INT < 34 || context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    /** Why a try ([TEST_SECONDS]) would not come up full screen and vibrating, the first that holds; null when nothing stops it. */
    enum class TryBlock { NOTIFICATIONS_OFF, CHANNEL_LOW, NO_FULL_SCREEN, NO_EXACT }

    fun tryBlock(context: Context): TryBlock? = when {
        !NotificationManagerCompat.from(context).areNotificationsEnabled() -> TryBlock.NOTIFICATIONS_OFF
        !canShow(context) -> TryBlock.CHANNEL_LOW
        !canFullScreen(context) -> TryBlock.NO_FULL_SCREEN
        !Scheduler.canScheduleExact(context) -> TryBlock.NO_EXACT
        else -> null
    }

    /**
     * "ลงเวลาแล้ว": the round's alarm is over; a punch in well before work is asked about again nearer the start
     * ([PunchClock.State.punched]). A try only closes.
     */
    fun done(context: Context, id: String) = change(context, id) { it.punched(id, LocalDateTime.now()) }

    /** "ข้ามรอบนี้": over for good, and not asked about. */
    fun skip(context: Context, id: String) = change(context, id) { it.logged(id) }

    /** "ลงเวลาแล้ว" on the watch, which asks about it again at [until]. */
    fun claim(context: Context, id: String, until: LocalDateTime) = change(context, id) { it.claim(id, until) }

    private fun change(context: Context, id: String, change: (PunchClock.State) -> PunchClock.State) {
        if (!isTest(id)) PunchStore.update(context, change)
        cancel(context, id)
        tellWatch(context, id)
    }

    /** "เลื่อน N นาที": quiet now, rings again in [minutes]. A try only closes. */
    fun snooze(context: Context, id: String, minutes: Int) {
        val m = PunchClock.minutes(minutes, PunchStore.snoozeMinutes(context))
        snoozeUntil(context, id, LocalDateTime.now().plusMinutes(m.toLong()))
    }

    fun snoozeUntil(context: Context, id: String, until: LocalDateTime) = change(context, id) { it.snooze(id, until) }

    /**
     * "วันนี้หยุด" ([isOff]) or its undo, for [day] of the job, on reminder [id]. Off: this reminder is quiet, and the
     * next plan leaves the job out of that day; a shift in the same round keeps its alarm. Undo: the reminder rings
     * again as soon as it is due.
     */
    fun dayOff(context: Context, id: String, day: LocalDate, isOff: Boolean, at: LocalDateTime = LocalDateTime.now()) {
        if (isTest(id)) return change(context, id) { it }
        if (isOff) change(context, id) { it.dayOff(day, true, at, id) }
        else {
            PunchStore.update(context) { it.dayOff(day, false, at, id).anew(id) }
            PunchToWatch.push(context)
        }
        PunchLog.add(context, id, if (isOff) PunchLog.Step.DAY_OFF else PunchLog.Step.DAY_ON)
    }

    /** What ended here ends on the watch too. */
    private fun tellWatch(context: Context, id: String) = if (isTest(id)) PunchToWatch.tryOver(context) else PunchToWatch.push(context)

    /** Ids whose reminder was just logged or snoozed, so a [PunchActivity] showing one of them closes too. */
    val closed = MutableSharedFlow<String>(extraBufferCapacity = 8)

    /** Takes the notification down, which stops its vibration, stops the alarm vibration for it, and closes the full screen showing it. */
    fun cancel(context: Context, id: String) {
        letGo()
        // First, so a vibration about to start ([buzzInstead]) cannot put the notification back up after it is taken down.
        quiet(id)
        NotificationManagerCompat.from(context).cancel(tag(id), id.hashCode())
        closed.tryEmit(id)
    }

    /**
     * An alarm that rings: since when (elapsed realtime), its round ([PunchClock.Block.encode]), and whether this phone is
     * [still] because the watch does the buzzing, or is being asked whether it does.
     */
    private class Ringing(val since: Long, val round: String?, val still: Boolean)

    /** The alarms whose vibration is on, and the vibrator doing it; only [ring] and [quiet] change them. */
    private val ringing = LinkedHashMap<String, Ringing>()
    private var vibrator: Vibrator? = null

    /** A notification just posted may not be listed as active yet, so one rung this recently is not taken for gone. */
    private const val POSTING_MS = 10_000L

    /** When the one-off rescan after [show] comes, past [POSTING_MS], so a notification gone at once is caught. */
    private const val RECHECK_SECONDS = 15L

    /**
     * Vibrates for alarm [id] as an alarm, over and over, from the app (so the heads-up and silent mode vibrate too)
     * until [cancel]. Starts it afresh each time: the screen going off stops an app's vibration, so the full screen
     * calls this again when it comes back ([PunchActivity]). [still]: the watch buzzes instead, so this phone does not,
     * unless another alarm here does; left out, it stays as it was.
     */
    @Synchronized
    fun ring(context: Context, id: String, round: String?, still: Boolean? = null) {
        ringing[id] = Ringing(SystemClock.elapsedRealtime(), round ?: ringing[id]?.round, still ?: (ringing[id]?.still == true))
        held = false
        buzz(context)
    }

    /** Buzzes afresh while an alarm here rings that the watch does not buzz for. */
    @Synchronized
    fun buzz(context: Context) {
        hush()
        if (ringing.values.all { it.still }) return
        val v = systemVibrator(context.applicationContext)
        if (v == null || !v.hasVibrator()) {
            Log.w(TAG, "punch alarm: this phone has no vibrator to use")
            return
        }
        val effect = VibrationEffect.createWaveform(VIBRATION, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            vibrateAsAlarm(v, effect)
        }
        vibrator = v
    }

    /** A button is held now; over as well when the hold counts or the screen comes back ([cancel], [ring]). */
    private var held = false

    @Synchronized
    private fun letGo() {
        held = false
    }

    /** Quiet while a button is held ([down]); [buzz] goes on when it is let go too soon. */
    @Synchronized
    fun hold(context: Context, down: Boolean) {
        held = down
        if (down) hush() else buzz(context)
    }

    @Synchronized
    private fun hush() {
        vibrator?.cancel()
        vibrator = null
    }

    /** One short buzz: the hold counted. */
    fun tick(context: Context) {
        systemVibrator(context.applicationContext)?.vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    /** Alarm [id] was logged, snoozed or cannot be seen: the vibration stops once no other alarm is ringing. */
    @Synchronized
    fun quiet(id: String) {
        ringing -= id
        if (ringing.values.any { !it.still }) return
        hush()
    }

    /**
     * At every plan: quiets each ringing alarm that is not in [keep] (the plan's alarms; empty with the switch off; null
     * when the plan could not see every round, so none is taken for over by it), was logged, is snoozed to a later time,
     * or whose notification is no longer up, so no vibration is left that nothing on the screen can stop. A try
     * ([isTest]) only once its notification is gone. All of them when the reminder cannot come up any more ([canShow]).
     */
    @Synchronized
    fun quietOrphans(context: Context, keep: Set<String>?) = sweep(context) { keep == null || it in keep }

    /** Nothing can come up (notifications off, or the punch channel turned off or below high): every alarm goes quiet at once. */
    @Synchronized
    fun quietAll() {
        ringing.keys.toList().forEach { id ->
            Log.w(TAG, "punch alarm $id: quieted, notifications or the punch channel are off or below high")
            quiet(id)
        }
    }

    /**
     * Another alarm than [except] still ringing, with its round, for the full screen to show next instead of closing;
     * null when none is. One whose round cannot be read is passed over (its notification still has its buttons).
     * Orphans are quieted first, as in [quietOrphans].
     */
    @Synchronized
    fun nextRinging(context: Context, except: String): Pair<String, PunchClock.Block>? {
        sweep(context) { true }
        return ringing.entries.firstNotNullOfOrNull { (id, r) ->
            if (id == except) null else PunchClock.Block.decode(r.round)?.let { id to it }
        }
    }

    private fun sweep(context: Context, live: (String) -> Boolean) {
        if (ringing.isEmpty()) return
        if (!canShow(context)) return quietAll()
        val state = PunchStore.state(context)
        val now = LocalDateTime.now()
        val up = context.getSystemService(NotificationManager::class.java).activeNotifications
            .filter { it.notification.channelId == CHANNEL || it.notification.channelId == CHANNEL_STILL }.map { it.tag to it.id }.toSet()
        val posting = SystemClock.elapsedRealtime() - POSTING_MS
        ringing.filter { (id, r) ->
            val gone = (tag(id) to id.hashCode()) !in up && r.since < posting
            // A try is in no plan and in no kept state: only its notification going ends it here.
            if (isTest(id)) return@filter gone
            val snoozedAhead = state.snoozed[id]?.let { it > now } == true
            !live(id) || isLogged(state, id, r.round) || snoozedAhead || gone
        }.keys.forEach { id ->
            Log.w(TAG, "punch alarm $id: quieted, it is over or its notification is gone")
            quiet(id)
        }
    }

    @Suppress("DEPRECATION")
    private fun vibrateAsAlarm(v: Vibrator, effect: VibrationEffect) {
        v.vibrate(effect, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
    }

    @Suppress("DEPRECATION")
    private fun systemVibrator(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else context.getSystemService(Vibrator::class.java)

    /** Tells [AlarmReceiver] to log or snooze alarm [id]; [minutes] 0 means the snooze picked last. */
    fun intent(context: Context, action: String, id: String, minutes: Int = 0): Intent =
        Intent(context, AlarmReceiver::class.java).apply {
            this.action = action
            data = Uri.fromParts("omnitask", id, null)
            putExtra(Scheduler.EXTRA_ID, id)
            putExtra(EXTRA_MINUTES, minutes)
        }

    private fun action(context: Context, action: String, id: String): PendingIntent =
        PendingIntent.getBroadcast(context, 0, intent(context, action, id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
}
