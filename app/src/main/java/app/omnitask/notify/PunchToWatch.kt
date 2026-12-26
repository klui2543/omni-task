package app.omnitask.notify

import android.content.Context
import android.os.SystemClock
import android.util.Log
import app.omnitask.model.PunchClock
import app.omnitask.model.PunchWatch
import app.omnitask.time.*
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import java.util.concurrent.TimeUnit
import kotlinx.datetime.LocalDateTime

/**
 * Keeps Omni on the watch told of the punch clock reminders ([PunchWatch]): the alarms of every plan ([plan]), and at
 * once when one is logged or snoozed here ([push]). What is tapped on the watch comes in through [taps]. Wear OS keeps
 * what is written for a watch out of reach, and sends nothing when it is the same as before.
 */
object PunchToWatch {
    private const val TAG = "PunchToWatch"

    /**
     * The alarms the phone just set; none when the switch is off. [read]: whether the calendars could be read. [work]: the
     * pieces of work of a round, which the watch names.
     */
    @Synchronized
    fun plan(context: Context, alarms: List<PunchClock.Alarm>, read: Boolean, now: LocalDateTime, work: (PunchClock.Block) -> List<PunchClock.Source> = { emptyList() }) {
        val last = PunchWatch.Plan.parse(PunchStore.watchPlan(context))
        val plan = PunchWatch.Plan.of(alarms, PunchStore.state(context), PunchStore.snoozeMinutes(context), last, read, now, PunchStore.snoozePickedAt(context), alarms.map { it.block }.distinct().associateWith { PunchWatch.work(work(it)) })
        PunchStore.keepWatchPlan(context, plan.render())
        push(context)
    }

    /** Sends the last plan again with what was logged and snoozed since. */
    @Synchronized
    fun push(context: Context) {
        val plan = PunchWatch.Plan.parse(PunchStore.watchPlan(context))
            .copy(snoozeMinutes = PunchStore.snoozeMinutes(context), pickedAt = PunchStore.snoozePickedAt(context), times = PunchStore.times(context))
            .with(PunchStore.state(context))
        val text = plan.copy(items = plan.items + listOfNotNull(trial(context))).render()
        runCatching {
            val request = PutDataMapRequest.create(PunchWatch.TO_WATCH).apply { dataMap.putString(PunchWatch.KEY_TEXT, text) }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(context).putDataItem(request).addOnFailureListener { Log.w(TAG, "the punch plan did not go to the watch", it) }
        }.onFailure { Log.w(TAG, "this phone cannot send to a watch", it) }
    }

    /** "ลองเตือนตอนนี้" tries the watch too: [alarm] rings there as well, under the try's [id]. */
    fun tryAt(context: Context, id: String, at: LocalDateTime, alarm: PunchClock.Alarm, work: List<PunchClock.Source>) {
        val item = PunchWatch.Item(id, at, at.plusMinutes(PunchWatch.RING_MINUTES), null, alarm.block, work = PunchWatch.work(work))
        PunchStore.keepWatchTry(context, PunchWatch.Plan(listOf(item)).render())
        push(context)
    }

    /**
     * Whether a watch in reach is ringing reminder [id] now, so this phone can stay still (owner, 2026-12-22). The watch
     * says so itself: one without Omni, whose alarm did not come, or whose screen
     * did not come up, leaves the ringing to the phone, as does no answer in time. Waits for the answer, so never call it
     * on the main thread.
     */
    fun rings(context: Context, id: String): Boolean = runCatching {
        val nodes = Tasks.await(Wearable.getNodeClient(context).connectedNodes, 2, TimeUnit.SECONDS)
            // One reached only through the internet may lie at home while this phone is out.
            .filter { it.isNearby }
        val messages = Wearable.getMessageClient(context)
        val asked = nodes.map { messages.sendRequest(it.id, PunchWatch.ASK_RINGING, id.encodeToByteArray()) }
        val until = SystemClock.elapsedRealtime() + ANSWER_MS
        asked.any { a ->
            val left = (until - SystemClock.elapsedRealtime()).coerceAtLeast(1)
            runCatching { Tasks.await(a, left, TimeUnit.MILLISECONDS).decodeToString() == PunchWatch.YES }
                .onFailure { Log.w(TAG, "a watch did not say whether it rings $id", it) }.getOrDefault(false)
        }
    }.onFailure { Log.w(TAG, "could not ask the watch about $id", it) }.getOrDefault(false)

    private const val ANSWER_MS = 3_500L

    private fun trial(context: Context): PunchWatch.Item? =
        PunchWatch.Plan.parse(PunchStore.watchTry(context)).items.firstOrNull()?.takeIf { it.until > LocalDateTime.now() }

    /** A try closed on the phone or the watch is over on both. */
    fun tryOver(context: Context) {
        PunchStore.keepWatchTry(context, null)
        push(context)
    }

    /** Buttons tapped on the watch, maybe a while ago: does here what they did there. True when a new plan is needed. */
    fun taps(context: Context, text: String?): Boolean {
        // A snooze length picked there, unless one was picked here since. It comes again with later taps.
        val pick = PunchWatch.parsePick(text)?.takeIf { p -> PunchStore.snoozePickedAt(context).let { it == null || p.at > it } }
        if (pick != null) PunchStore.setSnoozeMinutes(context, pick.minutes, pick.at)
        // Times set there; the next plan is made with them and tells the watch.
        val set = PunchWatch.parseChanges(text).count { PunchStore.take(context, it) } > 0
        // Days off first: an undo rings its reminder anew, which a snooze tapped after it must not lose.
        // "วันนี้หยุด" there, unless the phone has a later word on that day; a try keeps nothing.
        val kept = PunchStore.state(context)
        val days = PunchWatch.parseDaysOff(text).filter { d -> !PunchAlarm.isTest(d.id) && kept.off[d.day].let { it == null || d.at > it.at } }
        days.forEach { PunchAlarm.dayOff(context, it.id, it.day, it.off, it.at) }
        if (PunchWatch.parseDaysOff(text).any { PunchAlarm.isTest(it.id) }) tryOver(context)
        val news = PunchWatch.news(PunchWatch.parseTaps(text), PunchStore.state(context), trial(context), LocalDateTime.now())
        news.forEach { t ->
            val until = t.until
            when {
                // Logged for good by the time it was tapped there, however late it comes here.
                until == null -> PunchAlarm.skip(context, t.id)
                t.claim -> PunchAlarm.claim(context, t.id, until)
                else -> PunchAlarm.snoozeUntil(context, t.id, until)
            }
        }
        return set || pick != null || days.isNotEmpty() || news.any { !PunchAlarm.isTest(it.id) }
    }
}
