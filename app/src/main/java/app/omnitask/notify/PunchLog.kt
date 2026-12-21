package app.omnitask.notify

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import kotlinx.datetime.LocalDateTime
import app.omnitask.model.tr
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
        /** The alarm came: [Entry.note] is when it was set to come, in epoch millis (empty when unknown). */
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

    /**
     * The last reminder's story for the settings (owner's pick ข, 2026-12-21): a [title] with the outcome and a line per
     * fact, from the steps of the last reminder tried or rung (everything after its [Step.TRY_SET] or [Step.FIRED]).
     * [bad] when it did not come up full screen. Null when nothing is kept yet.
     */
    data class Summary(val title: String, val lines: List<String>, val bad: Boolean)

    fun summary(entries: List<Entry>): Summary? {
        val start = entries.indexOfLast { it.step == Step.TRY_SET || it.step == Step.FIRED || it.step == Step.TRY_FAILED }
        if (start < 0) return null
        // A try's own steps follow its TRY_SET: take its FIRED and what came after as the same reminder.
        val first = entries[start].let { e ->
            if (e.step == Step.FIRED) entries.subList(0, start).indexOfLast { it.step == Step.TRY_SET && it.id == e.id }
                .takeIf { it >= 0 && entries.subList(it + 1, start).none { x -> x.step == Step.FIRED || x.step == Step.TRY_SET } } ?: start
            else start
        }
        val steps = entries.subList(first, entries.size).filter { it.id == entries[start].id || it.step == Step.SCREEN_OPENED }
        val has = steps.map { it.step }.toSet()
        val set = steps.firstOrNull { it.step == Step.TRY_SET }
        val fired = steps.lastOrNull { it.step == Step.FIRED }
        val last = steps.last()
        fun hms(t: LocalDateTime) = t.time.toString().take(8)
        val outcome = when {
            Step.SCREEN_OPENED in has -> tr("ขึ้นเต็มจอ", "came up full screen")
            Step.POSTED in has -> tr("เด้งแล้ว แต่ไม่เต็มจอ", "showed, not full screen")
            Step.NOT_UP in has -> tr("ระบบเอาแจ้งเตือนออก", "the phone took it away")
            Step.NO_PERMISSION in has -> tr("ไม่ได้รับอนุญาตแจ้งเตือน", "notifications not allowed")
            Step.SKIPPED_LOGGED in has -> tr("ลงเวลาไปแล้ว ไม่ต้องเตือน", "already logged")
            Step.TRY_FAILED in has -> tr("ตั้งเตือนไม่ได้", "could not be set")
            Step.FIRED in has -> tr("ปลุกมาแล้ว แต่ไม่ได้เด้ง", "came, but did not show")
            else -> tr("ตั้งแล้ว ตัวปลุกยังไม่มา", "set, the alarm has not come")
        }
        val test = PunchAlarm.isTest(entries[start].id) || entries[start].step == Step.TRY_FAILED
        val title = tr(if (test) "ลองเตือนล่าสุด" else "เตือนล่าสุด", if (test) "Last try" else "Last reminder") + " ${hms(steps.first().at).take(5)} $outcome"
        val lines = buildList {
            val setFor = set?.note?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
                ?: fired?.note?.toLongOrNull()?.let {
                    java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime().let { j ->
                        LocalDateTime(j.year, j.monthValue, j.dayOfMonth, j.hour, j.minute, j.second)
                    }
                }
            add(tr("เวลาตั้ง ", "Set for ") + (setFor?.let(::hms) ?: "-") + tr(" ถึงจริง ", ", came ") + (fired?.let { hms(it.at) } ?: tr("ยังไม่ถึง", "not yet")))
            steps.firstOrNull { it.step == Step.TRY_FAILED }?.let { add(tr("ข้อผิดพลาด: ", "Error: ") + it.note) }
            val state = (fired ?: last).state.split(';').mapNotNull { kv -> kv.split('=').takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
            fun yn(k: String) = when (state[k]) { "y" -> tr("ใช่", "yes"); "n" -> tr("ไม่", "no"); else -> "?" }
            fun onOff(k: String) = when (state[k]) { "y" -> tr("เปิด", "on"); "n" -> tr("ปิด", "off"); else -> "?" }
            add(tr("จอล็อกอยู่: ", "Screen locked: ") + yn("locked"))
            add(tr("แจ้งเตือนของแอป: ", "App notifications: ") + onOff("notifications"))
            add(tr("สิทธิ์เต็มจอ: ", "Full screen allowed: ") + onOff("fullScreen"))
            add(tr("ช่องแจ้งเตือน: ", "Channel: ") + when (state["channel"]?.toIntOrNull()) {
                null -> tr("ยังไม่มี", "none")
                in 4..5 -> tr("สูง", "high")
                3 -> tr("ปกติ (ไม่เด้ง)", "default (no pop-up)")
                0 -> tr("ปิด", "off")
                else -> tr("ต่ำ", "low")
            })
            add(tr("เตือนตรงเวลา: ", "Exact alarms: ") + onOff("exact"))
        }
        return Summary(title, lines, bad = Step.SCREEN_OPENED !in has)
    }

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
