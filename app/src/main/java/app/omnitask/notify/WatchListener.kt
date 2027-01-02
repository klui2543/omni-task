package app.omnitask.notify

import android.content.Context
import android.util.Log
import app.omnitask.model.Lang
import app.omnitask.model.NagDeck
import app.omnitask.model.PunchWatch
import app.omnitask.model.WatchFree
import app.omnitask.model.WatchTodo
import app.omnitask.model.load
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import app.omnitask.widget.OmniWidgets
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import app.omnitask.time.*

/**
 * What comes from the watch: a button tapped on its punch clock reminder ([PunchToWatch.taps]), a task
 * ticked in its list ([TicksFromWatch]), a card of the deck of unfinished work answered ([NagAlarm.taps]), an answer about the partner ([AnswersFromWatch]), and a wake time. A wake
 * time set on the watch becomes tonight's wake time, so the sleep card counts the
 * hours from it. It is saved straight into the app's preferences; an open app picks it up from there.
 */
class WatchListener : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        events.forEach { e ->
            if (e.type == DataEvent.TYPE_CHANGED && e.dataItem.uri.path == PunchWatch.TO_PHONE) {
                Lang.load(this)
                if (PunchToWatch.taps(this, DataMapItem.fromDataItem(e.dataItem).dataMap.getString(PunchWatch.KEY_TEXT))) {
                    Scheduler.reschedule(this, Scheduler.loadVaultTasks(this))
                }
                return@forEach
            }
            if (e.type == DataEvent.TYPE_CHANGED && e.dataItem.uri.path == NagDeck.TO_PHONE) {
                Lang.load(this)
                AlarmReceiver.ensureChannels(this)
                if (NagAlarm.taps(this, DataMapItem.fromDataItem(e.dataItem).dataMap.getString(NagDeck.KEY))) {
                    Scheduler.reschedule(this, Scheduler.loadVaultTasks(this))
                    runBlocking { runCatching { OmniWidgets.refresh(this@WatchListener) }.onFailure { Log.w("WatchListener", "the widgets were not redrawn", it) } }
                }
                return@forEach
            }
            if (e.type == DataEvent.TYPE_CHANGED && e.dataItem.uri.path == WatchTodo.TO_PHONE) {
                Lang.load(this)
                TicksFromWatch.received(this, DataMapItem.fromDataItem(e.dataItem).dataMap.getString(WatchTodo.KEY))
                return@forEach
            }
            if (e.type == DataEvent.TYPE_CHANGED && e.dataItem.uri.path == WatchFree.TO_PHONE) {
                Lang.load(this)
                AnswersFromWatch.received(this, DataMapItem.fromDataItem(e.dataItem).dataMap.getString(WatchFree.KEY))
                return@forEach
            }
            if (e.type != DataEvent.TYPE_CHANGED || e.dataItem.uri.path != WatchAlarm.FROM_WATCH) return@forEach
            val text = DataMapItem.fromDataItem(e.dataItem).dataMap.getString("at") ?: return@forEach
            val at = runCatching { LocalDateTime.parse(text) }.getOrNull() ?: return@forEach
            save(this, at)
        }
    }

    companion object {
        fun save(context: Context, at: LocalDateTime) {
            val edit = context.getSharedPreferences("omnitask", Context.MODE_PRIVATE).edit().putString(WatchAlarm.KEY_ALARM_AT, at.toString())
            // A morning alarm is also that night's wake time, so the sleep card counts from it; the night belongs to
            // the evening before. An alarm later in the day (a nap) leaves the night alone.
            if (at.time < LocalTime.NOON) {
                val value = "${at.date.minusDays(1)} ${"%02d:%02d".format(at.hour, at.minute)}"
                edit.putString(WatchAlarm.KEY_TONIGHT_WAKE, value)
                    .putString(WatchAlarm.KEY_ALARM_SET, value)
                    .putBoolean(WatchAlarm.KEY_WAKE_FROM_WATCH, true)
            }
            edit.apply()
        }
    }
}
