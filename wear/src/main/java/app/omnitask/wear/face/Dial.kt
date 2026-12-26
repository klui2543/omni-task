package app.omnitask.wear.face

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
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * The 12-hour dial on a 450 by 450 canvas: two hours back, ten hours ahead (owner's pick, 2026-12-26: the look of
 * Sectograph on the owner's own watch, drawn anew; the sizes come from photos of that watch). The watch face shows it
 * as a picture under the hands and the clock it draws itself (wear/face/make_face.py); [DialActivity] has it draw those
 * too, with [Look.hands].
 */
object Dial {
    const val SIZE = 450f
    const val HUB = 76f

    /** The way back to now, under the middle, while another time is looked at. */
    const val BACK_Y = 116f
    const val BACK_R = 42f

    /** A reminder's blue, an Omni task with a time, until another colour is picked on the phone. */
    const val TASK = app.omnitask.model.WatchDial.TASK

    private const val C = SIZE / 2
    private const val OUT = 214f
    private const val BAND = 186f
    private const val BACK = 120L
    private const val AHEAD = 600L
    private const val LINE_ROOM = 10L
    private const val FINGER_ROOM = 20L
    private const val RED = 0xFFFF1F4B.toInt()
    private const val NAME = 22f
    /** The phone's colours for free time and for the time the partner is free too. */
    private const val FREE = 0xFF7FAE93.toInt()
    private const val BOTH = 0xFFE29BB0.toInt()
    private const val BUSY = 0xFFC65F86.toInt()

    /** Where the partner's line is, and how far out a tap is one on it whatever is drawn there. */
    private const val PARTNER = 92f
    private const val PARTNER_ROOM = 112f

    private const val GREY = 0xFF5C5C5C.toInt()

    /** The longest name on a line that still leaves some of the line to see. */
    private const val LINE_NAME = 108f

    /** With tabs of all-day events outside the rim, the rest of the dial makes room for them. */
    private const val WITH_TABS = .957f
    private const val MOST_TABS = 12

    private val regular = Typeface.DEFAULT
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val bold = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    private val thai = Locale.forLanguageTag("th")

    /**
     * How the dial is drawn. [mono]: without colours. [hands]: the hands and the clock too, with a grip on the hour hand,
     * which is the time looked at. [second]: 0 to 59, or null for no tick. [battery]: percent, or null when unknown.
     */
    data class Look(val mono: Boolean = false, val hands: Boolean = false, val second: Int? = null, val battery: Int? = null)

    private fun mod(a: Float, b: Float) = ((a % b) + b) % b
    private fun degrees(minute: Long) = Math.floorMod(minute, 720L) * .5f

    /** How far [a] is clockwise from [b], from -180 to 180. */
    private fun apart(a: Float, b: Float) = mod(a - b + 180, 360f) - 180
    private fun x(r: Float, deg: Float) = C + r * sin(Math.toRadians(deg.toDouble())).toFloat()
    private fun y(r: Float, deg: Float) = C - r * cos(Math.toRadians(deg.toDouble())).toFloat()

    private fun white(alpha: Float) = Color.argb((alpha * 255).toInt(), 255, 255, 255)
    private fun black(alpha: Float) = Color.argb((alpha * 255).toInt(), 0, 0, 0)
    private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private fun stroke(color: Int, width: Float, dash: FloatArray? = null) = fill(color).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        if (dash != null) pathEffect = DashPathEffect(dash, 0f)
    }

    private fun words(size: Float, color: Int, face: Typeface = regular) = fill(color).apply {
        textSize = size
        textAlign = Paint.Align.CENTER
        typeface = face
    }

    fun clock(minute: Long): String = Math.floorMod(minute, 1440L).let { "${it / 60}:%02d".format(Locale.ROOT, it % 60) }
    fun span(event: Event): String = "${clock(event.start)} - ${if (Math.floorMod(event.end, 1440L) == 0L) "24:00" else clock(event.end)}"
    private fun length(minutes: Long) = "${minutes / 60}:%02d".format(Locale.ROOT, minutes % 60)
    fun day(minute: Long): String = LocalDate.ofEpochDay(Math.floorDiv(minute, 1440L)).let {
        "${it.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())} ${it.dayOfMonth}"
    }

    // ---- What is on a dial showing one time ----

    /** An event as a slice. [lane]: 0 for the outer half and 1 for the inner half, where two are at the same time. */
    private class Slice(val event: Event, val from: Long, val to: Long, val lane: Int?) {
        val inner get() = if (lane == 0) 147f else HUB
        val outer get() = if (lane == 1) 144f else OUT
        fun covers(r: Float) = lane == null || (r >= 145.5f) == (lane == 0)
    }

    private class Scene(book: DialBook?, val shown: Long) {
        val from = shown - BACK
        val end = shown + AHEAD
        val slices: List<Slice>

        /** Events with no room beside the two that share their time. */
        val hidden: List<Event>

        /** Reminders and events too short for a slice. */
        val lines: List<Event>
        val next: Event?
        val tabs: List<WholeDay>

        val scale: Float

        init {
            val seen = book?.between(from, end).orEmpty()
            val wide = seen.filter { !it.isLine && it.end > from + 6 && it.start < end - 10 }
            // Only when something not over yet finds no lane do the ones that are over give theirs up.
            val placed = laned(wide).takeIf { (_, left) -> left.none { it.end > shown } } ?: laned(wide.sortedBy { it.end <= shown })
            slices = placed.first
            hidden = placed.second.sortedBy { it.start }
            lines = seen.filter { it.isLine && middle(it) in from + 13..end - 16 }
            next = book?.events?.firstOrNull { it.start > shown && !it.task }
            val day = Math.floorDiv(shown, 1440L)
            tabs = book?.wholeDays.orEmpty().filter { day in it.first..it.last }.take(MOST_TABS)
            scale = if (tabs.isEmpty()) 1f else WITH_TABS
        }

        /** The [events] as slices, each in the first lane it fits, and those that fit in none. */
        private fun laned(events: List<Event>): Pair<List<Slice>, List<Event>> {
            val left = ArrayList<Event>()
            val lanes = List(2) { ArrayList<Event>() }
            val slices = events.mapNotNull { e ->
                fun meets(o: Event) = o !== e && o.start < e.end && e.start < o.end
                fun slice(lane: Int?) = Slice(e, max(e.start, from), min(e.end, end), lane)
                if (events.none(::meets)) return@mapNotNull slice(null)
                val lane = lanes.indexOfFirst { it.none(::meets) }
                if (lane < 0) { left += e; return@mapNotNull null }
                lanes[lane] += e
                slice(lane)
            }
            return slices to left
        }

        fun running(e: Event) = shown >= e.start && shown < e.end
    }

    private fun middle(e: Event) = (e.start + e.end) / 2

    /** What is drawn at [deg] (clockwise from the top) and [distance] from the middle on a dial showing [shown]. A line or a thin slice gets some room for the finger. */
    fun at(deg: Double, distance: Float, shown: Long, book: DialBook?): Event? {
        val scene = Scene(book, shown)
        val r = distance / scene.scale
        val minute = scene.from + Math.floorMod((deg * 2).roundToLong() - scene.from, 720L)
        scene.lines.filter { abs(minute - middle(it)) <= LINE_ROOM }.minByOrNull { abs(minute - middle(it)) }?.let { return it }
        val here = scene.slices.filter { it.covers(r) }
        return (here.firstOrNull { minute >= it.from && minute < it.to }
            ?: here.filter { minute in it.from - FINGER_ROOM..it.to + FINGER_ROOM }.minByOrNull { min(abs(minute - it.from), abs(minute - it.to)) })?.event
    }

    /** How much smaller than usual everything inside the rim is, with [book]'s all-day events of that day outside it. */
    fun scale(shown: Long, book: DialBook?): Float = Scene(book, shown).scale

    // ---- Shapes ----

    private fun box(r: Float) = RectF(C - r, C - r, C + r, C + r)

    private fun Canvas.ray(from: Float, to: Float, deg: Float, paint: Paint) = drawLine(x(from, deg), y(from, deg), x(to, deg), y(to, deg), paint)

    /** A ray with round ends that reach exactly from [from] to [to]. */
    private fun Canvas.bar(from: Float, to: Float, deg: Float, color: Int, width: Float) =
        ray(from + width / 2, to - width / 2, deg, stroke(color, width).apply { strokeCap = Paint.Cap.ROUND })

    private fun Canvas.arc(r: Float, from: Float, sweep: Float, color: Int, width: Float) {
        if (sweep > 0) drawArc(box(r), from - 90, sweep, false, stroke(color, width))
    }

    private fun sector(inner: Float, outer: Float, from: Float, sweep: Float) = Path().apply {
        arcTo(box(outer), from - 90, sweep, true)
        arcTo(box(inner), from - 90 + sweep, -sweep, false)
        close()
    }

    private fun rounded(inner: Float, outer: Float, from: Float, sweep: Float, corner: Float) = Path().apply {
        val a = min(Math.toDegrees((corner / outer).toDouble()).toFloat(), sweep / 2)
        val b = min(Math.toDegrees((corner / inner).toDouble()).toFloat(), sweep / 2)
        val to = from + sweep
        arcTo(box(outer), from + a - 90, sweep - 2 * a, true)
        quadTo(x(outer, to), y(outer, to), x(outer - corner, to), y(outer - corner, to))
        lineTo(x(inner + corner, to), y(inner + corner, to))
        quadTo(x(inner, to), y(inner, to), x(inner, to - b), y(inner, to - b))
        arcTo(box(inner), to - b - 90, -(sweep - 2 * b), false)
        quadTo(x(inner, from), y(inner, from), x(inner + corner, from), y(inner + corner, from))
        lineTo(x(outer - corner, from), y(outer - corner, from))
        quadTo(x(outer, from), y(outer, from), x(outer, from + a), y(outer, from + a))
        close()
    }

    // ---- Words ----

    /** [text] in letters as a reader counts them: Thai marks stay with their consonant. */
    private fun letters(text: String): List<String> = kept(letters, text) { pieces(text, BreakIterator.getCharacterInstance(thai)) }

    /** [text] where a line may break; Thai has no spaces to go by. */
    private fun parts(text: String): List<String> = kept(parts, text) { pieces(text, BreakIterator.getLineInstance(thai)) }

    // Taking text apart is slow, and a turning dial draws the same words many times a second.
    private val letters = ConcurrentHashMap<String, List<String>>()
    private val parts = ConcurrentHashMap<String, List<String>>()

    private fun kept(all: ConcurrentHashMap<String, List<String>>, text: String, take: () -> List<String>): List<String> {
        if (all.size > 500) all.clear()
        return all.getOrPut(text, take)
    }

    private fun pieces(text: String, breaks: BreakIterator): List<String> {
        breaks.setText(text)
        val out = ArrayList<String>()
        var from = breaks.first()
        while (true) {
            val to = breaks.next()
            if (to == BreakIterator.DONE) return out
            out += text.substring(from, to)
            from = to
        }
    }

    /** [text], or as many whole words of it as fit in [room], or of its letters when not even one word does. */
    internal fun cut(text: String, room: Float, paint: Paint): String {
        if (paint.measureText(text) <= room) return text
        for (pieces in listOf(parts(text), letters(text))) {
            for (n in pieces.size - 1 downTo 1) {
                val shorter = pieces.take(n).joinToString("").trim()
                if (shorter.isNotEmpty() && paint.measureText(shorter) <= room) return shorter
            }
        }
        return ""
    }

    /** [text] on two lines as even as its words allow, the second cut to fit; null when it is one word. */
    internal fun twoLines(text: String, room: Float, paint: Paint): Pair<String, String>? {
        val words = parts(text)
        val ways = (1 until words.size).map { words.take(it).joinToString("").trim() to words.drop(it).joinToString("").trim() }
            .filter { it.first.isNotEmpty() && it.second.isNotEmpty() }
        fun wide(way: Pair<String, String>) = max(paint.measureText(way.first), paint.measureText(way.second))
        val best = ways.minByOrNull(::wide) ?: return null
        if (wide(best) <= room) return best
        val full = ways.lastOrNull { paint.measureText(it.first) <= room } ?: ways.first()
        return cut(full.first, room, paint) to cut(full.second, room, paint)
    }

    /** Words along the rim, a letter at a time, turned so that the bottom half is not upside down. */
    private fun Canvas.along(text: String, r: Float, deg: Float, paint: Paint) {
        val low = mod(deg, 360f) > 92 && mod(deg, 360f) < 268
        val letters = letters(text)
        val wide = letters.map(paint::measureText)
        val up = -(paint.ascent() + paint.descent()) / 2
        var at = -wide.sum() / 2
        for ((letter, w) in letters.zip(wide)) {
            val here = deg + (if (low) -1 else 1) * Math.toDegrees(((at + w / 2) / r).toDouble()).toFloat()
            save()
            translate(x(r, here), y(r, here))
            rotate(here + if (low) 180 else 0)
            drawText(letter, 0f, up, paint)
            restore()
            at += w
        }
    }

    /** Along the rim within [sweep] degrees: smaller, and then cut, when it is too long. */
    private fun Canvas.curved(text: String, r: Float, deg: Float, sweep: Float, paint: Paint) {
        val room = Math.toRadians(sweep.toDouble()).toFloat() * r - 8
        while (paint.textSize > 17 && paint.measureText(text) > room) paint.textSize -= 1
        along(cut(text, room, paint), r, deg, paint)
    }

    /** Moves the canvas so that text drawn at 0, 0 is centred on a ray, never upside down. [sixUp]: which way it reads at 6 and 12 o'clock. */
    private inline fun Canvas.onRay(r: Float, deg: Float, sixUp: Boolean = true, draw: Canvas.() -> Unit) {
        val mid = mod(deg, 360f)
        save()
        translate(x(r, mid), y(r, mid))
        rotate(mid - 90 + if (mid > 180 || (sixUp && (mid == 180f || mid < 2))) 180 else 0)
        draw()
        restore()
    }

    // ---- The dial ----

    /** Draws the dial for [shown] when it is [now]; the two are the same on the watch face. Null [book]: the phone has not sent a schedule. */
    fun draw(canvas: Canvas, now: Long, shown: Long, book: DialBook?, look: Look) {
        val scene = Scene(book?.takeIf { it.knows(shown) }, shown)
        val turned = shown != now
        canvas.drawCircle(C, C, C, fill(Color.BLACK))
        tabs(canvas, scene, look.mono)
        canvas.save()
        canvas.scale(scene.scale, scene.scale, C, C)
        canvas.drawCircle(C, C, 194f, fill(0xFF0C0B10.toInt()))
        for (i in 0 until 60) if (i % 5 == 0) canvas.bar(202.5f, 213.5f, i * 6f, Color.WHITE, 4.6f) else canvas.bar(206f, 211.5f, i * 6f, Color.WHITE, 3.4f)
        spokes(canvas, scene)
        if (book != null && book.knows(shown)) free(canvas, scene, turned) else canvas.curved(WAITING, 150f, 0f, 170f, words(NAME, white(.8f)))
        // Only where the owner looks closer: the face itself stays as it was picked.
        if (look.hands && book != null && book.knows(shown)) open(canvas, scene, book, now, look.mono)
        for (slice in scene.slices) slice(canvas, scene, slice, look.mono, turned)
        for (event in scene.hidden) more(canvas, scene, event)
        lines(canvas, scene, look.mono)
        if (look.hands) hands(canvas, shown)
        // Under the face's own tick, so only here.
        if (look.second != null) canvas.bar(176f, 203f, look.second * 6f, RED, 5f)
        hub(canvas, scene, Math.floorDiv(now, 1440L), look)
        if (look.hands) time(canvas, shown, turned)
        if (turned) back(canvas, look.mono)
        canvas.restore()
    }

    private fun spokes(canvas: Canvas, scene: Scene) {
        fun taken(deg: Float) = scene.lines.any { abs(apart(deg, degrees(middle(it)))) < 4 } ||
            scene.slices.any { mod(deg - degrees(it.from) + 2, 360f) < (it.to - it.from) * .5f + 4 }
        val edge = degrees(scene.from)
        for (i in 0 until 12) if (!taken(i * 30f) && abs(apart(i * 30f, edge)) > 3) canvas.ray(85f, 182f, i * 30f, stroke(white(.2f), 1.5f))
        canvas.ray(HUB, 194f, edge, stroke(white(.8f), 1.8f, floatArrayOf(3.5f, 3.5f)))
    }

    /** Free time is told once: from the time looked at to what comes next. */
    private fun free(canvas: Canvas, scene: Scene, turned: Boolean) {
        if (scene.slices.any { scene.running(it.event) } || scene.hidden.any(scene::running)) return
        val start = (scene.slices.map { it.event.start } + scene.lines.map { it.start }).filter { it > scene.shown }.minOrNull() ?: return
        val gap = start - scene.shown
        if (gap < 20) return
        val sweep = gap * .5f
        val from = degrees(scene.shown)
        val color = white(.24f)
        if (sweep < 30) return canvas.arc(138f, from + 1, sweep - 2, color, 11f)
        val mid = from + sweep / 2
        canvas.arc(138f, from + 2, sweep / 2 - 13, color, 11f)
        canvas.arc(138f, mid + 11, sweep / 2 - 12, color, 11f)
        canvas.along(length(gap), if (turned && underBack(mid)) 168f else 138f, mid, words(21f, Color.WHITE))
    }

    /**
     * Lines round the middle for the time that is still free, and further out the partner's in it (owner's picks, 2026-12-26:
     * "เส้นบนวงเวลา", "มีนัดแฟนบนเส้น"): thick when the partner is free too, dashed while that is not known, and thin when not.
     */
    private fun open(canvas: Canvas, scene: Scene, book: DialBook, now: Long, mono: Boolean) {
        fun line(all: List<Stretch>, r: Float, paint: Paint) = all.forEach {
            val from = max(it.from, max(scene.from, now))
            val sweep = (min(it.to, scene.end) - from) * .5f - 2
            if (sweep > 0) canvas.drawArc(box(r), degrees(from) + 1 - 90, sweep, false, paint)
        }
        val together = if (mono) Color.WHITE else BOTH
        line(book.free, 81f, stroke(if (mono) 0xFF8A8A8A.toInt() else FREE, 8f))
        line(book.both, PARTNER, stroke(together, 8f))
        line(book.maybe, PARTNER, stroke(together, 8f, floatArrayOf(6f, 5f)))
        line(book.busy, PARTNER, stroke(if (mono) 0xFFB0B0B0.toInt() else BUSY, 3.5f))
    }

    /**
     * The day (since 1970) whose line of the partner's is at [deg] and [distance]. The finger may land anywhere from the
     * middle out where nothing else is ([at]), and has the line's own width to itself, but for a slice drawn over it: an
     * event that takes none of the owner's time.
     */
    fun partner(deg: Double, distance: Float, shown: Long, book: DialBook?, now: Long): Long? {
        if (book == null || !book.knows(shown)) return null
        val scene = Scene(book, shown)
        val minute = scene.from + Math.floorMod((deg * 2).roundToLong() - scene.from, 720L)
        if (minute < now || listOf(book.both, book.maybe, book.busy).none { all -> all.any { minute >= it.from && minute < it.to } }) return null
        if (scene.slices.any { it.covers(PARTNER) && minute >= it.from && minute < it.to }) return null
        return if (distance / scene.scale <= PARTNER_ROOM || at(deg, distance, shown, book) == null) Math.floorDiv(minute, 1440L) else null
    }

    /** Whether the way back to now would cover what is at [deg]. */
    private fun underBack(deg: Float) = abs(apart(deg, 180f)) < 24

    private fun slice(canvas: Canvas, scene: Scene, slice: Slice, mono: Boolean, turned: Boolean) {
        val event = slice.event
        val long = slice.to - slice.from
        val live = scene.running(event)
        val near = live || event.start == scene.next?.start
        val from = degrees(slice.from) + .4f
        val sweep = long * .5f - .8f
        fun ink(alpha: Float, far: Float) = if (mono && live) black(alpha) else white(if (mono && !near) far else alpha)

        val shape = rounded(slice.inner, slice.outer, from, sweep, 6f)
        canvas.save()
        canvas.clipPath(shape)
        canvas.drawPath(shape, fill(if (!mono) event.tone else if (live) 0xFFEDEDED.toInt() else if (near) 0xFF707070.toInt() else 0xFF262626.toInt()))
        if (slice.lane != 1) canvas.drawPath(sector(BAND, OUT, from, sweep), fill(if (mono) black(.14f) else 0x66000028))
        if (live && scene.shown > slice.from) canvas.drawPath(sector(slice.inner, slice.outer, from, (scene.shown - slice.from) * .5f), fill(black(.42f)))
        canvas.restore()

        // Words keep to the part still to come when that is the larger one, and off the lines that cross the slice.
        val left = if (live) slice.to - scene.shown else long
        val part = if (!live) slice.from to slice.to else if (left >= long / 2f) scene.shown to slice.to else slice.from to scene.shown
        val stops = listOf(part.first) + scene.lines.map(::middle).filter { it > part.first && it < part.second } + part.second
        val (a, b) = stops.zipWithNext().maxBy { it.second - it.first }.let { (p, q) -> (if (p == part.first) p else p + 8) to (if (q == part.second) q else q - 8) }
        val room = (b - a) * .5f
        if (room <= 0) return
        val mid = degrees(a) + room / 2

        if (slice.lane != null) {
            val outer = slice.lane == 0
            // A time that does not fit is left out: cut short it would be another time.
            val start = words(if (outer) NAME else 17f, ink(.9f, .5f))
            val r = if (outer) 200f else 99f
            if (Math.toDegrees((start.measureText(clock(event.start)) / r).toDouble()) <= room) canvas.along(clock(event.start), r, mid, start)
            canvas.curved(event.title, if (outer) 166f else 126f, mid, room, words(20f, ink(1f, .68f)))
            return
        }
        val under = turned && underBack(mid)
        if (b - a >= 40) canvas.along(if (b - a >= 80) span(event) else clock(event.start), 200f, mid, words(NAME, ink(.95f, .5f)))
        val told = left >= 75 && !under && event.end <= scene.end && scene.lines.none { abs(slice.to - 14 - middle(it)) < 20 }
        if (told) {
            val color = if (mono && !live) white(.35f) else black(.4f)
            canvas.arc(179f, degrees(slice.to - left) + 1, left * .5f - 12, color, 3f)
            canvas.onRay(165f, degrees(slice.to) - 7) { drawText(length(left), 0f, 6f, words(17f, color)) }
        }
        if (under) canvas.curved(event.title, 166f, mid, room, words(20f, ink(1f, .68f)))
        else name(canvas, event.title, mid, room, if (told) 176f else 182f, ink(1f, .68f))
    }

    /** Every name has one size, along its slice. A long one takes two lines where the slice is wide enough, and is cut where it is not. */
    private fun name(canvas: Canvas, title: String, deg: Float, sweep: Float, outer: Float, color: Int) {
        val slope = tan(Math.toRadians(min(sweep / 2, 62f).toDouble())).toFloat()
        // Where words that high fit between the slice's sides, from the middle out.
        fun near(lines: Int, size: Float) = max(HUB + 4, ((if (lines == 1) .86f else 2.1f) * size / 2 + 1) / slope)
        fun far(lines: Int, size: Float) = ((if (lines == 1) .86f else 2.1f) * size / 2).let { sqrt((outer - 2) * (outer - 2) - it * it) }
        var size = NAME
        while (size > 13 && far(1, size) - near(1, size) < 44) size -= 1
        var room = far(1, size) - near(1, size)
        if (room < 30) return
        val paint = words(size, color)
        val two = far(2, size) - near(2, size)
        val pair = if (paint.measureText(title) > room && two >= 48) twoLines(title, two, paint) else null
        if (pair != null) room = two
        val lines = if (pair != null) listOf(pair.first, pair.second) else listOf(cut(title, room, paint))
        val count = lines.size
        val half = lines.maxOf(paint::measureText) / 2
        val r = min(far(count, size) - half, max(near(count, size) + half, 136f))
        canvas.onRay(r, deg, sixUp = false) { lines.forEachIndexed { i, line -> drawText(line, 0f, size * (.3f + (i - (count - 1) / 2f) * 1.2f), paint) } }
    }

    /** A third event at the same time has no lane left: a mark says there is more. A tap on either of the two and the bezel lead to it. */
    private fun more(canvas: Canvas, scene: Scene, event: Event) {
        // Those that start close to each other share one mark.
        val group = scene.hidden.filter { abs(it.start - event.start) < 50 }
        if (group.first() !== event) return
        val deg = degrees((max(event.start, scene.from + 14) + 14).coerceAtMost(scene.end - 14))
        canvas.drawCircle(x(145.5f, deg), y(145.5f, deg), 14f, fill(Color.BLACK))
        canvas.drawText("+${group.size}", x(145.5f, deg), y(145.5f, deg) + 6, words(17f, Color.WHITE))
    }

    /** A reminder or a very short event: a line at its time, broken by its name. Names that would run into each other become one with a count. */
    private fun lines(canvas: Canvas, scene: Scene, mono: Boolean) {
        val groups = ArrayList<MutableList<Event>>()
        for (e in scene.lines) groups.lastOrNull()?.takeIf { middle(e) - middle(it.first()) < 18 }?.add(e) ?: groups.add(mutableListOf(e))
        for (group in groups) group(canvas, scene, group, mono)
    }

    private fun group(canvas: Canvas, scene: Scene, group: List<Event>, mono: Boolean) {
        fun over(e: Event) = max(e.end, e.start + 1) <= scene.shown
        fun color(e: Event) = when {
            !mono -> if (e.task) e.color else e.tone
            e.task -> 0xFFD0D0D0.toInt()
            scene.running(e) -> 0xFFEDEDED.toInt()
            e.start == scene.next?.start -> 0xFFB5B5B5.toInt()
            else -> 0xFF7A7A7A.toInt()
        }.let { if (over(e)) it and 0x73FFFFFF else it }

        val named = group.firstOrNull { !over(it) } ?: group.first()
        val count = if (group.size > 1) " +${group.size - 1}" else ""
        val paint = words(NAME, color(named))
        val text = cut(named.title, LINE_NAME - paint.measureText(count), paint) + count
        val half = paint.measureText(text) / 2
        val r = max(HUB + 10 + half, min(200 - half, 144f))
        // On a slice the line and its name need an edge to stand out from the slice's colour.
        fun crosses(e: Event) = scene.slices.any { middle(e) in it.from..it.to }
        for (e in group) {
            val deg = degrees(middle(e))
            for ((from, to) in listOf(HUB to r - half - 4, r + half + 4 to 213f)) {
                if (to <= from) continue
                if (crosses(e)) canvas.ray(from, to, deg, stroke(Color.BLACK, 9f))
                canvas.ray(from, to, deg, stroke(color(e), 4.5f))
            }
        }
        val crossed = crosses(named)
        canvas.onRay(r, degrees(middle(named)) + if (crossed) 0f else shift(scene, named)) {
            if (crossed) drawText(text, 0f, NAME * .3f, words(NAME, Color.BLACK).apply { style = Paint.Style.STROKE; strokeWidth = 7f; strokeJoin = Paint.Join.ROUND })
            drawText(text, 0f, NAME * .3f, paint)
        }
    }

    /** How far the name moves off its line, no more than it must, when a slice starts or ends right beside it. */
    private fun shift(scene: Scene, event: Event): Float {
        val deg = degrees(middle(event))
        val high = scene.slices.map { apart(degrees(it.from), deg) }.filter { it >= 0 }.minOrNull() ?: 99f
        val low = scene.slices.map { apart(degrees(it.to), deg) }.filter { it <= 0 }.maxOrNull() ?: -99f
        val need = 6f
        return when {
            high < need && low < high - 2 * need -> high - need
            low > -need && high > low + 2 * need -> low + need
            else -> 0f
        }
    }

    /**
     * Tabs outside the rim, one for each all-day event of the day looked at, an hour mark wide each, from 12 o'clock on
     * (owner, 2026-12-26). The dark start of a tab is the part of the event that is over.
     */
    private fun tabs(canvas: Canvas, scene: Scene, mono: Boolean) {
        scene.tabs.forEachIndexed { i, e ->
            tab(canvas, i, e.title, if (mono) GREY else e.tone, ((scene.shown - e.first * 1440f) / ((e.last + 1 - e.first) * 1440f)).coerceIn(0f, 1f))
        }
    }

    private fun tab(canvas: Canvas, place: Int, name: String, color: Int, over: Float) {
        val from = place * 30 + .15f
        val sweep = 29.7f
        val shape = rounded(205f, 224f, from, sweep, 4f)
        canvas.save()
        canvas.clipPath(shape)
        canvas.drawPath(shape, fill(color))
        if (over > 0) canvas.drawPath(sector(204f, 225f, from - 1, 1 + over * sweep), fill(black(.4f)))
        canvas.restore()
        val room = Math.toRadians(sweep - 4.0).toFloat() * 213
        val paint = words(16f, Color.WHITE)
        while (paint.textSize > 14 && paint.measureText(name) > room) paint.textSize -= 1
        canvas.along(cut(name, room, paint), 214.5f, from + sweep / 2, paint)
    }

    /** The hour hand is the time looked at, with a grip on its end; the minute hand is away. */
    private fun hands(canvas: Canvas, shown: Long) {
        val deg = degrees(shown)
        canvas.ray(144f, 162f, deg, stroke(RED and 0x66FFFFFF, 10f, floatArrayOf(3.5f, 3.5f)))
        canvas.bar(HUB - 6, 143f, deg, RED, 10.5f)
        canvas.drawCircle(x(177f, deg), y(177f, deg), 17f, fill(RED))
    }

    private fun hub(canvas: Canvas, scene: Scene, today: Long, look: Look) {
        canvas.drawCircle(C, C, HUB - 1.5f, fill(Color.BLACK))
        val paint = words(14f, Color.WHITE, medium)
        fun wide(text: String) = Math.toDegrees((paint.measureText(text) / 61).toDouble()).toFloat()
        fun notch(deg: Float) = canvas.ray(56f, 68f, deg, stroke(Color.WHITE, 3f))
        // The white ring is the part of the day looked at that the dial shows; the next day starts empty, with its name.
        val day = Math.floorDiv(scene.shown, 1440L)
        val start = max(scene.from, day * 1440)
        val stop = min(scene.end, (day + 1) * 1440)
        val whole = stop - start >= 720
        val from = degrees(start)
        var skip = 0f
        if (day != today) {
            val word = word(day - today)
            canvas.along(word, 61f, from + 5 + wide(word) / 2, paint)
            skip = wide(word) + 9
        }
        canvas.arc(60f, from + skip, (if (whole) 360f else (stop - start) * .5f) - skip, Color.WHITE, 8.5f)
        if (!whole || day == today) notch(from)
        if (stop < scene.end) {
            notch(0f)
            val word = word(day + 1 - today)
            if ((scene.end - stop) * .5f > wide(word) + 18) {
                canvas.along(word, 61f, 5 + wide(word) / 2, paint)
                val deg = 12 + wide(word)
                canvas.save()
                canvas.translate(x(61f, deg), y(61f, deg))
                canvas.rotate(deg)
                canvas.drawPath(Path().apply { moveTo(-4f, -5f); lineTo(5f, 0f); lineTo(-4f, 5f); close() }, fill(Color.WHITE))
                canvas.restore()
            }
        }
        // The watch's battery, from 12 o'clock back.
        if (look.battery != null) canvas.arc(49f, -look.battery * 3.6f, look.battery * 3.6f, if (look.mono) 0xFF8A8A8A.toInt() else RED, 4.5f)
    }

    private fun word(days: Long) = when (days) {
        0L -> "TODAY"
        1L -> "TMRW"
        -1L -> "YDAY"
        else -> if (days > 0) "IN $days DAYS" else "${-days} DAYS AGO"
    }

    private fun time(canvas: Canvas, shown: Long, turned: Boolean) {
        canvas.drawText(clock(shown).padStart(5, '0'), C, 227f, words(28f, Color.WHITE, bold))
        canvas.drawText(day(shown).let { if (turned) it.lowercase() else it }, C, 249f, words(21f, Color.WHITE, medium))
    }

    /** A clock with an arrow running backwards (owner, 2026-12-26: "the rewind clock to back to today time"). */
    private fun back(canvas: Canvas, mono: Boolean) {
        val y = C + BACK_Y
        val r = 25f
        canvas.drawCircle(C, y, BACK_R, fill(if (mono) 0xB8282828.toInt() else 0xB80C346E.toInt()))
        canvas.drawArc(RectF(C - r, y - r, C + r, y + r), 180f, 309.6f, false, stroke(Color.WHITE, 6.5f))
        canvas.drawPath(Path().apply { moveTo(C - r - 11, y - 1); lineTo(C - r + 11, y - 1); lineTo(C - r, y + 12); close() }, fill(Color.WHITE))
        val hand = stroke(Color.WHITE, 5.5f).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        canvas.drawPath(Path().apply { moveTo(C, y - 12); lineTo(C, y + 1); lineTo(C + 9, y + 6) }, hand)
    }

    /** Whether a finger [dx], [dy] from the middle of the screen is on the way back to now. */
    fun onBack(dx: Float, dy: Float, scale: Float) = hypot(dx, dy - BACK_Y * scale) <= BACK_R * scale + 4

    /** Said by a dial that knows nothing about the time looked at, so that it does not read as free. */
    const val WAITING = "รอตารางจาก Omni บนมือถือ"
}
