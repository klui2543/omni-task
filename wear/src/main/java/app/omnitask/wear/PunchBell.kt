package app.omnitask.wear

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.util.Log
import app.omnitask.model.Lang
import app.omnitask.model.PunchWatch
import app.omnitask.time.*
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import java.util.Locale
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/**
 * The punch clock reminders the phone sent ([PunchWatch]), saved so they survive a restart, with the next one handed to
 * the system as an alarm clock, so it rings here with the phone out of reach. [PunchService] rings it.
 */
object PunchBell {
    private const val TAG = "PunchBell"
    private const val PREFS = "punch"
    private const val KEY = "watch"

    fun watch(context: Context): PunchWatch.Watch = PunchWatch.Watch.parse(prefs(context).getString(KEY, null))

    @Synchronized
    fun update(context: Context, change: (PunchWatch.Watch) -> PunchWatch.Watch): PunchWatch.Watch {
        val kept = watch(context)
        val next = change(kept)
        if (next != kept) prefs(context).edit().putString(KEY, next.render()).commit()
        schedule(context, next)
        return next
    }

    /** Tells [listener] when what is kept changes, for the app on screen. */
    fun listen(context: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs(context).registerOnSharedPreferenceChangeListener(listener)

    fun unlisten(context: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) =
        prefs(context).unregisterOnSharedPreferenceChangeListener(listener)

    /** A plan from the phone: sets the next alarm by it, and stops one ringing here that is over there. */
    fun fromPhone(context: Context, map: DataMap) {
        val text = map.getString(PunchWatch.KEY_TEXT) ?: return
        update(context) { it.received(PunchWatch.Plan.parse(text)) }
        PunchService.recheck()
    }

    /** Reads the phone's latest plan, in case this app came after it, and sets the next alarm again. */
    fun refresh(context: Context) {
        val app = context.applicationContext
        update(app) { it }
        Wearable.getDataClient(app).getDataItems(Uri.parse("wear://*${PunchWatch.TO_WATCH}"))
            .addOnSuccessListener { items ->
                items.forEach { fromPhone(app, DataMapItem.fromDataItem(it).dataMap) }
                items.release()
            }
            .addOnFailureListener { Log.w(TAG, "could not read the phone's punch plan", it) }
    }

    /** "ลงเวลาแล้ว" or "เลื่อน" done here; the phone gets it now, or when it is back in reach. */
    fun tap(context: Context, tap: PunchWatch.Tap) = tell(context, update(context) { it.tapped(tap) })

    /** A snooze length picked here: in force at once, and the phone takes it over. */
    fun pick(context: Context, minutes: Int) = tell(context, update(context) { it.picked(minutes, LocalDateTime.now()) })

    /** A punch clock time saved here: shown at once, and the phone takes it over and plans with it. */
    fun change(context: Context, field: PunchWatch.Field, minutes: Int): PunchWatch.Watch =
        update(context) { it.changed(field, minutes, LocalDateTime.now()) }.also { tell(context, it) }

    /** "วันนี้หยุด" held here, or taken back: in force at once; the phone takes it over now or when back in reach. */
    fun dayOff(context: Context, tap: PunchWatch.DayOff, back: List<PunchWatch.Item> = emptyList()) = tell(context, update(context) { it.dayOff(tap, back) })

    // One item holds them all, as writing it replaces what is still on its way.
    private fun tell(context: Context, watch: PunchWatch.Watch) {
        val request = PutDataMapRequest.create(PunchWatch.TO_PHONE).apply {
            dataMap.putString(PunchWatch.KEY_TEXT, watch.outbox())
        }.asPutDataRequest().setUrgent()
        Wearable.getDataClient(context).putDataItem(request).addOnFailureListener { Log.w(TAG, "it did not go to the phone", it) }
    }

    private fun schedule(context: Context, watch: PunchWatch.Watch) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val ring = PendingIntent.getBroadcast(
            context, 3, Intent(context, PunchReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val now = LocalDateTime.now()
        val at = watch.next(now) ?: return alarms.cancel(ring)
        // One that is due rings through the alarm clock too: only an alarm may start the ringing from the background.
        val soon = now.plusSeconds(1)
        val show = PendingIntent.getActivity(context, 1, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        alarms.setAlarmClock(AlarmManager.AlarmClockInfo(maxOf(at, soon).toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds(), show), ring)
    }

    /** The shared words follow the watch's language, as this app's own do. */
    fun words() {
        Lang.english = Locale.getDefault().language == "en"
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** What the alarm clock fires for a punch reminder. */
class PunchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        context.startForegroundService(Intent(context, PunchService::class.java))
    }
}
