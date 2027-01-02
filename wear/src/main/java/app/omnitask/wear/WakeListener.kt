package app.omnitask.wear

import android.os.SystemClock
import android.util.Log
import app.omnitask.model.NagDeck
import app.omnitask.model.PunchWatch
import app.omnitask.model.WatchAgenda
import app.omnitask.model.WatchDial
import app.omnitask.wear.face.DialStore
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import kotlin.concurrent.thread

/**
 * Wakes when the phone writes the punch clock reminders or asks about one, sends the deck of unfinished work, writes the calendar face's schedule or the
 * list of tasks and events, or writes or removes the wake alarm, even if the watch app is closed.
 */
class WakeListener : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        events.forEach { e ->
            if (e.dataItem.uri.path == PunchWatch.TO_WATCH && e.type == DataEvent.TYPE_CHANGED) {
                PunchBell.fromPhone(this, DataMapItem.fromDataItem(e.dataItem).dataMap)
            }
            if (e.dataItem.uri.path == NagDeck.TO_WATCH && e.type == DataEvent.TYPE_CHANGED) {
                NagBell.fromPhone(this, DataMapItem.fromDataItem(e.dataItem).dataMap)
            }
            // A schedule the phone takes back is no reason to empty the face; only a new one changes it.
            if (e.dataItem.uri.path == WatchDial.PATH && e.type == DataEvent.TYPE_CHANGED) {
                DialStore.fromPhone(this, DataMapItem.fromDataItem(e.dataItem).dataMap)
            }
            if (e.dataItem.uri.path == WatchAgenda.PATH && e.type == DataEvent.TYPE_CHANGED) {
                DialStore.agendaFromPhone(this, DataMapItem.fromDataItem(e.dataItem).dataMap)
            }
            if (e.dataItem.uri.path != WakeAlarm.PATH) return@forEach
            if (e.type == DataEvent.TYPE_DELETED) WakeAlarm.set(this, null)
            else WakeAlarm.fromPhone(this, DataMapItem.fromDataItem(e.dataItem).dataMap)
        }
    }

    /**
     * The phone's reminder came and it asks whether this watch rings it, to stay still if so. The alarm here comes at the
     * same minute, so one a moment late is waited for, and so is its screen. A watch whose screen did not come up says no,
     * so the phone buzzes too and says what for (owner, 2026-12-24).
     */
    override fun onRequest(node: String, path: String, request: ByteArray): Task<ByteArray>? {
        if (path != PunchWatch.ASK_RINGING) return null
        val id = request.decodeToString()
        val answer = TaskCompletionSource<ByteArray>()
        // Not on this thread, which also brings the plan that may start the ring.
        thread {
            PunchBell.words()
            val canShow = runCatching { PunchService.missing(this) == null }.onFailure { Log.w("WakeListener", "could not tell whether the reminder can show", it) }.getOrDefault(false)
            val until = SystemClock.elapsedRealtime() + WAIT_MS
            // Nothing to wait for when the answer is no anyway: the phone should not come late.
            while (canShow && !PunchService.shows(this, id) && SystemClock.elapsedRealtime() < until) SystemClock.sleep(100)
            answer.setResult(if (canShow && PunchService.shows(this, id)) PunchWatch.YES.encodeToByteArray() else ByteArray(0))
        }
        return answer.task
    }

    private companion object {
        // Past PunchService's own try at lighting the screen (LIGHT_AFTER_MS), and no longer: the phone buzzes only after a
        // no, and the owner's OPPO holds Omni still again soon after an alarm.
        const val WAIT_MS = 2_300L
    }
}
