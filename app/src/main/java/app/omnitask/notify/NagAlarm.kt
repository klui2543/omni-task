package app.omnitask.notify

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.omnitask.MainActivity
import app.omnitask.NagActivity
import app.omnitask.R
import app.omnitask.data.BehaviorLog
import app.omnitask.data.TaskLine
import app.omnitask.data.VaultRepository
import app.omnitask.model.Behavior
import app.omnitask.model.Bookmarks
import app.omnitask.model.NagDeck
import app.omnitask.model.NagKept
import app.omnitask.model.Task
import app.omnitask.model.tr
import app.omnitask.time.*
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import java.time.ZoneId

/**
 * The reminder of unfinished work ([NagDeck], owner's "Ok" to the mock, 2027-01-02). With the phone locked or dark the
 * deck comes up full screen ([NagActivity]) and the watch shows it too; while the phone is in use it is a banner and the
 * watch stays quiet. Swiped away or left alone it counts as not answered, and the day's next time comes as planned.
 */
object NagAlarm {
    private const val TAG = "NagAlarm"
    const val CHANNEL = "nag"
    /** The planned alarm; each plan sets the next one. */
    const val ID = "nag"
    /** The same one put off a little: a punch reminder was ringing, or the notes could not be read. */
    private const val ID_LATER = "nag-later"
    const val ID_TEST = "nag-test"
    /** Writes the answers given on the screen ([work]); the receiver plans again and redraws the widgets after it. */
    const val ACTION_WORK = "app.omnitask.NAG_WORK"
    private const val NOTE = "nag"
    private const val NOTE_OPEN = "nag-open"
    private const val LATER_MINUTES = 15L
    private const val LATER_MAX_MINUTES = 60L
    const val TEST_SECONDS = 10L
    private const val WORK_MS = 8_000L
    private const val KEEP_DAYS = 2

    fun ensureChannel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, tr("เตือนงานค้าง", "Unfinished work"), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 200, 300)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
    }

    /** Whether it can come up on the screen: the app's notifications on and its channel set to pop up. */
    fun canShow(context: Context): Boolean {
        ensureChannel(context)
        val channel = context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL)
        return NotificationManagerCompat.from(context).areNotificationsEnabled() && channel != null && channel.importance >= NotificationManager.IMPORTANCE_HIGH
    }

    /** Alarm [id] came; [slot] is the time it was planned for. */
    fun ring(context: Context, id: String, slot: String?) {
        val test = id == ID_TEST
        val now = LocalDateTime.now()
        val at = slot?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() } ?: now
        if (!test) {
            if (!NagStore.isOn(context)) return
            var fresh = false
            val kept = NagStore.change(context) { k ->
                val last = k.last?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
                // The same time set twice (a plan made just as it rang) rings once.
                fresh = id == ID_LATER || last == null || at > last
                if (fresh && (last == null || at > last)) k.copy(last = at.toString()) else k
            }
            if (!fresh || kept.answered == now.date.toEpochDays()) return
            // Work comes first: two full screens at once would hide the punch clock's.
            if (punchIsUp(context)) return later(context, now, at)
        }
        val tasks = try {
            Scheduler.readVaultTasks(context)
        } catch (e: Exception) {
            Log.w(TAG, "the notes could not be read, so there is no deck", e)
            if (!test) later(context, now, at)
            return
        }
        // Answers waiting to be written are not asked about again.
        val waiting = NagStore.kept(context).outbox.map { it.card.raw }.toSet()
        val inUse = inUse(context)
        val built = NagDeck.build(
            "${System.currentTimeMillis()}", System.currentTimeMillis(), now.date, tasks.filter { it.raw !in waiting },
            Scheduler.loadVaultLinks(context).filter { it.raw !in waiting }, rings = !inUse, test = test, off = Scheduler.daysOff(context, now),
        )
        val deck = when {
            built.cards.isNotEmpty() -> built
            // A try with nothing unfinished still has to show that the reminder comes.
            test -> built.copy(cards = listOf(NagDeck.Card("c0", NagDeck.Kind.TASK, tr("งานตัวอย่าง", "Sample task"), "", "", late = 1)))
            else -> return
        }
        NagStore.change(context) { it.released().copy(deck = deck) }
        post(context, deck, inUse)
        push(context)
    }

    /** Puts the deck planned for [at] off a little, for an hour at most: later than that could be at work or asleep. */
    private fun later(context: Context, now: LocalDateTime, at: LocalDateTime) {
        val next = now.plusMinutes(LATER_MINUTES)
        if (next > at.plusMinutes(LATER_MAX_MINUTES)) return Unit.also { Log.w(TAG, "the deck of $at could not come up within the hour, it waits for its next time") }
        Scheduler.scheduleOneOff(context, PlannedAlarm(AlarmKind.NAG, next, ID_LATER, text = at.toString()))
    }

    /** A punch reminder rings, or is still on the screen from before the app was closed. */
    private fun punchIsUp(context: Context): Boolean = PunchAlarm.nextRinging(context, "") != null ||
        context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.notification.channelId == PunchAlarm.CHANNEL || it.notification.channelId == PunchAlarm.CHANNEL_STILL }

    /** The screen is on and unlocked. */
    private fun inUse(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java).isInteractive && !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun post(context: Context, deck: NagDeck.Deck, inUse: Boolean) {
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) {
            Log.w(TAG, "notifications are off for the app, so the deck does not come up")
            return
        }
        val card = deck.current ?: return
        val more = deck.more
        val text = NagDeck.lateLine(card) + if (more > 0) tr(" และยังมีอีก $more อย่าง", ", and $more more") else ""
        val screen = screen(context, now = false)
        val b = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(card.title)
            .setContentText(text)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(screen)
            .setAutoCancel(true)
            // Tomorrow it would open nothing.
            .setTimeoutAfter(millisLeftToday())
            // The watch has the deck itself, or is meant to stay quiet.
            .setLocalOnly(true)
            .addAction(0, NagDeck.nowLabel(card), screen(context, now = true))
            .addAction(0, tr("ดูทีละใบ", "One by one"), screen)
        if (!inUse) b.setFullScreenIntent(screen, true)
        // A ring again is a new notification: Android opens the full screen only for one that is added.
        nm.cancel(NOTE.hashCode())
        try {
            nm.notify(NOTE.hashCode(), b.build())
        } catch (e: SecurityException) {
            Log.w(TAG, "notifications are not allowed, so the deck does not come up", e)
        }
    }

    private fun millisLeftToday(): Long =
        LocalDate.now().plusDays(1).atStartOfDay().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() - System.currentTimeMillis()

    private fun screen(context: Context, now: Boolean): PendingIntent = PendingIntent.getActivity(
        context, if (now) 1 else 0, NagActivity.intent(context, now), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** The deck is on the screen or done with: its notification goes. */
    fun clear(context: Context) = NotificationManagerCompat.from(context).cancel(NOTE.hashCode())

    /** Sends the deck as it is now to the watch. One that came up while the phone was in use stays here. */
    fun push(context: Context) {
        val deck = NagStore.kept(context).deck?.takeIf { it.rings } ?: return
        runCatching {
            val request = PutDataMapRequest.create(NagDeck.TO_WATCH).apply { dataMap.putString(NagDeck.KEY, NagDeck.render(deck)) }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(context).putDataItem(request).addOnFailureListener { Log.w(TAG, "the deck did not go to the watch", it) }
        }.onFailure { Log.w(TAG, "this phone cannot send to a watch", it) }
    }

    /** Has the receiver write what was answered, which goes on after the screen is gone. */
    fun writeSoon(context: Context) = context.sendBroadcast(Intent(context, AlarmReceiver::class.java).setAction(ACTION_WORK))

    /** Taps from the watch. */
    fun taps(context: Context, text: String?) {
        val taps = NagDeck.parseTaps(text) ?: return Unit.also { Log.w(TAG, "the watch's answers cannot be read") }
        val before = NagStore.kept(context)
        val after = NagStore.change(context) { it.fromWatch(taps, System.currentTimeMillis()) }
        if (after.deck != before.deck) {
            push(context)
            if (after.deck?.over == true) clear(context)
        }
        // "ทำตอนนี้", "เปิดบนมือถือ" or "เริ่มงานแรก" there: the phone has it ready to open.
        val open = taps.start ?: taps.said.firstOrNull { it.answer == NagDeck.Answer.NOW }?.card
        if (open != null && (after != before || taps.start != null)) taps.cards.firstOrNull { it.id == open }?.let { offer(context, it, taps) }
        // By the receiver, so a punch tap from the watch does not wait behind the notes here.
        if (after != before) writeSoon(context)
    }

    private fun offer(context: Context, card: NagDeck.Card, taps: NagDeck.Taps) {
        val said = taps.said.firstOrNull { it.card == card.id }
        val open = PendingIntent.getActivity(context, 2, openIntent(context, card, said, taps.today), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val b = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(card.title)
            .setContentText(tr("แตะเพื่อเริ่ม", "Tap to start"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setLocalOnly(true)
        try {
            NotificationManagerCompat.from(context).notify(NOTE_OPEN.hashCode(), b.build())
        } catch (e: SecurityException) {
            Log.w(TAG, "notifications are not allowed, so the task picked on the watch is not offered", e)
        }
    }

    /** Opens what [card] is about: its details in the app, as its line reads once [said] is written, or the link. */
    fun openIntent(context: Context, card: NagDeck.Card, said: NagDeck.Said?, today: Int): Intent {
        if (card.kind == NagDeck.Kind.LINK) return Intent(Intent.ACTION_VIEW, Uri.parse(card.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val raw = said?.let { NagDeck.newLine(card, it, LocalDate.fromEpochDays(today)) } ?: card.raw
        return Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(MainActivity.EXTRA_ACTION, MainActivity.ACTION_TASK)
            .putExtra(MainActivity.EXTRA_TASK_KEY, "${card.file}#${card.index}")
            .putExtra(MainActivity.EXTRA_TASK_RAW, raw)
    }

    /**
     * Writes the answers whose time has come into their notes. A line ticked, moved or changed since the card was made is
     * left as it is: that is the newer word on it. Notes that cannot be read or written keep the answer for the next wake,
     * for [KEEP_DAYS]; what was not answered by then is still unfinished and is asked again. Alarms wait for this to end, so
     * after [WORK_MS] the rest goes to a wake of its own. True when a note may have changed.
     */
    @Synchronized
    fun work(context: Context, read: () -> List<Task> = { Scheduler.readVaultTasks(context) }): Boolean {
        val began = System.currentTimeMillis()
        val ready = NagStore.kept(context).ready(began)
        if (ready.isEmpty()) return false
        val repo = VaultRepository(context)
        var tasks: List<Task>? = null
        var failed = false
        var wrote = false
        for (todo in ready) {
            if (System.currentTimeMillis() - began > WORK_MS) {
                // Not after a failure: notes that cannot be reached would be tried without end.
                if (!failed) writeSoon(context)
                break
            }
            val done = try {
                if (todo.card.kind == NagDeck.Kind.LINK) writeLink(context, repo, todo)
                else writeTask(context, repo, todo, tasks ?: read().also { tasks = it })
                wrote = true
                true
            } catch (e: VaultRepository.ConflictException) {
                Log.w(TAG, "the line changed since the card was made, so it stays as it is", e)
                true
            } catch (e: Exception) {
                val old = LocalDate.now().toEpochDays() - todo.made > KEEP_DAYS
                Log.w(TAG, if (old) "an answer could not be written for days, it is let go" else "an answer was not written, it waits for the next wake", e)
                old
            }
            // By its content, as answers may have come in meanwhile.
            if (done) NagStore.change(context) { k -> k.copy(outbox = k.outbox.filterNot { it.deck == todo.deck && it.card.id == todo.card.id }) }
            else failed = true
        }
        NagStore.change(context) { it.copy(failed = failed) }
        return wrote
    }

    private fun writeTask(context: Context, repo: VaultRepository, todo: NagKept.Todo, tasks: List<Task>) {
        val card = todo.card
        val today = LocalDate.fromEpochDays(todo.made)
        val line = NagDeck.newLine(card, todo.said, today) ?: return
        // A note that would not open reads as one with no tasks: not the same as the task being gone.
        check(tasks.any { it.fileUri == card.file }) { "no task was read from ${card.file}" }
        val same = tasks.filter { it.raw == card.raw && it.fileUri == card.file && !it.todayCopy }
        val task = same.firstOrNull { it.lineIndex == card.index } ?: same.firstOrNull() ?: return Unit.also { Log.w(TAG, "the task is no longer there as it was") }
        if (todo.said.answer == NagDeck.Answer.DROP && card.repeats) {
            repo.skipRound(task, today)
            return
        }
        repo.rewriteLineRecorded(task) { line }
        val day = todo.said.day?.let { LocalDate.fromEpochDays(it) } ?: return
        val field = if (task.due == null && task.scheduled != null) TaskLine.DateField.SCHEDULED else TaskLine.DateField.DUE
        // The log only teaches the assistant; the note is written either way.
        runCatching { Behavior.moved(task, field.name, day, LocalDateTime.now(), BehaviorLog.SRC)?.let { BehaviorLog.record(context, it) } }
            .onFailure { Log.w(TAG, "the move was not logged", it) }
    }

    private fun writeLink(context: Context, repo: VaultRepository, todo: NagKept.Todo) {
        val card = todo.card
        val from = Bookmarks.parse(card.raw, card.file, card.index) ?: return
        val to = NagDeck.newLine(card, todo.said, LocalDate.fromEpochDays(todo.made))?.let { Bookmarks.parse(it, card.file, card.index) } ?: return
        val vault = checkNotNull(Scheduler.vault(context)) { "no vault" }
        repo.editPath(vault, card.file) { text ->
            checkNotNull(text) { "${card.file} could not be read" }
            Bookmarks.edit(text, from, to).also { if (it == null) Log.w(TAG, "the link is no longer there as it was") }
        }
    }
}
