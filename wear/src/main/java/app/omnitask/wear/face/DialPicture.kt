package app.omnitask.wear.face

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.PhotoImageComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageComplicationData
import androidx.wear.watchface.complications.data.SmallImageType
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingTimelineComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.TimeInterval
import androidx.wear.watchface.complications.datasource.TimelineEntry
import app.omnitask.wear.R
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Hands the watch face the dial as a picture. Each answer carries the next pictures too, so the dial keeps up even when
 * the watch is asleep and does not ask again on time.
 */
abstract class DialPicture(private val copies: Int) : SuspendingTimelineComplicationDataSourceService() {
    protected abstract fun wrap(picture: Icon, tap: PendingIntent?): ComplicationData

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        wrap(icon(picture(DialBook.minuteOf(LocalDateTime.now()), DialStore.book(this), Dial.Look())), null)

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationDataTimeline = withContext(Dispatchers.Default) {
        val asked = SystemClock.elapsedRealtime()
        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.now(zone).withSecond(0).withNano(0)
        val first = now.minusMinutes(now.minute % STEP)
        val context = this@DialPicture
        val book = DialStore.book(context)
        val look = Dial.Look(mono = DialStore.mono(context), battery = DialStore.battery(context))
        // Someone is watching for the change: a few pictures now, the rest right after.
        val hurried = hurried.remove(context.javaClass)
        val tap = PendingIntent.getActivity(context, 0, Intent(context, DialActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val entries = ArrayList<TimelineEntry>()
        var bytes = 0
        var last: ByteArray? = null
        for (i in 0 until if (hurried) FEW else MOST) {
            // The watch gives up on an answer after about 20 seconds, so a slow moment sends fewer pictures, not none.
            if (entries.isNotEmpty() && SystemClock.elapsedRealtime() - asked > ENOUGH_MS) break
            // Real minutes, not clock ones: a clock that moves for summer time must not end a picture before it starts.
            val start = first.plusMinutes(i * STEP)
            val picture = shared(DialBook.minuteOf(start.toLocalDateTime()), book, look)
            // One answer has to fit in one message between apps, which holds a little under 1 MB.
            if (entries.isNotEmpty() && bytes + picture.size * copies > ROOM) break
            bytes += picture.size * copies
            entries += TimelineEntry(TimeInterval(start.toInstant(), start.plusMinutes(STEP).toInstant()), wrap(icon(picture), tap))
            last = picture
        }
        Log.i(TAG, "${context.javaClass.simpleName}: ${entries.size} pictures, $bytes bytes, from $first, took ${SystemClock.elapsedRealtime() - asked} ms")
        if (hurried) main.postDelayed({ DialStore.redraw(applicationContext, context.javaClass) }, REST_MS)
        // Not for an answer that was begun before the colours were switched.
        if (look.mono == DialStore.mono(context)) main.postDelayed({ onSent?.invoke() }, SHOWN_MS)
        // The fallback must be its own object: one that is also in the list would contain itself when it is sent.
        ComplicationDataTimeline(wrap(icon(checkNotNull(last)), tap), entries)
    }

    private fun icon(picture: ByteArray) = Icon.createWithData(picture, 0, picture.size)

    protected val words by lazy { PlainComplicationText.Builder(getString(R.string.face_picture)).build() }

    companion object {
        private const val TAG = "DialPicture"
        private const val STEP = 5L
        private const val MOST = 36
        private const val FEW = 3
        internal const val ROOM = 450_000
        private const val ENOUGH_MS = 4_000L
        private const val REST_MS = 2_000L

        /** About how long the watch takes to put a new picture on the face. */
        private const val SHOWN_MS = 400L

        /** The face takes whichever of the two its Standby keeps (see wear/face/make_face.py). */
        val SOURCES = listOf(BigPicture::class.java, SmallPicture::class.java)

        private val hurried = ConcurrentHashMap.newKeySet<Class<*>>()
        private val main = Handler(Looper.getMainLooper())

        /** Called on the main thread once the face has a new picture. */
        var onSent: (() -> Unit)? = null

        /** The next answer comes with few pictures, to be there soon. */
        fun hurry() {
            hurried += SOURCES
        }

        // Both sources send the same pictures, so each is drawn once. Kept only for the same schedule, look and hours.
        private class Drawn(val book: DialBook?, val look: Dial.Look) {
            val pictures = HashMap<Long, ByteArray>()
        }

        private var drawn = Drawn(null, Dial.Look())

        @Synchronized
        private fun shared(minute: Long, book: DialBook?, look: Dial.Look): ByteArray {
            if (drawn.book !== book || drawn.look != look || drawn.pictures.size > 2 * MOST) drawn = Drawn(book, look)
            return drawn.pictures.getOrPut(minute) { picture(minute, book, look) }
        }

        internal fun picture(minute: Long, book: DialBook?, look: Dial.Look): ByteArray {
            val bitmap = Bitmap.createBitmap(Dial.SIZE.toInt(), Dial.SIZE.toInt(), Bitmap.Config.ARGB_8888)
            Dial.draw(Canvas(bitmap), minute, minute, book, look)
            // As small as looks the same as a larger one, for more pictures in an answer.
            return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 80, it) }.toByteArray()
        }
    }
}

class BigPicture : DialPicture(copies = 1) {
    override fun wrap(picture: Icon, tap: PendingIntent?): ComplicationData =
        PhotoImageComplicationData.Builder(picture, words).setTapAction(tap).build()
}

class SmallPicture : DialPicture(copies = 2) {
    override fun wrap(picture: Icon, tap: PendingIntent?): ComplicationData =
        SmallImageComplicationData.Builder(SmallImage.Builder(picture, SmallImageType.PHOTO).setAmbientImage(picture).build(), words).setTapAction(tap).build()
}
