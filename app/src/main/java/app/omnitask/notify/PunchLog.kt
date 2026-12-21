package app.omnitask.notify

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import kotlinx.datetime.LocalDateTime
import app.omnitask.time.*

/**
 * What happened to the last punch clock reminders on this phone, for the owner to read in the settings and tell why
 * one did not come up (owner's pick 2026-12-21, "ใส่ตัวบันทึกก่อน แล้วดูผล": the reminder did not show with the screen
 * locked, and "ลองเตือนตอนนี้" showed nothing). Each step of a reminder is one [Entry]: the try pressed, the alarm
 * come, the notification posted or stopped and why, the full screen opened. Kept on this phone only, in its own
 * preferences file (nothing goes to the vault), the last [KEEP] steps.
 */
object PunchLog {

    private const val TAG = "PunchLog"
    private const val PREFS = "omni-punch-log"
    private const val KEY = "entries"
    const val KEEP = 40

    enum class Step {
        /** "ลองเตือนตอนนี้" pressed: the try is set for [Entry.note]. */
        TRY_SET,
        /** The try could not be set: [Entry.note] is the error. */
        TRY_FAILED,
        /** The alarm came: [Entry.note] is how late against when it was set for. */
        FIRED,
        /** Logged meanwhile: nothing shown. */
        SKIPPED_LOGGED,
        /** Notifications not allowed: nothing shown. */
        NO_PERMISSION,
        /** Posted and listed as up. */
        POSTED,
        /** Posted, yet not listed as up: the phone took it away or hid it. */
        NOT_UP,
        /** The full screen opened. */
        SCREEN_OPENED,
    }

    /** One step at [at] of reminder [id], with the phone's state then ([state]) and a [note]. */
    data class Entry(val at: LocalDateTime, val id: String, val step: Step, val state: String, val note: String)

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /**
     * The phone's state that decides whether a reminder comes up: screen locked, screen on, notifications on, the
     * punch channel's importance, full screen allowed, exact alarms allowed. Short words, for the settings to show.
     */
    fun phoneState(context: Context): String {
        val locked = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked
        val screenOn = context.getSystemService(PowerManager::class.java)?.isInteractive
        val notifications = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val importance = context.getSystemService(NotificationManager::class.java).getNotificationChannel(PunchAlarm.CHANNEL)?.importance
        return listOf(
            "locked=${yn(locked)}",
            "screenOn=${yn(screenOn)}",
            "notifications=${yn(notifications)}",
            "channel=${importance ?: "none"}",
            "fullScreen=${yn(PunchAlarm.canFullScreen(context))}",
            "exact=${yn(Scheduler.canScheduleExact(context))}",
        ).joinToString(";")
    }

    private fun yn(b: Boolean?) = when (b) { true -> "y"; false -> "n"; null -> "?" }

    @Synchronized
    fun add(context: Context, id: String, step: Step, note: String = "") {
        val state = runCatching { phoneState(context) }.getOrElse { "state error: ${it.message}" }
        val e = Entry(LocalDateTime.now(), id, step, state, note)
        Log.i(TAG, "${e.id} ${e.step} ${e.note} [${e.state}]")
        val lines = (prefs(context).getString(KEY, null)?.lines().orEmpty().filter { it.isNotBlank() } + encode(e)).takeLast(KEEP)
        prefs(context).edit().putString(KEY, lines.joinToString("\n")).commit()
    }

    /** The steps kept, oldest first; a line that cannot be read is left out. */
    fun entries(context: Context): List<Entry> =
        prefs(context).getString(KEY, null)?.lines().orEmpty().mapNotNull(::decode)

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')

    internal fun encode(e: Entry): String = listOf(e.at.toString(), e.id, e.step.name, e.state, e.note).joinToString("\t") { clean(it) }

    internal fun decode(line: String): Entry? {
        val p = line.split('\t')
        if (p.size < 5) return null
        val at = runCatching { LocalDateTime.parse(p[0]) }.getOrNull() ?: return null
        val step = runCatching { Step.valueOf(p[2]) }.getOrNull() ?: return null
        return Entry(at, p[1], step, p[3], p[4])
    }
}
