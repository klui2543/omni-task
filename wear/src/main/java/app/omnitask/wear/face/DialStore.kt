package app.omnitask.wear.face

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.util.AtomicFile
import android.util.Log
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import app.omnitask.model.WatchAgenda
import app.omnitask.model.WatchDial
import app.omnitask.model.WatchFree
import app.omnitask.model.WatchTodo
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.flow.MutableStateFlow

/** The latest schedule from the phone, kept on the watch so the face goes on with the phone out of reach, and whether the dial is without colours. */
object DialStore {
    private const val TAG = "DialStore"
    private const val MONO = "mono"

    private const val TICKS = "ticks"
    private const val ANSWERS = "answers"

    private class Read(val at: Long, val zone: ZoneId, val plan: WatchDial.Plan?, val open: List<WatchFree.Day>, val book: DialBook?)

    /** Goes up with every new schedule and every tick, for a screen that shows them. */
    val changes = MutableStateFlow(0)

    private var read: Read? = null

    private fun file(context: Context) = AtomicFile(File(context.filesDir, "dial.gz"))
    private fun prefs(context: Context) = context.getSharedPreferences("dial", Context.MODE_PRIVATE)

    /** The schedule on this watch's clock; null when the phone never sent one. */
    fun book(context: Context): DialBook? = read(context).book

    @Synchronized
    private fun read(context: Context): Read {
        val file = file(context)
        val at = file.baseFile.lastModified()
        val zone = ZoneId.systemDefault()
        read?.takeIf { it.at == at && it.zone == zone }?.let { return it }
        val plan = if (at == 0L) null else runCatching { plan(file.readFully()) }.onFailure { Log.e(TAG, "the kept schedule cannot be read", it) }.getOrNull()
        val open = plan?.let { WatchFree.settled(it, answers(context)) }.orEmpty()
        return Read(at, zone, plan, open, plan?.let { DialBook.of(it, zone, open) }).also { read = it }
    }

    private fun ticks(context: Context) = WatchTodo.parse(prefs(context).getString(TICKS, null))

    private fun answers(context: Context) = WatchFree.parse(prefs(context).getString(ANSWERS, null))

    /** The free time of [day] (days since 1970) and the partner's events on it, with what was answered here; null when the phone did not tell. */
    fun partner(context: Context, day: Int): WatchFree.Day? = read(context).open.firstOrNull { it.day == day }

    /** Whether the partner's all-day event [title] takes the day: the lines change at once, and the phone keeps the answer now or when it is back in reach. */
    @Synchronized
    fun answer(context: Context, title: String, busy: Boolean) {
        val plan = read(context).plan ?: return
        val answers = WatchFree.answered(plan, answers(context), title, busy, System.currentTimeMillis())
        prefs(context).edit().putString(ANSWERS, WatchFree.render(answers)).commit()
        read = null
        changes.value++
        DialPicture.hurry()
        redraw(context)
        tellAnswers(context, answers)
    }

    private class ReadAgenda(val at: Long, val agenda: WatchAgenda.Agenda?)

    private var readAgenda: ReadAgenda? = null

    private fun agendaFile(context: Context) = AtomicFile(File(context.filesDir, "agenda.gz"))

    @Synchronized
    private fun keptAgenda(context: Context): WatchAgenda.Agenda? {
        val file = agendaFile(context)
        val at = file.baseFile.lastModified()
        readAgenda?.takeIf { it.at == at }?.let { return it.agenda }
        val agenda = if (at == 0L) null else runCatching { agenda(file.readFully()) }.onFailure { Log.e(TAG, "the kept list cannot be read", it) }.getOrNull()
        readAgenda = ReadAgenda(at, agenda)
        return agenda
    }

    /** Every task and event at [now], for the list, the week and the widget; null when the phone never sent them. */
    fun agenda(context: Context, now: Long = System.currentTimeMillis()): WatchAgenda.View? {
        val zone = ZoneId.systemDefault()
        return keptAgenda(context)?.let { a ->
            WatchAgenda.View(a, ticks(context), now) { ms -> Instant.ofEpochMilli(ms).atZone(zone).let { WatchAgenda.Spot(it.toLocalDate().toEpochDay().toInt(), it.hour * 60 + it.minute) } }
        }
    }

    /** The last tick each of the phone's two messages knows of. */
    private fun heard(context: Context): List<Long> = listOfNotNull(read(context).plan?.heard, keptAgenda(context)?.heard)

    private fun today() = LocalDate.now().toEpochDay().toInt()

    /** [row] ticked here, or taken back: shown at once, and the phone writes it in the note now or when it is back in reach. */
    @Synchronized
    fun tick(context: Context, row: WatchTodo.Row, done: Boolean) {
        val heard = heard(context).ifEmpty { return }
        val ticks = WatchTodo.ticked(heard, ticks(context), row, done, today(), System.currentTimeMillis())
        prefs(context).edit().putString(TICKS, WatchTodo.render(ticks)).commit()
        changes.value++
        tell(context, ticks.filter { it.at > heard.max() })
        AgendaTile.refresh(context)
    }

    // One item holds them all, as writing it replaces what is still on its way.
    private fun tell(context: Context, ticks: List<WatchTodo.Tick>) = write(context, WatchTodo.TO_PHONE, WatchTodo.KEY, WatchTodo.render(ticks), ticks.isNotEmpty())

    private fun tellAnswers(context: Context, answers: List<WatchFree.Answer>) = write(context, WatchFree.TO_PHONE, WatchFree.KEY, WatchFree.render(answers), answers.isNotEmpty())

    private fun write(context: Context, path: String, key: String, text: String, news: Boolean) {
        runCatching {
            val request = PutDataMapRequest.create(path).apply {
                dataMap.putString(key, text)
                // The phone is not woken by an item that is the same as before.
                if (news) dataMap.putLong("sent", System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(context).putDataItem(request).addOnFailureListener { Log.w(TAG, "$path did not go to the phone", it) }
        }.onFailure { Log.w(TAG, "this watch cannot reach the phone", it) }
    }

    private fun plan(bytes: ByteArray): WatchDial.Plan? = WatchDial.parse(text(bytes))
    private fun agenda(bytes: ByteArray): WatchAgenda.Agenda? = WatchAgenda.parse(text(bytes))
    private fun text(bytes: ByteArray) = GZIPInputStream(bytes.inputStream()).use { it.readBytes() }.decodeToString()

    /** Keeps what the phone sent, unless it cannot be read: then the last one stays. */
    fun fromPhone(context: Context, map: DataMap) {
        val bytes = map.getByteArray(WatchDial.KEY)
        if (bytes == null || runCatching { plan(bytes) }.getOrNull() == null) return run { Log.e(TAG, "a schedule from the phone cannot be read (${bytes?.size} bytes)") }
        // The listener also brings the alarms, which a full disk here must not take down with it.
        runCatching { keep(context, bytes) }.onFailure { return run { Log.e(TAG, "the schedule could not be kept", it) } }
        redraw(context)
    }

    /** The same for the list of every task and event. */
    fun agendaFromPhone(context: Context, map: DataMap) {
        val bytes = map.getByteArray(WatchAgenda.KEY)
        if (bytes == null || runCatching { agenda(bytes) }.getOrNull() == null) return run { Log.e(TAG, "a list from the phone cannot be read (${bytes?.size} bytes)") }
        runCatching { keepAgenda(context, bytes) }.onFailure { return run { Log.e(TAG, "the list could not be kept", it) } }
        AgendaTile.refresh(context)
    }

    @Synchronized
    internal fun keep(context: Context, bytes: ByteArray) {
        write(file(context), bytes)
        read = null
        settle(context)
    }

    @Synchronized
    internal fun keepAgenda(context: Context, bytes: ByteArray) {
        write(agendaFile(context), bytes)
        readAgenda = null
        settle(context)
    }

    private fun write(file: AtomicFile, bytes: ByteArray) {
        val out = file.startWrite()
        try {
            out.write(bytes)
            file.finishWrite(out)
        } catch (e: java.io.IOException) {
            file.failWrite(out)
            throw e
        }
    }

    /** Drops the ticks that all the phone sent knows of. The two messages come one after the other, and a tick shows in each until that one has it. */
    private fun settle(context: Context) {
        val before = ticks(context)
        val heard = heard(context)
        val said = answers(context)
        if (said.isNotEmpty()) read(context).plan?.let { plan ->
            val left = said.filter { it.at > plan.answered }
            prefs(context).edit().putString(ANSWERS, WatchFree.render(left)).commit()
            tellAnswers(context, left)
        }
        if (heard.isNotEmpty() && before.isNotEmpty()) {
            prefs(context).edit().putString(TICKS, WatchTodo.render(before.filter { it.at > heard.min() })).commit()
            // Those it has not heard are sent again, in case they went astray, and with none left it forgets the old ones.
            tell(context, before.filter { it.at > heard.max() })
        }
        changes.value++
    }

    /** Reads what the phone wrote before this app was there to hear of it. */
    fun catchUp(context: Context) {
        runCatching {
            Wearable.getDataClient(context).dataItems.addOnSuccessListener { items ->
                items.firstOrNull { it.uri.path == WatchDial.PATH }?.let { fromPhone(context, DataMapItem.fromDataItem(it).dataMap) }
                items.firstOrNull { it.uri.path == WatchAgenda.PATH }?.let { agendaFromPhone(context, DataMapItem.fromDataItem(it).dataMap) }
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

    /** Has the watch face ask for its picture again, and the widget for its rows. */
    fun redraw(context: Context) {
        DialPicture.SOURCES.forEach { redraw(context, it) }
        AgendaTile.refresh(context)
    }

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
