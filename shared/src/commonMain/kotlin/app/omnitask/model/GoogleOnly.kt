package app.omnitask.model

import app.omnitask.notify.CalendarEvent
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Calendars Google shows the owner that the phone does not show, such as one the owner subscribed to ("Job"), ticked
 * in the Google Calendar app (which reads Google itself) but missing from Omni. The app asks Google for its calendar
 * list, keeps the ones Google shows (as the web app reads them) that no phone calendar shows, and reads their events
 * straight from Google, read only (owner, 2026-11-30: "Read directly"). Here: which calendars count, their ids in the
 * app, which of their events show, which never ring Omni's reminders, and the copy kept on the phone so widgets see
 * them too.
 */
object GoogleOnly {

    /**
     * One calendar in Google's calendar list for the signed-in account. [selected] is Google's "selected" (ticked in
     * Google Calendar), true when Google leaves it out, as the web app reads it; [accessRole] Google's access role,
     * null when Google leaves it out.
     */
    data class Listed(
        val id: String, val name: String, val hidden: Boolean = false, val deleted: Boolean = false,
        val selected: Boolean = true, val accessRole: String? = null,
    )

    /** The least access asked for in Google's calendar list (its minAccessRole), as the web app asks (web/src/calendar.ts). */
    const val MIN_ACCESS_ROLE = "reader"

    /** Google's access roles that can read a calendar's events: [MIN_ACCESS_ROLE] and up (not "freeBusyReader"). */
    private val READS = setOf("reader", "writer", "owner")

    /**
     * Whether Google shows [c] to the owner, as the web app reads its list (selected not false, at least reader):
     * ticked in Google Calendar, not hidden or deleted, and its events readable.
     */
    fun shownInGoogle(c: Listed): Boolean =
        c.selected && !c.hidden && !c.deleted && c.id.isNotBlank() && (c.accessRole == null || c.accessRole in READS)

    /**
     * One calendar read from Google: [appId] its id in the app (below zero), [googleId] Google's id, [name] its name.
     * [writable]: Google lets the owner write in it, so it is not one shared to see only; false when Google did not say.
     */
    data class Cal(val appId: Long, val googleId: String, val name: String, val writable: Boolean = false)

    /** Google's access roles that can write events. */
    private val WRITES = setOf("writer", "owner")

    /** What was last read from Google: the calendars and their events. */
    data class Copy(val calendars: List<Cal>, val events: List<CalendarEvent>) {
        companion object {
            val EMPTY = Copy(emptyList(), emptyList())
        }
    }

    /**
     * One event as Google lists it, with its times already read in the phone's zone: null when they could not be
     * read. [plain] is Google's eventType "default" (not a birthday, focus time, out of office or working place).
     */
    data class Live(val id: String, val title: String, val begin: LocalDateTime?, val end: LocalDateTime?, val allDay: Boolean, val plain: Boolean)

    /**
     * Every app id here is at or below this: under every phone row's id (zero and up) and under the ids of the
     * events still to sync (minus one down to minus 2^31, see GoogleCalendarCheck), so none can meet them.
     */
    const val TOP: Long = -(1L shl 32)

    /** A 64-bit FNV-1a hash of [text], the same on the phone and in the browser. */
    private fun hash(text: String): Long {
        var h = -3750763034362895579L
        for (c in text) {
            h = h xor c.code.toLong()
            h *= 1099511628211L
        }
        return h
    }

    /** Whether [calendarId] is the app's id of a calendar read from Google ([appId]), not a phone calendar's id. */
    fun isAppCalendar(calendarId: Long): Boolean = calendarId <= TOP

    /** The app's id for Google's calendar [googleId]: the same on every start, below [TOP]. */
    fun appId(googleId: String): Long = TOP - (hash(googleId.trim().lowercase()) and 0x3fffffffffffffffL)

    /** The app's id for Google's event [eventId] of calendar [googleId]: the same on every read, below [TOP]. */
    fun eventId(googleId: String, eventId: String): Long = TOP - (hash(googleId.trim().lowercase() + "\n" + eventId) and 0x3fffffffffffffffL)

    /**
     * The calendars of [listed] to read from Google: shown in Google ([shownInGoogle]) and not shown by the phone.
     * [onPhone] holds Google's id of each phone calendar from a Google account, with whether the phone shows it
     * (VISIBLE on, whatever SYNC_EVENTS says: the phone still lists what it kept); one the phone shows stays the
     * phone's, so nothing is listed twice, while one the phone lacks or hides (VISIBLE off) is read from Google. In Google's order, each id once. Two ids that would meet (as good as
     * never) are told apart in the order of Google's ids, so each start gives the same answer.
     */
    fun pick(listed: List<Listed>, onPhone: Map<String, Boolean>): List<Cal> {
        val shownOnPhone = HashSet<String>()
        onPhone.forEach { (id, shown) -> if (shown) shownOnPhone += id.trim().lowercase() }
        val kept = listed.filter { shownInGoogle(it) && it.id.trim().lowercase() !in shownOnPhone }
            .distinctBy { it.id.trim().lowercase() }
        val ids = HashMap<String, Long>()
        val used = HashSet<Long>()
        kept.map { it.id }.sorted().forEach { id ->
            var app = appId(id)
            while (app in used) app--
            used += app
            ids[id] = app
        }
        return kept.map { Cal(ids.getValue(it.id), it.id, it.name.ifBlank { it.id }, it.accessRole in WRITES) }
    }

    /** The events of [live] the views can show for [cal]: plain ones whose times could be read, with ids below zero. */
    fun events(cal: Cal, live: List<Live>): List<CalendarEvent> = live.mapNotNull { e ->
        val begin = e.begin ?: return@mapNotNull null
        val end = e.end ?: return@mapNotNull null
        if (!e.plain) return@mapNotNull null
        CalendarEvent(eventId(cal.googleId, e.id), e.title, begin, end, e.allDay, cal.appId)
    }

    /**
     * The events of [copy] to add to [listed] (what the phone's calendars gave) for the window [from, to): only the
     * calendars in [calendars] when given, otherwise the ones not switched off in Omni ([hidden]), with [titleContains]
     * in the title when given, and none the same (title, times, all day) as one already listed.
     */
    fun inWindow(
        listed: List<CalendarEvent>, copy: List<CalendarEvent>, from: LocalDateTime, to: LocalDateTime,
        calendars: Collection<Long>?, hidden: Set<Long>, titleContains: String? = null,
    ): List<CalendarEvent> {
        val held = listed.map { listOf(it.title.trim(), it.begin, it.end, it.allDay) }.toHashSet()
        return copy.filter { e ->
            (if (calendars != null) e.calendarId in calendars else e.calendarId !in hidden) &&
                (titleContains == null || e.title.contains(titleContains, ignoreCase = true)) &&
                e.begin < to && !(e.end <= from && e.begin < from) &&
                listOf(e.title.trim(), e.begin, e.end, e.allDay) !in held
        }
    }

    /** The events Omni may ring a reminder for: none from the calendars read from Google ([googleOnly]), whose own app rings them. */
    fun forReminders(events: List<CalendarEvent>, googleOnly: Set<Long>): List<CalendarEvent> =
        events.filter { it.calendarId !in googleOnly }

    /**
     * One page of Google's calendar list (calendarList.list): the calendars, and the next page's token. Null when the
     * answer can't be read, so a broken answer never reads as "no calendars".
     */
    fun parseList(body: String): Pair<List<Listed>, String?>? {
        val root = runCatching { Json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
        val items = root["items"]?.let { it as? JsonArray } ?: JsonArray(emptyList())
        val out = items.mapNotNull { el ->
            val o = el as? JsonObject ?: return@mapNotNull null
            val id = o.text("id")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val name = o.text("summaryOverride")?.takeIf { it.isNotBlank() } ?: o.text("summary")?.takeIf { it.isNotBlank() } ?: id
            // "selected" left out reads as ticked, as the web app reads it (selected !== false).
            val selected = (o["selected"] as? JsonPrimitive)?.booleanOrNull != false
            Listed(id, name, hidden = o.flag("hidden"), deleted = o.flag("deleted"), selected = selected, accessRole = o.text("accessRole"))
        }
        return out to root.text("nextPageToken")?.takeIf { it.isNotEmpty() }
    }

    private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.flag(key: String): Boolean = (this[key] as? JsonPrimitive)?.booleanOrNull == true

    /** The copy as text, to keep on the phone. */
    fun encode(copy: Copy): String = JsonObject(
        mapOf(
            "v" to JsonPrimitive(1),
            "calendars" to JsonArray(copy.calendars.map { c ->
                JsonObject(mapOf("app" to JsonPrimitive(c.appId.toString()), "google" to JsonPrimitive(c.googleId), "name" to JsonPrimitive(c.name), "writable" to JsonPrimitive(c.writable)))
            }),
            "events" to JsonArray(copy.events.map { e ->
                JsonObject(
                    mapOf(
                        "id" to JsonPrimitive(e.id.toString()), "title" to JsonPrimitive(e.title),
                        "begin" to JsonPrimitive(e.begin.toString()), "end" to JsonPrimitive(e.end.toString()),
                        "allDay" to JsonPrimitive(e.allDay), "cal" to JsonPrimitive(e.calendarId.toString()),
                    ),
                )
            }),
        ),
    ).toString()

    /**
     * The copy [encode] wrote, or null when [text] is not one (missing, cut short, another format). An event that
     * can't be read is left out; its calendar stays.
     */
    fun decode(text: String?): Copy? {
        if (text.isNullOrBlank()) return null
        val root = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
        if ((root["v"] as? JsonPrimitive)?.content != "1") return null
        return runCatching {
            val calendars = root["calendars"]!!.jsonArray.map { el ->
                val o = el.jsonObject
                Cal(o["app"]!!.jsonPrimitive.content.toLong(), o["google"]!!.jsonPrimitive.content, o["name"]!!.jsonPrimitive.content, (o["writable"] as? JsonPrimitive)?.booleanOrNull == true)
            }
            val events = root["events"]!!.jsonArray.mapNotNull { el ->
                runCatching {
                    val o = el.jsonObject
                    CalendarEvent(
                        o["id"]!!.jsonPrimitive.content.toLong(), o["title"]!!.jsonPrimitive.content,
                        LocalDateTime.parse(o["begin"]!!.jsonPrimitive.content), LocalDateTime.parse(o["end"]!!.jsonPrimitive.content),
                        o["allDay"]!!.jsonPrimitive.booleanOrNull == true, o["cal"]!!.jsonPrimitive.content.toLong(),
                    )
                }.getOrNull()
            }
            Copy(calendars, events)
        }.getOrNull()
    }
}
