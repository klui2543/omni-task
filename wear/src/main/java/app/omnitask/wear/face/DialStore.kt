package app.omnitask.wear.face

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.util.AtomicFile
import android.util.Log
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import app.omnitask.model.WatchDial
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import java.io.File
import java.time.ZoneId
import java.util.zip.GZIPInputStream

/** The latest schedule from the phone, kept on the watch so the face goes on with the phone out of reach, and whether the dial is without colours. */
object DialStore {
    private const val TAG = "DialStore"
    private const val MONO = "mono"

    private class Read(val at: Long, val zone: ZoneId, val book: DialBook?)

    private var read: Read? = null

    private fun file(context: Context) = AtomicFile(File(context.filesDir, "dial.gz"))
    private fun prefs(context: Context) = context.getSharedPreferences("dial", Context.MODE_PRIVATE)

    /** The schedule on this watch's clock; null when the phone never sent one. */
    @Synchronized
    fun book(context: Context): DialBook? {
        val file = file(context)
        val at = file.baseFile.lastModified()
        val zone = ZoneId.systemDefault()
        read?.takeIf { it.at == at && it.zone == zone }?.let { return it.book }
        val book = if (at == 0L) null else runCatching { plan(file.readFully()) }.onFailure { Log.e(TAG, "the kept schedule cannot be read", it) }.getOrNull()?.let { DialBook.of(it, zone) }
        read = Read(at, zone, book)
        return book
    }

    private fun plan(bytes: ByteArray): WatchDial.Plan? = WatchDial.parse(GZIPInputStream(bytes.inputStream()).use { it.readBytes() }.decodeToString())

    /** Keeps what the phone sent, unless it cannot be read: then the last one stays. */
    fun fromPhone(context: Context, map: DataMap) {
        val bytes = map.getByteArray(WatchDial.KEY)
        if (bytes == null || runCatching { plan(bytes) }.getOrNull() == null) return run { Log.e(TAG, "a schedule from the phone cannot be read (${bytes?.size} bytes)") }
        // The listener also brings the alarms, which a full disk here must not take down with it.
        runCatching { keep(context, bytes) }.onFailure { return run { Log.e(TAG, "the schedule could not be kept", it) } }
        redraw(context)
    }

    @Synchronized
    internal fun keep(context: Context, bytes: ByteArray) {
        val file = file(context)
        val out = file.startWrite()
        try {
            out.write(bytes)
            file.finishWrite(out)
        } catch (e: java.io.IOException) {
            file.failWrite(out)
            throw e
        }
        read = null
    }

    /** Reads what the phone wrote before this app was there to hear of it. */
    fun catchUp(context: Context) {
        runCatching {
            Wearable.getDataClient(context).dataItems.addOnSuccessListener { items ->
                items.firstOrNull { it.uri.path == WatchDial.PATH }?.let { fromPhone(context, DataMapItem.fromDataItem(it).dataMap) }
                items.release()
            }.addOnFailureListener { Log.w(TAG, "could not read the phone's schedule", it) }
        }.onFailure { Log.w(TAG, "this watch cannot hear the phone", it) }
    }

    fun mono(context: Context): Boolean = prefs(context).getBoolean(MONO, false)

    fun setMono(context: Context, mono: Boolean) {
        prefs(context).edit().putBoolean(MONO, mono).apply()
        DialPicture.hurry()
        redraw(context)
    }

    /** The watch's battery in percent, or null when it does not say. */
    fun battery(context: Context): Int? =
        context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 1..100 }

    /** Has the watch face ask for its picture again. */
    fun redraw(context: Context) = DialPicture.SOURCES.forEach { redraw(context, it) }

    internal fun redraw(context: Context, source: Class<out DialPicture>) {
        runCatching { ComplicationDataSourceUpdateRequester.create(context, ComponentName(context, source)).requestUpdateAll() }
            .onFailure { Log.w(TAG, "the face was not told to redraw", it) }
    }
}

/** The pictures are made for clock times ahead, so a clock or a time zone that moves needs new ones at once. */
class ClockReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_BOOT_COMPLETED -> DialStore.redraw(context)
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                DialStore.redraw(context)
                DialStore.catchUp(context.applicationContext)
            }
        }
    }
}
