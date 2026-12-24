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
    const val KEEP = 60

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
        /** Handed to the phone to show (whether the phone then shows it is not known here). */
        POSTED,
        /** The full screen opened or was handed a reminder; [Entry.state] says whether the screen was locked then. */
        SCREEN_OPENED,
        /** "ลองเตือนตอนนี้" pressed, before the calendars are read for the try. */
        TRY_PRESSED,
        /** The app opened with the full screen permission or the version changed since last time: [Entry.note] says how. */
        APP_STATE,
        /** A try's two extra alarms are set ([PunchProbe]): [Entry.note] is when each is to come (epoch millis), or the error. */
        PROBES_SET,
        /** The extra alarm set as an alarm clock came: [Entry.note] is when it was set to come. */
        PROBE_CLOCK,
        /** The extra alarm that starts a service came: [Entry.note] is when it was set to come. */
        PROBE_SERVICE,
        /** The app did not run for a while during a try: [Entry.note] is from [PunchProbe.Held]. */
        HELD,
        /** The app was watched to the end of a try. */
        WATCHED,
        /** The app was closed during a try: [Entry.note] is when, when it last ran (epoch millis) and Android's reason number. */
        EXITED,
        /** Another alarm wake ran long during a try: [Entry.note] is when it began, its millis, and what it was (+ when still running). */
        LONG_WAKE,
        /** "วันนี้หยุด" held, and taken back. */
        DAY_OFF,
        DAY_ON,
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

    /**
     * At every app start (owner's pick 3, 2026-12-22, "the full screen permission goes after every update"): keeps a
     * step when the full screen permission or the app version is not what it was at the last start, so the settings'
     * list shows when the permission went. Android 13 and below always say yes, so only the version can show there.
     */
    fun appStarted(context: Context) {
        PunchProbe.keepExit(context)
        runCatching {
            val p = prefs(context)
            val full = if (PunchAlarm.canFullScreen(context)) "y" else "n"
            val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
            val before = p.getString(KEY_SEEN, null)
            val now = "$full $version"
            if (before == now) return
            p.edit().putString(KEY_SEEN, now).apply()
            add(context, "punch-app", Step.APP_STATE, "before=${before ?: "-"} now=$now")
        }.onFailure { Log.e(TAG, "could not keep the app state", it) }
    }

    private const val KEY_SEEN = "seen"

    private fun yn(b: Boolean?) = when (b) { true -> "y"; false -> "n"; null -> "?" }

    /** Keeps one step. Never throws: the recorder must not be able to stop a reminder; a failure goes to the log. */
    @Synchronized
    fun add(context: Context, id: String, step: Step, note: String = "") = try {
        addOrThrow(context, id, step, note)
    } catch (e: Exception) {
        Log.e(TAG, "could not keep $id $step", e)
    }

    private fun addOrThrow(context: Context, id: String, step: Step, note: String) {
        val state = runCatching { phoneState(context) }.getOrElse { "state error: ${it.message}" }
        val e = Entry(LocalDateTime.now(), id, step, state, note)
        Log.i(TAG, "${e.id} ${e.step} ${e.note} [${e.state}]")
        val lines = (prefs(context).getString(KEY, null)?.lines().orEmpty().filter { it.isNotBlank() } + encode(e)).takeLast(KEEP)
        prefs(context).edit().putString(KEY, lines.joinToString("\n")).apply()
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
        val start = entries.indexOfLast { it.step in STARTS }
        if (start < 0) return null
        val id = entries[start].id
        // A try's steps since its press go together (pressed, set, came, shown); a real reminder starts at its FIRED.
        val first = if (!PunchAlarm.isTest(id) && entries[start].step == Step.FIRED) start
        else entries.subList(0, start + 1).indexOfLast { it.step == Step.TRY_PRESSED }.takeIf { it >= 0 }
            ?: entries.subList(0, start + 1).indexOfLast { it.step == Step.TRY_SET && it.id == id }.takeIf { it >= 0 }
            ?: start
        val steps = entries.subList(first, entries.size).filter { it.id == id || it.step == Step.TRY_PRESSED || it.step == Step.TRY_FAILED }
        val has = steps.map { it.step }.toSet()
        val opened = steps.lastOrNull { it.step == Step.SCREEN_OPENED }
        val set = steps.firstOrNull { it.step == Step.TRY_SET }
        val fired = steps.lastOrNull { it.step == Step.FIRED }
        val last = steps.last { it.step !in PROBES }
        fun two(n: Int) = n.toString().padStart(2, '0')
        fun hms(t: LocalDateTime) = "${two(t.hour)}:${two(t.minute)}:${two(t.second)}"
        val outcome = when {
            opened != null && opened.state.contains("locked=y") -> tr("ขึ้นเต็มจอบนหน้าล็อก", "came up full screen on the lock screen")
            opened != null -> tr("เปิดจอเตือนแล้ว", "the reminder screen opened")
            Step.POSTED in has -> tr("ส่งแจ้งเตือนแล้ว จอเต็มไม่ขึ้น", "notification sent, no full screen")
            Step.NO_PERMISSION in has -> tr("ไม่ได้รับอนุญาตแจ้งเตือน", "notifications not allowed")
            Step.SKIPPED_LOGGED in has -> tr("ลงเวลาไปแล้ว ไม่ต้องเตือน", "already logged")
            Step.TRY_FAILED in has -> tr("ตั้งเตือนไม่ได้", "could not be set")
            Step.FIRED in has -> tr("ปลุกมาแล้ว แต่ไม่ได้เด้ง", "came, but did not show")
            Step.TRY_SET in has -> tr("ตั้งแล้ว ตัวปลุกยังไม่มา", "set, the alarm has not come")
            else -> tr("กดแล้ว ยังตั้งเตือนไม่เสร็จ", "pressed, not set yet")
        }
        val test = PunchAlarm.isTest(id) || entries[start].step == Step.TRY_FAILED || entries[start].step == Step.TRY_PRESSED
        val title = tr(if (test) "ลองเตือนล่าสุด" else "เตือนล่าสุด", if (test) "Last try" else "Last reminder") + " ${hms(steps.first().at).take(5)} $outcome"
        val lines = buildList {
            val setFor = set?.note?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
                ?: fired?.note?.toLongOrNull()?.let(::local)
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
            addAll(probeLines(steps, ::hms))
            // When the full screen permission or the version last changed between two app starts ([appStarted]).
            entries.lastOrNull { it.step == Step.APP_STATE }?.let {
                add(tr("สิทธิ์เต็มจอหรือรุ่นเปลี่ยนล่าสุด ", "Permission or version last changed ") + "${hms(it.at).take(5)} ${it.note}")
            }
        }
        val unlockedPosted = Step.POSTED in has && fired?.state?.contains("locked=n") == true
        return Summary(title, lines, bad = opened == null && !unlockedPosted)
    }

    /** Where a try's alarm waited, from what [PunchProbe] kept; nothing for a try without it, or a real reminder. */
    private fun probeLines(steps: List<Entry>, hms: (LocalDateTime) -> String): List<String> = buildList {
        val from = steps.indexOfLast { it.step == Step.PROBES_SET }
        if (from < 0) return@buildList
        val set = steps[from]
        val kept = steps.drop(from + 1)
        val times = set.note.split(' ').map { it.toLongOrNull() }
        val clock = times.getOrNull(0)
        val service = times.getOrNull(1)
        if (clock == null || service == null) {
            add(tr("ตั้งตัวลองเพิ่มไม่ได้: ", "Extra alarms not set: ") + set.note)
        } else {
            fun line(name: String, at: Long, step: Step) {
                // One of an earlier try pressed just before was set for another time.
                val came = kept.lastOrNull { it.step == step && it.note == at.toString() }
                val locked = if (came?.state?.contains("locked=y") == true) tr(" (จอล็อก)", " (locked)") else ""
                add(name + tr(" ตั้ง ", " set for ") + hms(local(at)) + tr(" ถึงจริง ", ", came ") + (came?.let { hms(it.at) } ?: tr("ยังไม่ถึง", "not yet")) + locked)
            }
            line(tr("ลองแบบนาฬิกาปลุก:", "As an alarm clock:"), clock, Step.PROBE_CLOCK)
            line(tr("ลองแบบตัวแยก:", "As a service:"), service, Step.PROBE_SERVICE)
        }
        fun secs(ms: Long) = "${(ms + 500) / 1000}" + tr(" วินาที", " s")
        fun nums(e: Entry) = e.note.split(' ').map { it.toLongOrNull() ?: 0L }
        val over = kept.any { it.step == Step.WATCHED }
        val exit = kept.lastOrNull { it.step == Step.EXITED }
        val held = kept.filter { it.step == Step.HELD }.map(::nums).filter { it.size == 3 }.map { (at, ms, asleep) ->
            hms(local(at)) + tr(" นาน ", " for ") + secs(ms) + tr(" (ทั้งเครื่องหลับ ", " (whole phone asleep ") + secs(asleep) + ")"
        }
        when {
            held.isNotEmpty() -> add(tr("เครื่องพักแอป: ", "App held still: ") + held.joinToString(", "))
            over -> add(tr("เครื่องพักแอป: ไม่พัก", "App held still: no"))
        }
        if (exit != null) add(tr("แอปถูกปิด: ", "App closed: ") + hms(local(nums(exit)[0])) + tr(" หยุดวิ่งตั้งแต่ ", ", last ran ") + hms(local(nums(exit)[1])) + tr(" เหตุหมายเลข ", ", reason number ") + exit.note.substringAfterLast(' '))
        else if (!over) add(tr("กำลังจับอยู่ ยังไม่ครบ", "Still watching"))
        val wakes = kept.filter { it.step == Step.LONG_WAKE }.map { w ->
            val (at, ms) = nums(w)
            val label = w.note.split(' ', limit = 3).last()
            wakeName(label.removeSuffix("+")) + " " + hms(local(at)) + tr(" นาน ", " for ") + secs(ms) + if (label.endsWith("+")) tr(" ยังไม่จบ", " still running") else ""
        }
        if (wakes.isNotEmpty()) add(tr("ตัวปลุกอื่นที่ทำงานนาน: ", "Other alarms that ran long: ") + wakes.joinToString(", "))
        else if (over) add(tr("ตัวปลุกอื่นที่ทำงานนาน: ไม่มี", "Other alarms that ran long: none"))
    }

    private fun wakeName(label: String) = when (label) {
        AlarmKind.RESCAN.name -> tr("ตรวจแผนใหม่", "plan check")
        AlarmKind.PUNCH.name -> tr("เตือนทาบบัตรจริง", "real punch reminder")
        AlarmKind.TASK.name, AlarmKind.EVENT.name -> tr("เตือนงานหรือนัด", "task or event reminder")
        AlarmKind.DIGEST.name, AlarmKind.WEEKLY.name -> tr("สรุปงาน", "summary")
        else -> label
    }

    private fun local(millis: Long): LocalDateTime =
        java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime().let { j ->
            LocalDateTime(j.year, j.monthValue, j.dayOfMonth, j.hour, j.minute, j.second)
        }

    /** Steps of [PunchProbe]: beside a try's story, never its outcome or the phone's state in it. */
    private val PROBES = setOf(Step.PROBES_SET, Step.PROBE_CLOCK, Step.PROBE_SERVICE, Step.HELD, Step.WATCHED, Step.EXITED, Step.LONG_WAKE)

    private val STARTS = setOf(Step.TRY_PRESSED, Step.TRY_SET, Step.TRY_FAILED, Step.FIRED)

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
