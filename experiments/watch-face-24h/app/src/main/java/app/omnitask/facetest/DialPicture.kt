package app.omnitask.facetest

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.Icon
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
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Hands the face the dial as a picture. Each answer carries the next pictures too, so the dial keeps up even when
 * the watch is asleep and does not ask again on time.
 */
abstract class DialPicture(private val mark: String, private val copies: Int) : SuspendingTimelineComplicationDataSourceService() {
    protected abstract fun wrap(picture: Icon, tap: PendingIntent?): ComplicationData

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        wrap(icon(picture(SampleDay.minuteOf(LocalDateTime.of(2026, 12, 24, 14, 20)))), null)

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationDataTimeline = withContext(Dispatchers.Default) {
        val asked = SystemClock.elapsedRealtime()
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.now().withSecond(0).withNano(0)
        val first = now.minusMinutes(now.minute % STEP)
        val tap = PendingIntent.getActivity(this@DialPicture, 0, Intent(this@DialPicture, DialActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val entries = ArrayList<TimelineEntry>()
        var bytes = 0
        var last: ByteArray? = null
        for (i in 0 until MOST) {
            // The watch gives up on an answer after about 20 seconds, so a slow moment sends fewer pictures, not none.
            if (entries.isNotEmpty() && SystemClock.elapsedRealtime() - asked > ENOUGH_MS) break
            val start = first.plusMinutes(i * STEP)
            val picture = picture(SampleDay.minuteOf(start))
            // One answer has to fit in one message between apps, which holds a little under 1 MB.
            if (bytes + picture.size * copies > ROOM) break
            bytes += picture.size * copies
            entries += TimelineEntry(TimeInterval(start.atZone(zone).toInstant(), start.plusMinutes(STEP).atZone(zone).toInstant()), wrap(icon(picture), tap))
            last = picture
        }
        Log.i("FaceTest", "$mark: ${entries.size} pictures, $bytes bytes, from $first, took ${SystemClock.elapsedRealtime() - asked} ms")
        // The fallback must be its own object: one that is also in the list would contain itself when it is sent.
        ComplicationDataTimeline(wrap(icon(checkNotNull(last) { "one picture is over $ROOM bytes" }), tap), entries)
    }

    private fun icon(picture: ByteArray) = Icon.createWithData(picture, 0, picture.size)

    private fun picture(minute: Long): ByteArray {
        val bitmap = Bitmap.createBitmap(Dial.SIZE.toInt(), Dial.SIZE.toInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        Dial.draw(canvas, minute)
        // Tells the two ways of sending the picture apart on a photo of the watch.
        canvas.drawText(mark, 225f, 309f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 16f; textAlign = Paint.Align.CENTER })
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 85, it) }.toByteArray()
    }

    protected val words = PlainComplicationText.Builder("ตารางวันนี้").build()

    private companion object {
        const val STEP = 5L
        const val MOST = 36
        const val ROOM = 450_000
        const val ENOUGH_MS = 4_000L
    }
}

class BigPicture : DialPicture("1", copies = 1) {
    override fun wrap(picture: Icon, tap: PendingIntent?): ComplicationData =
        PhotoImageComplicationData.Builder(picture, words).setTapAction(tap).build()
}

class SmallPicture : DialPicture("2", copies = 2) {
    override fun wrap(picture: Icon, tap: PendingIntent?): ComplicationData =
        SmallImageComplicationData.Builder(SmallImage.Builder(picture, SmallImageType.PHOTO).setAmbientImage(picture).build(), words).setTapAction(tap).build()
}
