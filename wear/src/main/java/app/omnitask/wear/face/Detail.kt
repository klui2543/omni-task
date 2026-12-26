package app.omnitask.wear.face

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import java.util.Locale

/**
 * One event over the whole screen: a ring that empties with the time left, the countdown, its name, times and
 * place, and what comes after it; an arrow at the bottom when there is more to read below. Drawn on the same 450 by 450 canvas as [Dial].
 */
object Detail {
    private const val C = Dial.SIZE / 2
    private const val RING = 205f
    private const val WIDE = 340f
    private val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)

    /** What the countdown counts, its value, and how much of the ring is left (null when the event is not running). */
    class Status(val words: String, val time: String, val left: Float?)

    fun status(event: Event, now: Long): Status = when {
        now < event.start -> Status("เริ่มในอีก", length(event.start - now), null)
        now < event.end -> Status("เหลือ", length(event.end - now), (event.end - now).toFloat() / (event.end - event.start))
        else -> Status("จบแล้ว", length(now - event.end), null)
    }

    private fun length(minutes: Long): String {
        val rest = "${minutes % 1440 / 60}:%02d".format(Locale.ROOT, minutes % 60)
        return if (minutes < 1440) rest else "${minutes / 1440} วัน $rest"
    }

    fun times(event: Event): String = if (event.end > event.start) Dial.span(event) else Dial.clock(event.start)

    private fun next(event: Event, after: Event): String {
        val sameDay = Math.floorDiv(event.start, 1440L) == Math.floorDiv(after.start, 1440L)
        return "ถัดไป ${if (sameDay) "" else Dial.day(after.start) + " "}${Dial.clock(after.start)} ${after.title}"
    }

    fun draw(canvas: Canvas, event: Event, after: Event?, now: Long, mono: Boolean, more: Boolean = false) {
        val status = status(event, now)
        val tone = if (mono) 0xFFB0B0B0.toInt() else event.tone
        canvas.drawCircle(C, C, C, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK })
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 22f; strokeCap = Paint.Cap.ROUND }
        canvas.drawCircle(C, C, RING, ring.apply { color = tone and 0x47FFFFFF })
        if (status.left != null) canvas.drawArc(C - RING, C - RING, C + RING, C + RING, -90f, 360f * status.left, false, ring.apply { color = tone })

        canvas.line(status.words, 118f, 25f, .75f, 260f)
        canvas.line(status.time, 192f, 82f, 1f, 330f, bold)
        // A long name takes a second line, and what is under it moves down.
        val name = paint(38f, 1f, bold)
        if (name.measureText(event.title) > WIDE) name.textSize = 30f
        val long = name.measureText(event.title) > WIDE
        if (long) canvas.words(event.title, 206f, WIDE, name.apply { textSize = 28f }, 2) else canvas.drawText(event.title, C, 248f, name)
        val down = if (long) 19f else 0f
        canvas.line(times(event), 287f + down, 27f, 1f, WIDE)
        canvas.line(event.place, 321f + down, 22f, .7f, 310f)
        if (after != null) canvas.line(next(event, after), 374f, 20f, .7f, 240f)
        if (more) {
            val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = 0xFFB0B0B8.toInt() }
            canvas.drawPath(Path().apply { moveTo(C - 12, 391f); lineTo(C, 402f); lineTo(C + 12, 391f) }, arrow)
        }
    }

    private fun paint(size: Float, alpha: Float, face: Typeface = Typeface.DEFAULT) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb((alpha * 255).toInt(), 255, 255, 255)
        textSize = size
        textAlign = Paint.Align.CENTER
        typeface = face
    }

    private fun Canvas.line(words: String, y: Float, size: Float, alpha: Float, room: Float, face: Typeface = Typeface.DEFAULT) {
        val paint = paint(size, alpha, face)
        val wide = paint.measureText(words)
        if (wide > room && face !== bold) return words(words, y + paint.ascent(), room, paint, 1)
        if (wide > room) paint.textSize = size * room / wide
        drawText(words, C, y, paint)
    }

    /** Words in the middle from [top] down, cut with dots after [lines] lines, because the round screen has no more room. */
    private fun Canvas.words(words: String, top: Float, room: Float, paint: TextPaint, lines: Int) {
        paint.textAlign = Paint.Align.LEFT
        save()
        translate(C - room / 2, top)
        StaticLayout.Builder.obtain(words, 0, words.length, paint, room.toInt())
            .setAlignment(Layout.Alignment.ALIGN_CENTER).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false)
            .build().draw(this)
        restore()
    }
}
