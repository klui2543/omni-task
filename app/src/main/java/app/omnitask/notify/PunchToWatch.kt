package app.omnitask.notify

import android.content.Context
import android.util.Log
import app.omnitask.model.PunchClock
import app.omnitask.model.PunchWatch
import app.omnitask.time.*
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlinx.datetime.LocalDateTime

/**
 * Keeps Omni on the watch told of the punch clock reminders ([PunchWatch]): the alarms of every plan ([plan]), and at
 * once when one is logged or snoozed here ([push]). What is tapped on the watch comes in through [taps]. Wear OS keeps
 * what is written for a watch out of reach, and sends nothing when it is the same as before.
 */
object PunchToWatch {
    private const val TAG = "PunchToWatch"

    /** The alarms the phone just set; none when the switch is off. [read]: whether the calendars could be read. */
    @Synchronized
    fun plan(context: Context, alarms: List<PunchClock.Alarm>, read: Boolean, now: LocalDateTime) {
        val last = PunchWatch.Plan.parse(PunchStore.watchPlan(context))
        val plan = PunchWatch.Plan.of(alarms, PunchStore.state(context), PunchStore.snoozeMinutes(context), last, read, now)
        PunchStore.keepWatchPlan(context, plan.render())
        push(context)
    }

    /** Sends the last plan again with what was logged and snoozed since. */
    @Synchronized
    fun push(context: Context) {
        val plan = PunchWatch.Plan.parse(PunchStore.watchPlan(context)).copy(snoozeMinutes = PunchStore.snoozeMinutes(context)).with(PunchStore.state(context))
        val text = plan.copy(items = plan.items + listOfNotNull(trial(context))).render()
        runCatching {
            val request = PutDataMapRequest.create(PunchWatch.TO_WATCH).apply { dataMap.putString(PunchWatch.KEY_TEXT, text) }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(context).putDataItem(request).addOnFailureListener { Log.w(TAG, "the punch plan did not go to the watch", it) }
        }.onFailure { Log.w(TAG, "this phone cannot send to a watch", it) }
    }

    /** "ลองเตือนตอนนี้" tries the watch too: [alarm] rings there as well, under the try's [id]. */
    fun tryAt(context: Context, id: String, at: LocalDateTime, alarm: PunchClock.Alarm) {
        val item = PunchWatch.Item(id, at, at.plusMinutes(PunchWatch.RING_MINUTES), null, alarm.block)
        PunchStore.keepWatchTry(context, PunchWatch.Plan(listOf(item)).render())
        push(context)
    }

    private fun trial(context: Context): PunchWatch.Item? =
        PunchWatch.Plan.parse(PunchStore.watchTry(context)).items.firstOrNull()?.takeIf { it.until > LocalDateTime.now() }

    /** A try closed on the phone or the watch is over on both. */
    fun tryOver(context: Context) {
        PunchStore.keepWatchTry(context, null)
        push(context)
    }

    /** Buttons tapped on the watch, maybe a while ago: does here what they did there. True when a new plan is needed. */
    fun taps(context: Context, text: String?): Boolean {
        val news = PunchWatch.news(PunchWatch.parseTaps(text), PunchStore.state(context), trial(context), LocalDateTime.now())
        news.forEach { t ->
            val until = t.until
            if (until == null) PunchAlarm.done(context, t.id) else PunchAlarm.snoozeUntil(context, t.id, until)
        }
        return news.any { !PunchAlarm.isTest(it.id) }
    }
}
