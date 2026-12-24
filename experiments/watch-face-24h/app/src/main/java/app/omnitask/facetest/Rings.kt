package app.omnitask.facetest

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.PhotoImageComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageComplicationData
import androidx.wear.watchface.complications.data.SmallImageType
import androidx.wear.watchface.complications.data.WeightedElementsComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.SuspendingTimelineComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.TimeInterval
import androidx.wear.watchface.complications.datasource.TimelineEntry
import java.time.LocalDate

private fun words(s: String) = PlainComplicationText.Builder(s).build()

/** The day's events as arcs on a 24-hour ring, midnight at the top. */
private fun ringPicture(size: Int, thickness: Float, outlined: Boolean): Icon {
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val inset = thickness / 2 + 2
    val box = RectF(inset, inset, size - inset, size - inset)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
    }
    val hollow = Paint(paint).apply { color = Color.BLACK }
    SampleDay.events.forEach { e ->
        val start = e.startMinute / 4f - 90f
        val sweep = (e.endMinute - e.startMinute) / 4f
        paint.strokeWidth = thickness
        canvas.drawArc(box, start, sweep, false, paint)
        if (outlined) {
            hollow.strokeWidth = thickness - 6
            canvas.drawArc(box, start + 1.2f, sweep - 2.4f, false, hollow)
        }
    }
    return Icon.createWithBitmap(bitmap)
}

/** Ring A: one large picture, hollow to keep the Standby screen dim. The format's documentation advises against showing this type in ambient mode. */
class PhotoRing : SuspendingComplicationDataSourceService() {
    private fun data() = PhotoImageComplicationData.Builder(ringPicture(450, 24f, outlined = true), words("วง A")).build()
    override fun getPreviewData(type: ComplicationType): ComplicationData? = data()
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? = data()
}

/** Ring B: a small picture with its own ambient version, hollow, so a photo of the watch tells which one is used. */
class SmallRing : SuspendingComplicationDataSourceService() {
    private fun data() = SmallImageComplicationData.Builder(
        SmallImage.Builder(ringPicture(360, 24f, outlined = false), SmallImageType.PHOTO)
            .setAmbientImage(ringPicture(360, 24f, outlined = true))
            .build(),
        words("วง B"),
    ).build()

    override fun getPreviewData(type: ComplicationType): ComplicationData? = data()
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? = data()
}

/**
 * Ring C: the watch face itself draws the arcs, from numbers. A complication carries at most 7 pieces, so the
 * day is two half rings. The running event is white, the others grey, and the timeline moves the white on.
 */
abstract class HalfRing(private val from: Int, private val to: Int) : SuspendingTimelineComplicationDataSourceService() {
    private fun at(minute: Int): WeightedElementsComplicationData {
        val pieces = mutableListOf<WeightedElementsComplicationData.Element>()
        fun add(until: Int, since: Int, color: Int) {
            if (until > since) pieces += WeightedElementsComplicationData.Element((until - since).toFloat(), color)
        }
        var cursor = from
        SampleDay.events.filter { it.endMinute > from && it.startMinute < to }.forEach { e ->
            val start = maxOf(e.startMinute, from)
            val end = minOf(e.endMinute, to)
            add(start, cursor, EMPTY)
            add(end, start, if (e == SampleDay.running(minute)) RUNNING else LATER)
            cursor = end
        }
        add(to, cursor, EMPTY)
        return WeightedElementsComplicationData.Builder(pieces, words("วง C")).setText(words("C")).build()
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? = at(from)
    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationDataTimeline =
        dayTimeline { _, minute -> at(minute) }

    private companion object {
        const val RUNNING = Color.WHITE
        val LATER = Color.rgb(0x8A, 0x8A, 0x8A)
        val EMPTY = Color.BLACK
    }
}

class MorningRing : HalfRing(0, SampleDay.MINUTES / 2)

class EveningRing : HalfRing(SampleDay.MINUTES / 2, SampleDay.MINUTES)

/** One entry per stretch between two boundaries, today and tomorrow; the watch swaps them without waking the app. */
internal fun dayTimeline(data: (LocalDate, Int) -> ComplicationData): ComplicationDataTimeline {
    val today = LocalDate.now()
    val entries = listOf(today, today.plusDays(1)).flatMap { day ->
        SampleDay.boundaries.zipWithNext { a, b ->
            TimelineEntry(TimeInterval(SampleDay.at(day, a), SampleDay.at(day, b)), data(day, a))
        }
    }
    val now = java.time.LocalTime.now()
    return ComplicationDataTimeline(data(today, now.hour * 60 + now.minute), entries)
}
