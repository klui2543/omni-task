package app.omnitask.wear

import android.os.SystemClock
import app.omnitask.model.PunchWatch
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import kotlin.concurrent.thread

/**
 * Wakes when the phone writes the punch clock reminders or asks about one, or writes or removes the wake alarm, even if
 * the watch app is closed.
 */
class WakeListener : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        events.forEach { e ->
            if (e.dataItem.uri.path == PunchWatch.TO_WATCH && e.type == DataEvent.TYPE_CHANGED) {
                PunchBell.fromPhone(this, DataMapItem.fromDataItem(e.dataItem).dataMap)
            }
            if (e.dataItem.uri.path != WakeAlarm.PATH) return@forEach
            if (e.type == DataEvent.TYPE_DELETED) WakeAlarm.set(this, null)
            else WakeAlarm.fromPhone(this, DataMapItem.fromDataItem(e.dataItem).dataMap)
        }
    }

    /**
     * The phone's reminder came and it asks whether this watch rings it, to stay still if so. The alarm here comes at the
     * same minute, so one a moment late is waited for.
     */
    override fun onRequest(node: String, path: String, request: ByteArray): Task<ByteArray>? {
        if (path != PunchWatch.ASK_RINGING) return null
        val id = request.decodeToString()
        val answer = TaskCompletionSource<ByteArray>()
        // Not on this thread, which also brings the plan that may start the ring.
        thread {
            val until = SystemClock.elapsedRealtime() + WAIT_MS
            while (!PunchService.rings(id) && SystemClock.elapsedRealtime() < until) SystemClock.sleep(100)
            answer.setResult(if (PunchService.rings(id)) PunchWatch.YES.encodeToByteArray() else ByteArray(0))
        }
        return answer.task
    }

    private companion object {
        const val WAIT_MS = 3_000L
    }
}
