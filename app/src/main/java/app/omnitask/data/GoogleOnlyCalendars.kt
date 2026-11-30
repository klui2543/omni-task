package app.omnitask.data

import android.content.Context
import android.provider.CalendarContract
import android.util.Log
import app.omnitask.model.GoogleOnly
import app.omnitask.notify.CalendarEvent
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Calendars Google shows the owner that the phone does not show (lacks or hides), such as the owner's
 * subscribed "Job", which the Google Calendar app shows (it reads Google itself) while Omni never had it ([GoogleOnly]). They are read
 * straight from Google in the same round as [GoogleCalendarCheck.refresh] (the app coming to the front, pull to
 * refresh), with the Drive sign-in's read-only calendar access. What was read is kept in a file, so the widgets and
 * the lock card see it in a process of their own. Read only: nothing is written to any calendar or note.
 */
object GoogleOnlyCalendars {

    private const val TAG = "GoogleOnlyCalendars"
    private const val FILE = "google-only-calendars.json"

    @Volatile private var copy: GoogleOnly.Copy? = null

    /** One write of the kept copy at a time: two rounds at once (pull to refresh while coming to the front) would race. */
    private val writing = Any()

    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).callTimeout(40, TimeUnit.SECONDS).build()
    }

    /** What was last read from Google, from memory or else from the file; nothing while [GoogleReadMode] is off. */
    fun copy(context: Context): GoogleOnly.Copy {
        if (!GoogleReadMode.isOn(context)) return GoogleOnly.Copy.EMPTY
        return copy ?: synchronized(this) { copy ?: load(context).also { copy = it } }
    }

    /** The calendars read from Google, with their ids in the app (below zero). */
    fun calendars(context: Context): List<GoogleOnly.Cal> = copy(context).calendars

    /** Their events, as last read (a window of 45 days back to 400 ahead, as the check reads). */
    fun events(context: Context): List<CalendarEvent> = copy(context).events

    /** The app ids of the calendars read from Google, which Omni's reminders leave out. */
    fun ids(context: Context): Set<Long> = copy(context).calendars.map { it.appId }.toSet()

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE)

    private fun load(context: Context): GoogleOnly.Copy {
        val f = file(context)
        if (!f.exists()) return GoogleOnly.Copy.EMPTY
        val text = runCatching { f.readText() }.getOrElse {
            Log.w(TAG, "could not read the kept copy", it)
            return GoogleOnly.Copy.EMPTY
        }
        return GoogleOnly.decode(text) ?: GoogleOnly.Copy.EMPTY.also { Log.w(TAG, "the kept copy could not be read back (${text.length} chars)") }
    }

    /**
     * Keeps [next] as the copy: in memory, and in the file when [write] (false when nothing changed). The file is
     * written beside the old one under a name of its own, then put in its place, so a cut write never leaves half a
     * file, and one write at a time. False when the file could not be written (the copy in memory is still [next]).
     */
    internal fun keep(context: Context, next: GoogleOnly.Copy, write: Boolean = true): Boolean = synchronized(writing) {
        copy = next
        if (!write) return@synchronized true
        val f = file(context)
        var tmp: File? = null
        removeStale(f)
        runCatching {
            val t = File.createTempFile("$FILE.", ".tmp", f.parentFile).also { tmp = it }
            t.writeText(GoogleOnly.encode(next))
            check(t.renameTo(f)) { "rename failed" }
        }.onFailure {
            Log.w(TAG, "could not keep the copy", it)
            tmp?.let { t -> if (t.exists() && !t.delete()) Log.w(TAG, "could not remove ${t.name}") }
        }.isSuccess
    }

    /** Deletes temp files left by an earlier write that was cut short (same prefix and suffix, beside [f]). */
    private fun removeStale(f: File) {
        val dir = f.parentFile ?: return
        val left = runCatching { dir.listFiles { x -> x.name.startsWith("$FILE.") && x.name.endsWith(".tmp") } }
            .onFailure { Log.w(TAG, "could not list stale temp files", it) }.getOrNull()
        if (left == null) { Log.w(TAG, "could not list stale temp files in ${dir.name}"); return }
        for (x in left) if (!runCatching { x.delete() }.getOrDefault(false)) Log.w(TAG, "could not remove stale ${x.name}")
    }

    /** How a round went: whether anything changed, and a line for the check's status, in Thai and English. */
    class Outcome(val changed: Boolean, val th: String, val en: String)

    /**
     * Asks Google for its calendar list, keeps the calendars Google shows and the phone does not ([GoogleOnly.pick]) and reads their events with [live] (null
     * when Google did not answer for that calendar). Whatever can't be asked keeps what was read before: a list that
     * can't be read keeps the whole copy, a calendar that doesn't answer keeps its own events. Blocks: call it off the
     * main thread.
     */
    internal fun refresh(context: Context, token: String, live: (String) -> List<GoogleOnly.Live>?): Outcome {
        val app = context.applicationContext
        // Switched off (the default): Google is not asked, and the kept copy is left as it is.
        if (!GoogleReadMode.isOn(app)) return Outcome(false, "", "")
        val before = copy(app)
        val kept = before.calendars.size
        val phone = phoneGoogleIds(app)
            ?: return Outcome(false, "อ่านรายชื่อปฏิทินในเครื่องไม่ได้ ปฏิทินจาก Google ตรงใช้สำเนาเดิม $kept ปฏิทิน", "Could not read the phone's calendars, so the $kept calendars read from Google keep their last copy.")
        val listed = list(app, token)
            ?: return Outcome(false, "ถามรายชื่อปฏิทินจาก Google ไม่ได้ ใช้สำเนาเดิม $kept ปฏิทิน", "Could not get the calendar list from Google, so the $kept calendars read from Google keep their last copy.")
        val picked = GoogleOnly.pick(listed, phone)
        val events = ArrayList<CalendarEvent>()
        val failed = ArrayList<String>()
        for (cal in picked) {
            val got = live(cal.googleId)
            if (got == null) {
                failed += cal.name
                events += before.events.filter { it.calendarId == cal.appId }
            } else {
                events += GoogleOnly.events(cal, got)
            }
        }
        val next = GoogleOnly.Copy(picked, events)
        val changed = next != before
        val saved = keep(app, next, write = changed)
        val th = StringBuilder("ปฏิทินที่เครื่องไม่แสดง อ่านจาก Google ตรง ${picked.size} ปฏิทิน ${events.size} นัด")
        val en = StringBuilder("Calendars the phone does not show, read from Google: ${picked.size}, with ${events.size} events.")
        if (failed.isNotEmpty()) {
            th.append(" อ่าน ${failed.joinToString(", ")} ไม่ได้ ใช้สำเนาเดิม")
            en.append(" ${failed.joinToString(", ")} did not answer and keep their last copy.")
        }
        if (!saved) {
            th.append(" แต่เก็บสำเนาลงเครื่องไม่ได้ วิดเจ็ตอาจยังไม่เห็น")
            en.append(" The copy could not be kept on the phone, so widgets may not see it yet.")
        }
        return Outcome(changed, th.toString(), en.toString())
    }

    /**
     * Google's id of every phone calendar from a Google account, switched off in Omni or not, with whether the phone
     * shows it (VISIBLE on, SYNC_EVENTS ignored; one id on two rows counts as shown when either is). Null when the
     * phone's calendar store can't be read: then every Google calendar would look missing.
     */
    private fun phoneGoogleIds(context: Context): Map<String, Boolean>? = runCatching {
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars.OWNER_ACCOUNT, CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.Calendars.VISIBLE),
            null, null, null,
        )?.use { c ->
            val out = HashMap<String, Boolean>()
            while (c.moveToNext()) {
                val owner = c.getString(0)
                if (c.getString(1) != "com.google" || owner.isNullOrBlank()) continue
                val shown = c.getInt(2) == 1
                out[owner] = (out[owner] ?: false) || shown
            }
            out
        }
    }.onFailure { Log.w(TAG, "could not read the phone's calendars", it) }.getOrNull()

    /** Every calendar in Google's list for the signed-in account, page by page; null when Google can't be asked. */
    private fun list(context: Context, token: String): List<GoogleOnly.Listed>? {
        val out = ArrayList<GoogleOnly.Listed>()
        var page: String? = null
        do {
            val url = "https://www.googleapis.com/calendar/v3/users/me/calendarList".toHttpUrl().newBuilder()
                .addQueryParameter("maxResults", "250")
                // As the web app asks (web/src/calendar.ts): calendars whose events can be read, hidden ones left out.
                .addQueryParameter("minAccessRole", GoogleOnly.MIN_ACCESS_ROLE)
                .addQueryParameter("fields", "items(id,summary,summaryOverride,hidden,deleted,selected,accessRole),nextPageToken")
                .apply { page?.let { addQueryParameter("pageToken", it) } }
                .build()
            val body = runCatching {
                client.newCall(Request.Builder().url(url).header("Authorization", "Bearer $token").build()).execute().use { r ->
                    if (r.code == 401) DriveLink.dropToken(context, token)
                    if (!r.isSuccessful) {
                        Log.w(TAG, "calendar list answered ${r.code}")
                        null
                    } else r.body?.string()
                }
            }.onFailure { Log.w(TAG, "calendar list could not be asked", it) }.getOrNull() ?: return null
            val (items, next) = GoogleOnly.parseList(body) ?: return null.also { Log.w(TAG, "calendar list could not be read") }
            out += items
            page = next
        } while (page != null)
        return out
    }
}
