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
 * Calendars Google has that the phone's calendar store lacks entirely, such as the owner's subscribed "Job", which the
 * Google Calendar app shows (it reads Google itself) while the phone never synced it ([GoogleOnly]). They are read
 * straight from Google in the same round as [GoogleCalendarCheck.refresh] (the app coming to the front, pull to
 * refresh), with the Drive sign-in's read-only calendar access. What was read is kept in a file, so the widgets and
 * the lock card see it in a process of their own. Read only: nothing is written to any calendar or note.
 */
object GoogleOnlyCalendars {

    private const val TAG = "GoogleOnlyCalendars"
    private const val FILE = "google-only-calendars.json"

    @Volatile private var copy: GoogleOnly.Copy? = null

    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).callTimeout(40, TimeUnit.SECONDS).build()
    }

    /** What was last read from Google, from memory or else from the file. */
    fun copy(context: Context): GoogleOnly.Copy = copy ?: synchronized(this) { copy ?: load(context).also { copy = it } }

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

    /** Writes the copy beside the old one, then puts it in its place, so a cut write never leaves half a file. */
    private fun save(context: Context, next: GoogleOnly.Copy): Boolean {
        val f = file(context)
        val tmp = File(f.parentFile, "$FILE.tmp")
        return runCatching {
            tmp.writeText(GoogleOnly.encode(next))
            check(tmp.renameTo(f)) { "rename failed" }
        }.onFailure { Log.w(TAG, "could not keep the copy", it) }.isSuccess
    }

    /** How a round went: whether anything changed, and a line for the check's status, in Thai and English. */
    class Outcome(val changed: Boolean, val th: String, val en: String)

    /**
     * Asks Google for its calendar list, keeps the calendars the phone lacks and reads their events with [live] (null
     * when Google did not answer for that calendar). Whatever can't be asked keeps what was read before: a list that
     * can't be read keeps the whole copy, a calendar that doesn't answer keeps its own events. Blocks: call it off the
     * main thread.
     */
    internal fun refresh(context: Context, token: String, live: (String) -> List<GoogleOnly.Live>?): Outcome {
        val app = context.applicationContext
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
        val saved = !changed || save(app, next)
        copy = next
        val th = StringBuilder("ปฏิทินที่เครื่องไม่มี อ่านจาก Google ตรง ${picked.size} ปฏิทิน ${events.size} นัด")
        val en = StringBuilder("Calendars the phone lacks, read from Google: ${picked.size}, with ${events.size} events.")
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
     * Google's id of every phone calendar from a Google account, shown on the phone or not, switched off in Omni or
     * not. Null when the phone's calendar store can't be read: then every Google calendar would look missing.
     */
    private fun phoneGoogleIds(context: Context): Set<String>? = runCatching {
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars.OWNER_ACCOUNT, CalendarContract.Calendars.ACCOUNT_TYPE),
            null, null, null,
        )?.use { c ->
            val out = HashSet<String>()
            while (c.moveToNext()) {
                val owner = c.getString(0)
                if (c.getString(1) == "com.google" && !owner.isNullOrBlank()) out += owner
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
                .addQueryParameter("showHidden", "true")
                .addQueryParameter("fields", "items(id,summary,summaryOverride,hidden,deleted),nextPageToken")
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
