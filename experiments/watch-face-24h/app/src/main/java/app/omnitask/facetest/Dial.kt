package app.omnitask.facetest

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import java.text.BreakIterator
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * The 12-hour dial, on a 450 by 450 canvas: two hours back, ten hours ahead, the running and next events in full
 * colour and the rest dimmed. Around the middle, a ring that empties with the time left of the running event.
 * The watch face shows it as a picture under its own clock and hands; [DialActivity]
 * draws the same dial itself, with [scrub], because there the hand is the time being looked at.
 */
object Dial {
    const val SIZE = 450f
    const val HUB = 66f
    private const val RING = 57f
    private const val C = SIZE / 2
    private const val BACK = 120L
    private const val AHEAD = 600L
    private const val LINE_ROOM = 10L
    private const val FINGER_ROOM = 20L
    private const val RED = 0xFFFF2348.toInt()
    private const val AMBER = 0xFFFFB52E.toInt()
    private const val BLUE = 0xFF59B8EA.toInt()

    /** A shorter event has no room for its name: a pin with its first letter stands on it instead. */
    private const val SHORT = 16L
    private val thai = Locale.forLanguageTag("th")

    private val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    private fun degrees(minute: Long) = Math.floorMod(minute, 720L) * 0.5f
    private fun x(r: Float, deg: Float) = C + r * sin(Math.toRadians(deg.toDouble())).toFloat()
    private fun y(r: Float, deg: Float) = C - r * cos(Math.toRadians(deg.toDouble())).toFloat()

    private fun white(alpha: Float) = Color.argb((alpha * 255).toInt(), 255, 255, 255)
    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private fun stroke(color: Int, width: Float, dash: FloatArray? = null) = fill(color).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        if (dash != null) pathEffect = DashPathEffect(dash, 0f)
    }

    fun clock(minute: Long): String = Math.floorMod(minute, 1440L).let { "${it / 60}:%02d".format(Locale.ROOT, it % 60) }
    fun span(event: Event): String = "${clock(event.start)} - ${if (Math.floorMod(event.end, 1440L) == 0L) "24:00" else clock(event.end)}"
    private fun length(minutes: Long) = "${minutes / 60}:%02d".format(Locale.ROOT, minutes % 60)
    fun day(minute: Long): String = LocalDate.ofEpochDay(Math.floorDiv(minute, 1440L)).let {
        "${it.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())} ${it.dayOfMonth}"
    }

    private fun Canvas.ray(from: Float, to: Float, deg: Float, paint: Paint) =
        drawLine(x(from, deg), y(from, deg), x(to, deg), y(to, deg), paint)

    private fun box(r: Float) = RectF(C - r, C - r, C + r, C + r)

    private fun Canvas.arc(r: Float, from: Float, sweep: Float, paint: Paint) {
        if (sweep > 0) drawArc(box(r), from - 90, sweep, false, paint)
    }

    private fun sector(inner: Float, outer: Float, from: Float, sweep: Float) = Path().apply {
        arcTo(box(outer), from - 90, sweep, true)
        arcTo(box(inner), from - 90 + sweep, -sweep, false)
        close()
    }

    /** Words along the rim, turned so that the bottom half is not upside down. */
    private fun Canvas.curved(words: String, r: Float, deg: Float, size: Float, color: Int, face: Typeface = Typeface.DEFAULT) {
        val mid = ((deg % 360) + 360) % 360
        val low = mid in 92f..268f
        val path = Path()
        if (low) path.addArc(box(r + size * .35f), mid - 90 + 60, -120f) else path.addArc(box(r - size * .35f), mid - 90 - 60, 120f)
        drawTextOnPath(words, path, 0f, 0f, fill(color).apply { textSize = size; textAlign = Paint.Align.CENTER; typeface = face })
    }

    /** Words along a ray, never upside down, with an edge that keeps them readable on top of lines. */
    private fun Canvas.radial(words: String, r: Float, deg: Float, size: Float, color: Int, face: Typeface, edge: Int = 0, room: Float = 0f) {
        val mid = ((deg % 360) + 360) % 360
        val paint = fill(color).apply { textSize = size; textAlign = Paint.Align.CENTER; typeface = face }
        val wide = paint.measureText(words)
        if (room > 0 && wide > room) paint.textSize = size * room / wide
        save()
        translate(x(r, mid), y(r, mid))
        rotate(mid - 90 + if (mid > 180) 180 else 0)
        if (edge != 0) drawText(words, 0f, size * .33f, Paint(paint).apply { style = Paint.Style.STROKE; strokeWidth = 6f; this.color = edge; strokeJoin = Paint.Join.ROUND })
        drawText(words, 0f, size * .33f, paint)
        restore()
    }

    /** The events with room enough to be drawn on a dial showing [shown], and the reminders. */
    private fun blocks(shown: Long) = SampleDay.items(shown - BACK, shown + AHEAD)
        .filter { it.end > it.start && it.end > shown - BACK + 6 && it.start < shown + AHEAD - 10 }
    private fun lines(shown: Long) = SampleDay.items(shown - BACK, shown + AHEAD)
        .filter { it.end == it.start && it.start in shown - BACK + 13..shown + AHEAD - 16 }

    /** What is drawn at [deg] (clockwise from the top) on a dial showing [shown]. A thin line or block gets some room for the finger. */
    fun at(deg: Double, shown: Long): Event? {
        val from = shown - BACK
        val minute = from + Math.floorMod((deg * 2).roundToLong() - from, 720L)
        val seen = lines(shown) + blocks(shown)
        fun near(room: Long) = seen.filter { minute in it.start - room..it.end + room }
        return near(LINE_ROOM).filter { it.start == it.end }.minByOrNull { abs(minute - it.start) }
            ?: seen.lastOrNull { minute >= it.start && minute < it.end }
            ?: near(FINGER_ROOM).minByOrNull { min(abs(minute - it.start), abs(minute - it.end)) }
    }

    /** A long name in two parts of about the same length, cut between words (Thai has no spaces to go by); null when it is one word. */
    internal fun halves(name: String): Pair<String, String>? {
        val words = BreakIterator.getLineInstance(thai).apply { setText(name) }
        val cut = generateSequence(words.next()) { words.next() }.takeWhile { it != BreakIterator.DONE }
            .filter { it < name.length }.minByOrNull { abs(it * 2 - name.length) } ?: return null
        return (name.substring(0, cut).trim() to name.substring(cut).trim()).takeIf { it.first.isNotEmpty() && it.second.isNotEmpty() }
    }

    /** The first letter of [name], past the vowels that Thai writes before it. */
    internal fun initial(name: String): String {
        val letters = name.codePoints().toArray()
        val first = letters.firstOrNull { Character.isLetterOrDigit(it) && it !in 0x0E40..0x0E44 } ?: letters.firstOrNull() ?: return ""
        return String(Character.toChars(first))
    }

    private fun Canvas.twoLines(words: Pair<String, String>, r: Float, deg: Float, size: Float, color: Int, face: Typeface, room: Float) {
        val mid = ((deg % 360) + 360) % 360
        val paint = fill(color).apply { textSize = size; textAlign = Paint.Align.CENTER; typeface = face }
        val wide = max(paint.measureText(words.first), paint.measureText(words.second))
        if (wide > room) paint.textSize = size * room / wide
        save()
        translate(x(r, mid), y(r, mid))
        rotate(mid - 90 + if (mid > 180) 180 else 0)
        drawText(words.first, 0f, paint.textSize * -.3f, paint)
        drawText(words.second, 0f, paint.textSize * .95f, paint)
        restore()
    }

    private fun pin(canvas: Canvas, event: Event, deg: Float, bright: Boolean) {
        val x = x(203f, deg)
        val y = y(203f, deg)
        canvas.drawCircle(x, y, 20f, fill(Color.BLACK))
        canvas.drawCircle(x, y, 17f, fill(if (bright) event.tone else event.tone and 0x73FFFFFF))
        canvas.drawText(initial(event.title), x, y + 8, fill(white(if (bright) 1f else .6f)).apply { textSize = 22f; textAlign = Paint.Align.CENTER; typeface = bold })
    }

    fun draw(canvas: Canvas, now: Long, shown: Long = now, scrub: Boolean = false) = with(canvas) {
        val from = shown - BACK
        val end = shown + AHEAD
        val all = SampleDay.events(from, end)
        val running = all.firstOrNull { shown >= it.start && shown < it.end }?.start
        val next = all.filter { it.start > shown }.minOfOrNull { it.start }
        val seen = blocks(shown)
        val lines = lines(shown).map { it.start }

        drawCircle(C, C, C, fill(Color.BLACK))
        for (i in 0 until 60) ray(if (i % 5 == 0) 208f else 216f, 221f, i * 6f, stroke(white(if (i % 5 == 0) 1f else .45f), if (i % 5 == 0) 3f else 1.5f))
        for (hour in Math.floorDiv(from, 60L) + 1..Math.floorDiv(end - 1, 60L)) {
            val at = hour * 60
            if (seen.any { at >= max(it.start, from) - 12 && at <= min(it.end, end) + 12 }) continue
            ray(HUB + 6, 118f, degrees(at), stroke(white(.16f), 1.5f))
            if (lines.any { abs(at - it) <= 18 } || abs(at - shown) <= 14 || at - from <= 12 || end - at <= 12) continue
            val name = Math.floorMod(hour, 12L).let { if (it == 0L) 12 else it }.toString()
            drawText(name, x(178f, degrees(at)), y(178f, degrees(at)) + 9, fill(white(if (at < shown) .45f else .9f)).apply { textSize = 25f; textAlign = Paint.Align.CENTER; typeface = medium })
        }
        ray(HUB, 194f, degrees(from), stroke(white(.6f), 1.5f, floatArrayOf(7f, 5f)))

        free(this, shown, end, seen, lines)
        for (at in lines) {
            val color = if (at < shown) BLUE and 0x66FFFFFF else BLUE
            ray(HUB, 92f, degrees(at), stroke(color, 3f))
            ray(190f, 222f, degrees(at), stroke(color, 3f))
        }
        for (event in seen) block(this, event, from, end, shown, event.start == running, event.start == running || event.start == next)
        if (scrub) hands(this, now, shown, from, end)
        // Names last, so that neither a hand nor a line crosses them out.
        for (at in lines) radial(SampleDay.REMINDER, 141f, degrees(at), 25f, if (at < shown) BLUE and 0x66FFFFFF else BLUE, medium, Color.BLACK)
        for (event in seen) name(this, event, from, end, shown, event.start == running, event.start == running || event.start == next)
        if (scrub) hub(this, shown) else ring(this, all.firstOrNull { it.start == running }, shown)
    }

    /** Grey arcs over the free time between events: how long it is and, smaller, how long until it ends. */
    private fun free(canvas: Canvas, shown: Long, end: Long, seen: List<Event>, lines: List<Long>) {
        val busy = (seen.filter { it.end > shown }.map { max(it.start, shown) to min(it.end, end) } +
            lines.filter { it > shown }.map { it to it } + (end to end)).sortedWith(compareBy({ it.first }, { it.second }))
        var free = shown
        for ((start, stop) in busy) {
            val gap = start - free
            if (gap >= 8) {
                val a = degrees(free)
                val sweep = gap * .5f
                val paint = stroke(white(.22f), 9f)
                if (start == end || gap < 40) {
                    canvas.arc(140f, a + 1, sweep - 2, paint)
                } else {
                    canvas.arc(140f, a + 1, sweep / 2 - 9.5f, paint)
                    canvas.arc(140f, a + sweep / 2 + 8.5f, sweep / 2 - 9.5f, paint)
                    canvas.curved(length(gap), 145f, a + sweep / 2, 19f, white(.95f))
                    if (free != shown) canvas.curved(length(start - shown), 124f, a + sweep / 2, 14f, white(.6f))
                }
            }
            free = max(free, stop)
        }
    }

    private fun block(canvas: Canvas, event: Event, from: Long, end: Long, shown: Long, running: Boolean, bright: Boolean) {
        val start = max(event.start, from)
        val stop = min(event.end, end)
        val long = stop - start
        val shape = sector(HUB, 222f, degrees(start) + .3f, long * .5f - .6f)
        canvas.drawPath(shape, fill(if (bright) event.tone else event.tone and 0x4DFFFFFF))
        canvas.drawPath(shape, stroke(Color.BLACK, 2f))
        canvas.drawPath(sector(194f, 222f, degrees(start) + .3f, long * .5f - .6f), fill(0x66000000))
        if (running && shown - start > 3) canvas.drawPath(sector(HUB, 222f, degrees(start) + .3f, (shown - start) * .5f), fill(0x80000000.toInt()))

        // Only the name is bright; times and lengths stay close to the colour under them.
        // The rim says when: start to end if it fits in the part still to come, otherwise only the start.
        val left = if (running) stop - shown else long
        val both = left >= 90
        val middle = when {
            !running || (left < 45 && shown - start < 45) -> (start + stop) / 2
            left >= 45 -> (shown + stop) / 2
            else -> (start + shown) / 2
        }
        if (both || long >= 26) {
            val words = if (both) span(event) else clock(event.start)
            canvas.curved(words, 208f, degrees(middle), if (both) 21f else 19f, white(if (bright) .66f else .38f))
        }
        if (event.end > shown && event.end <= end && left >= 55) {
            val big = left >= 75
            canvas.arc(183f, degrees(stop - left) + 3.5f, left * .5f - if (big) 15.5f else 14.5f, stroke(0x4D000000, 4f))
            canvas.curved(length(left), 181f, degrees(stop) - 6, if (big) 18f else 15f, if (bright) 0x8C000000.toInt() else white(.3f), medium)
        }
    }

    private fun name(canvas: Canvas, event: Event, from: Long, end: Long, shown: Long, running: Boolean, bright: Boolean) {
        val start = max(event.start, from)
        val stop = min(event.end, end)
        if (event.end - event.start < SHORT) return pin(canvas, event, degrees((start + stop) / 2), bright)
        if (stop - start < SHORT) return
        val left = if (running) stop - shown else stop - start
        val at = when {
            !running -> (start + stop) / 2
            left >= 34 -> (shown + stop) / 2
            else -> shown + 17
        }
        val big = left >= 75
        val color = white(if (bright) 1f else .6f)
        val face = if (running) bold else medium
        val halves = if (left >= 55 && fill(color).apply { textSize = 34f; typeface = face }.measureText(event.title) > 125) halves(event.title) else null
        if (halves != null) {
            return if (big) canvas.twoLines(halves, 124f, degrees(at), 31f, color, face, room = 104f)
            else canvas.twoLines(halves, 131f, degrees(at), 22f, color, face, room = 78f)
        }
        canvas.radial(
            event.title, if (big) 122f else 127f, degrees(at), if (big) 34f else if (stop - start >= 50) 29f else 23f,
            color, face, if (left < 50) 0x8C000000.toInt() else 0, room = 104f,
        )
    }

    private fun hands(canvas: Canvas, now: Long, shown: Long, from: Long, end: Long) {
        if (now != shown && now > from && now < end) {
            canvas.ray(HUB, 216f, degrees(now), stroke(RED, 3f, floatArrayOf(3f, 7f)))
            canvas.drawCircle(x(214f, degrees(now)), y(214f, degrees(now)), 8f, fill(Color.BLACK))
            canvas.drawCircle(x(214f, degrees(now)), y(214f, degrees(now)), 8f, stroke(RED, 4f))
        }
        val deg = degrees(shown)
        canvas.ray(HUB, 150f, deg, stroke(Color.BLACK, 13f))
        canvas.ray(150f, 216f, deg, stroke(Color.BLACK, 8f))
        canvas.ray(HUB, 150f, deg, stroke(AMBER, 7f))
        canvas.ray(153f, 212f, deg, stroke(AMBER, 4f, floatArrayOf(8f, 6f)))
        canvas.drawCircle(x(214f, deg), y(214f, deg), 11.5f, fill(Color.BLACK))
        canvas.drawCircle(x(214f, deg), y(214f, deg), 8.5f, fill(AMBER))
    }

    private fun ring(canvas: Canvas, running: Event?, shown: Long) {
        canvas.drawCircle(C, C, HUB, fill(Color.BLACK))
        if (running == null) return canvas.drawCircle(C, C, RING, stroke(Color.WHITE, 6f))
        canvas.drawCircle(C, C, RING, stroke(running.tone and 0x73FFFFFF, 6f))
        val left = 360f * (running.end - shown) / (running.end - running.start)
        canvas.arc(RING, 0f, left, stroke(running.tone, 8f).apply { strokeCap = Paint.Cap.ROUND })
    }

    private fun hub(canvas: Canvas, shown: Long) {
        canvas.drawCircle(C, C, HUB, fill(Color.BLACK))
        canvas.drawCircle(C, C, 59f, fill(AMBER))
        val paint = fill(Color.BLACK).apply { textAlign = Paint.Align.CENTER; typeface = bold; textSize = 36f }
        canvas.drawText(clock(shown).padStart(5, '0'), C, 229f, paint)
        canvas.drawText(day(shown), C, 256f, Paint(paint).apply { typeface = medium; textSize = 20f })
    }
}
