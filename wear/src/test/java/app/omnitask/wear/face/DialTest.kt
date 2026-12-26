package app.omnitask.wear.face

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import app.omnitask.model.WatchDial
import app.omnitask.model.WatchFree
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import kotlin.math.cos
import kotlin.math.sin
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws the dial with Android's own graphics, and taps and turns it like the owner. Pictures land in build/dial. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w227dp-h227dp-round-watch-xhdpi")
class DialTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    // Friday 25 December 2026, as in the mock the owner picked.
    private val friday = LocalDate.of(2026, 12, 25).toEpochDay()
    private fun at(day: Int, minute: Int) = (friday + day) * DialBook.DAY + minute
    private fun event(day: Int, name: String, from: Int, to: Int, color: Int) = Event(name, at(day, from), at(day, to), color)
    private fun task(day: Int, name: String, minute: Int) = Event(name, at(day, minute), at(day, minute), Dial.TASK, task = true)
    private fun book(events: List<Event>, days: List<WholeDay> = emptyList()) = DialBook(at(-7, 0), at(31, 0), events, days)

    private val blue = 0xFF0B8FF0.toInt()
    private val green = 0xFF33A852.toInt()
    private val orange = 0xFFF4611E.toInt()
    private val purple = 0xFF9A3FC0.toInt()
    private val teal = 0xFF12A59A.toInt()
    private val pink = 0xFFE0559A.toInt()

    private val week = book(
        listOf(
            event(0, "งานคลินิก", 510, 720, blue), event(0, "โทรหาแม่", 780, 785, teal), event(0, "ประชุมกรรมการยา", 840, 930, purple), event(0, "ออกวิ่ง", 1050, 1110, orange),
            event(1, "ซื้อของ", 600, 690, green), event(1, "มื้อเย็น", 1080, 1170, orange), event(2, "นัดเพื่อน", 780, 900, pink), event(2, "ซักผ้า", 840, 930, teal),
            event(3, "เวรเช้า", 480, 750, blue), event(3, "I-19 รอบ", 990, 1290, blue), event(4, "เวรดึก", 0, 480, purple),
            task(0, "อาบน้ำ", 1140), task(1, "อาบน้ำ", 1320), task(2, "อาบน้ำ", 1320),
        ),
        listOf(
            WholeDay("วันคริสต์มาส", friday, friday, green), WholeDay("เที่ยวหัวหิน", friday + 1, friday + 2, orange),
            WholeDay("วันเกิดแม่", friday + 3, friday + 3, pink), WholeDay("ประชุมวิชาการ OBGYN in Practice", friday + 3, friday + 5, blue),
        ),
    )

    private fun drawn(now: Long, shown: Long, book: DialBook?, look: Dial.Look): Bitmap =
        Bitmap.createBitmap(450, 450, Bitmap.Config.ARGB_8888).also { Dial.draw(Canvas(it), now, shown, book, look) }

    private fun save(name: String, now: Long, book: DialBook?, shown: Long = now, look: Dial.Look = Dial.Look(battery = 64)) {
        val bitmap = drawn(now, shown, book, look)
        // The second place is where the build keeps pictures to look at, as AgendaTest does.
        for ((folder, file) in listOf("build/dial" to name, "../app/build/widget-shots" to "watch-dial-$name")) {
            File(folder).apply { mkdirs() }.resolve("$file.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun lines(vararg of: Pair<Int, Int>) = of.map { (a, b) -> Stretch(at(0, a), at(0, b)) }

    /** As in the mock the owner picked: what is free, with the partner, perhaps with the partner, and with the partner busy. */
    private val known = DialBook(week.from, week.until, week.events, week.wholeDays, lines(720 to 840, 930 to 1050, 1110 to 1440), lines(990 to 1050), lines(1110 to 1170, 1230 to 1440), lines(720 to 840, 930 to 990, 1170 to 1230))

    private val turning = Dial.Look(hands = true, second = 28, battery = 22)

    @Test fun drawsTheMomentsOfTheMock() {
        save("p1", at(0, 1280), book(listOf(task(1, "อาบน้ำนอน", 0))), look = Dial.Look(battery = 41))
        save("p2", at(1, 158), book(listOf(event(3, "I-19 รอบ", 990, 1290, blue))), at(3, 901), turning)
        save("work", at(0, 625), week)
        save("work-mono", at(0, 625), week, look = Dial.Look(mono = true, battery = 64))
        save("overlap", at(0, 625), week, at(2, 750), turning)
        save("monday", at(0, 625), week, at(3, 901), turning)
        save("none", at(0, 625), null)
        save("free", at(0, 625), known, at(0, 625), turning)
        save("free-mono", at(0, 625), known, at(0, 625), turning.copy(mono = true))
        save("face-free", at(0, 625), known)
        save("face-free-mono", at(0, 625), known, look = Dial.Look(mono = true, battery = 64))
        // The night before a late shift: free until midnight, while the next event is further on.
        save("face-night", at(0, 1293), DialBook(week.from, week.until, listOf(event(1, "เวรดึก", 150, 510, blue)), emptyList(), lines(1080 to 1440), lines(1080 to 1440)))
    }

    @Test fun theFaceHasTheSameLinesAsTheDialThatTurns() {
        val now = at(0, 625)
        // Where each kind of line is, away from the hands: free, perhaps with the partner, with the partner, and the partner busy.
        for (look in listOf(Dial.Look(), Dial.Look(mono = true))) {
            val face = drawn(now, now, known, look)
            val turns = drawn(now, now, known, look.copy(hands = true))
            val without = drawn(now, now, week, look)
            for ((minute, r) in listOf(960 to 81f, 1116 to 92f, 1020 to 92f, 1200 to 92f)) {
                val a = Math.toRadians(minute * .5 - 90)
                // With an all-day event the dial is drawn a little smaller.
                val x = (225 + r * .957 * cos(a)).toInt()
                val y = (225 + r * .957 * sin(a)).toInt()
                assertEquals("$minute at $r", turns.getPixel(x, y), face.getPixel(x, y))
                assertNotEquals("$minute at $r", without.getPixel(x, y), face.getPixel(x, y))
            }
        }
    }

    @Test fun drawsAFullerDayThanTheMock() {
        val full = book(
            listOf(
                event(0, "เวรเช้า", 480, 960, blue), event(0, "ประชุมกรรมการยา", 600, 690, purple), event(0, "ตรวจคลังยา", 630, 720, green), event(0, "นัดหมอฟัน", 660, 750, pink),
                event(0, "ออกวิ่ง", 1050, 1110, orange), event(0, "มื้อเย็นกับเพื่อนที่ร้านใหม่", 1110, 1200, 0xFFF6BF26.toInt()),
                task(0, "กินยา", 810), task(0, "ส่งรายงานความคลาดเคลื่อน", 1020), task(0, "รดน้ำต้นไม้", 1020), task(0, "โทรกลับ", 1025),
            ),
        )
        save("full", at(0, 700), full)
        save("full-turned", at(0, 500), full, at(0, 780), turning)
        save("shift", at(0, 500), book(listOf(event(0, "เวรเช้า", 480, 960, blue), task(0, "กินยา", 720), task(0, "ส่งรายงาน", 810))))
        save("shift-mono", at(0, 500), book(listOf(event(0, "เวรเช้า", 480, 960, blue), task(0, "กินยา", 720))), look = Dial.Look(mono = true))
        // Nothing here may fail to draw: every quarter of an hour of the days, at every look.
        for (b in listOf(full, week)) for (i in 0 until 5 * 96) drawn(at(0, 0), at(0, i * 15), b, Dial.Look(mono = i % 2 == 0, hands = i % 3 == 0))
    }

    @Test fun anUnknownTimeIsNotShownAsFree() {
        val now = at(0, 625)
        // Past what the phone sent, the dial says that it waits, as it does with nothing sent at all.
        assertTrue(drawn(at(40, 0), at(40, 0), week, Dial.Look()).sameAs(drawn(at(40, 0), at(40, 0), null, Dial.Look())))
        assertFalse(drawn(now, now, book(emptyList()), Dial.Look()).sameAs(drawn(now, now, null, Dial.Look())))
    }

    @Test fun whiteWordsShowOnEveryColour() {
        for (color in listOf(0xFFF6BF26, 0xFFFFFFFF, 0xFF7AE7BF, 0xFF0B8FF0, 0xFF616161).map { it.toInt() }) {
            val tone = Event("", 0, 60, color).tone
            assertTrue("%x".format(color), androidx.core.graphics.ColorUtils.calculateContrast(Color.WHITE, tone) >= 2.9)
        }
        assertEquals("a colour that is dark enough stays", blue, Event("", 0, 60, blue).tone)
    }

    @Test fun aNameIsCutAtAWord() {
        val paint = Paint().apply { textSize = 22f }
        assertEquals("ประชุม", Dial.cut("ประชุมกรรมการยา", paint.measureText("ประชุมกร"), paint))
        assertEquals("ออกวิ่ง", Dial.cut("ออกวิ่ง", 500f, paint))
        assertEquals("Meeting" to "tomorrow", Dial.twoLines("Meeting tomorrow", 500f, paint))
        assertNull(Dial.twoLines("Meeting", 10f, paint))
    }

    // ---- What a tap finds ----

    private fun found(minute: Int, r: Float, book: DialBook, shown: Long) = Dial.at(minute * .5, r, shown, book)?.title

    @Test fun aTapFindsWhatIsDrawnThere() {
        val now = at(0, 625)
        assertEquals("งานคลินิก", found(660, 130f, week, now))
        assertEquals("โทรหาแม่", found(780, 130f, week, now))
        assertEquals("อาบน้ำ", found(1140, 130f, week, now))
        assertNull(found(975, 130f, week, now))
        // Two at the same time: the earlier one is the outer half.
        assertEquals("นัดเพื่อน", found(870, 190f, week, at(2, 720)))
        assertEquals("ซักผ้า", found(870, 100f, week, at(2, 720)))
    }

    @Test fun aLineOfThePartnersIsFoundWhereNothingElseIs() {
        val now = at(0, 625)
        fun day(minute: Int, r: Float, n: Long = now) = Dial.partner(minute * .5, r, now, known, n)
        // Every kind of line, on it and further out.
        for (m in listOf(750, 960, 1020, 1200)) for (r in listOf(92f, 160f)) assertEquals("$m at $r", friday, day(m, r))
        // Not on the owner's own event, and a reminder keeps its place outside the line.
        assertNull(day(660, 92f))
        assertNull(day(870, 160f))
        assertEquals(friday, day(1140, 92f))
        assertNull(day(1140, 160f))
        assertNull("over", day(735, 92f, at(0, 800)))
        assertNull(Dial.partner(735 * .5, 92f, now, week, now))
        // An event that takes none of the owner's time covers the line, and is what a finger on it means.
        val covered = DialBook(known.from, known.until, known.events + event(0, "ไม่นับเวลา", 1180, 1290, pink), emptyList(), known.free, known.both, known.maybe, known.busy)
        assertEquals(friday, Dial.partner(1200 * .5, 92f, now, known, now))
        assertNull(Dial.partner(1200 * .5, 92f, now, covered, now))
        // Two of them side by side leave the inner half to one; the outer one alone is not over the line.
        val halves = DialBook(known.from, known.until, known.events + listOf(event(0, "นอก", 1120, 1200, pink), event(0, "ใน", 1180, 1290, teal)), emptyList(), known.free, known.both, known.maybe, known.busy)
        assertEquals(friday, Dial.partner(1150 * .5, 92f, now, halves, now))
        assertNull(Dial.partner(1210 * .5, 92f, now, halves, now))
        val days = ArrayList<Long>()
        val view = DialView(host(), { now }, { known }, onPartner = { days += it }, onOpen = { touched += it.title }, back = {}).apply { layout(0, 0, 450, 450) }
        val a = Math.toRadians(1020 * .5 - 90)
        tap(view, 225 + 95 * cos(a).toFloat(), 225 + 95 * sin(a).toFloat())
        assertEquals(listOf(friday), days)
        assertEquals(emptyList<String>(), touched)
    }

    @Test fun whatIsOverDoesNotHideWhatIsRunning() {
        val b = book(listOf(event(0, "เวร", 480, 960, blue), event(0, "จบแล้ว", 600, 690, purple), event(0, "กำลังทำ", 630, 720, green)))
        assertEquals("จบแล้ว", found(660, 100f, b, at(0, 620)))
        assertEquals("กำลังทำ", found(660, 100f, b, at(0, 700)))
    }

    @Test fun neverMoreThanTwoAtATimeHidesNothing() {
        val b = book(listOf(event(0, "ก", 480, 520, blue), event(0, "ข", 510, 550, purple), event(0, "ค", 540, 580, green), event(0, "ง", 570, 660, pink)))
        // The same places before and after the first ones end.
        for (now in listOf(485, 535, 575, 600)) for ((name, minute, r) in listOf(Triple("ก", 495, 190f), Triple("ข", 530, 100f), Triple("ค", 560, 190f), Triple("ง", 620, 100f))) {
            if (minute > now - 100) assertEquals("$name at $now", name, found(minute, r, b, at(0, now)))
        }
    }

    @Test fun theBezelGoesOverEveryEventTwinsToo() {
        val twin = event(0, "ประชุม", 540, 600, blue)
        val b = book(listOf(twin, twin.copy(), event(0, "พัก", 600, 660, green)))
        val second = b.beside(b.events[0], 1)
        assertSame(b.events[1], second)
        assertEquals("พัก", b.beside(second!!, 1)?.title)
        assertNull(b.beside(b.events[2], 1))
    }

    // ---- The screen ----

    private var minute = at(0, 625)
    private var left = 0
    private var lists = 0
    private val touched = ArrayList<String>()
    private val switches = ArrayList<Pair<Boolean, Boolean>>()

    @After fun over() { DialPicture.onSent = null }

    private fun host() = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()

    /** The screen as it is on the Friday of the mock at 10:25, opened a while ago unless [justOpened]. */
    private fun screen(book: DialBook? = week, justOpened: Boolean = false): DialView {
        SystemClock.setCurrentTimeMillis(100_000)
        val view = DialView(
            host(), { minute }, { book }, openedAt = if (justOpened) SystemClock.uptimeMillis() else SystemClock.uptimeMillis() - 5_000,
            onMono = { mono, andBack -> switches += mono to andBack }, onOpen = { touched += it.title }, onTodos = { lists++ },
        ) { left++ }
        // As in the activity, so that its delayed work runs.
        (view.context as android.app.Activity).setContentView(view)
        shadowOf(Looper.getMainLooper()).idle()
        view.layout(0, 0, 450, 450)
        return view
    }

    private fun send(view: View, action: Int, x: Float, y: Float) = SystemClock.uptimeMillis().let { t ->
        MotionEvent.obtain(t, t, action, x, y, 0).let { view.dispatchTouchEvent(it); it.recycle() }
    }

    private fun tap(view: View, x: Float, y: Float) {
        send(view, MotionEvent.ACTION_DOWN, x, y)
        send(view, MotionEvent.ACTION_UP, x, y)
    }

    private fun centre(view: View) = tap(view, 225f, 225f)
    private fun later(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)

    private fun drag(view: View, degrees: Int) {
        fun x(a: Int) = 225 + 158 * cos(Math.toRadians(a.toDouble())).toFloat()
        fun y(a: Int) = 225 + 158 * sin(Math.toRadians(a.toDouble())).toFloat()
        send(view, MotionEvent.ACTION_DOWN, x(0), y(0))
        val step = if (degrees > 0) 6 else -6
        for (i in 1..degrees / step) send(view, MotionEvent.ACTION_MOVE, x(i * step), y(i * step))
        send(view, MotionEvent.ACTION_UP, x(degrees), y(degrees))
    }

    private fun scroll(view: View, amount: Float) {
        val pointer = MotionEvent.PointerProperties().apply { id = 0 }
        val at = MotionEvent.PointerCoords().apply { setAxisValue(MotionEvent.AXIS_SCROLL, amount) }
        view.onGenericMotionEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_SCROLL, 1, arrayOf(pointer), arrayOf(at), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_ROTARY_ENCODER, 0))
    }

    private fun says(minute: Long) = "${Dial.day(minute)} ${Dial.clock(minute)}"

    @Test fun aQuarterTurnIsThreeHoursEitherWay() {
        val view = screen()
        drag(view, 90)
        assertEquals(says(at(0, 625 + 180)), view.contentDescription)
        drag(view, -180)
        assertEquals(says(at(0, 625 - 180)), view.contentDescription)
    }

    @Test fun aBezelClickIsAQuarterAndPartsAddUp() {
        val view = screen()
        scroll(view, -1f)
        assertEquals(says(at(0, 640)), view.contentDescription)
        repeat(4) { scroll(view, .25f) }
        assertEquals(says(at(0, 625)), view.contentDescription)
    }

    @Test fun theDialTurnsNoFurtherThanThePhoneTold() {
        val view = screen()
        repeat(40) { scroll(view, -96f) }
        assertEquals(says(at(30, 1439)), view.contentDescription)
        repeat(60) { scroll(view, 96f) }
        assertEquals(says(at(-7, 0)), view.contentDescription)
    }

    @Test fun theRewindButtonGoesBackToNow() {
        val view = screen(book(emptyList()))
        val under = 225 + Dial.BACK_Y
        // Not there while the dial shows now: the same place is just the dial.
        tap(view, 225f, under)
        assertEquals(says(at(0, 625)), view.contentDescription)
        drag(view, 180)
        assertEquals(says(at(0, 985)), view.contentDescription)
        tap(view, 225f, under)
        later(600)
        assertEquals(says(at(0, 625)), view.contentDescription)
        assertEquals(0, left)
    }

    @Test fun oneTapInTheMiddleOpensTheListAndTwoSwitchTheColours() {
        val view = screen()
        centre(view)
        assertEquals("it waits for a second tap", 0, lists)
        later(100)
        centre(view)
        later(1000)
        assertEquals(listOf(true to false), switches)
        assertEquals(0, lists)
        centre(view); later(100); centre(view)
        later(1000)
        assertEquals(listOf(true to false, false to false), switches)
        centre(view)
        later(1000)
        assertEquals(1, lists)
        assertEquals(0, left)
    }

    @Test fun anotherTouchTakesBackATapInTheMiddle() {
        val view = screen()
        val a = Math.toRadians(660 * .5 - 90)
        centre(view)
        tap(view, 225 + 130 * cos(a).toFloat(), 225 + 130 * sin(a).toFloat())
        later(1000)
        assertEquals(listOf("งานคลินิก") to 0, touched to lists)
        centre(view)
        swipe(view, 225f, 225f, 180f)
        later(1000)
        assertEquals(1 to 0, left to lists)
        assertEquals(emptyList<Any>(), switches)
        centre(view)
        scroll(view, -1f)
        later(1000)
        assertEquals(0, lists)
    }

    @Test fun aSecondTapMayLiftSlowly() {
        val view = screen()
        centre(view)
        later(200)
        send(view, MotionEvent.ACTION_DOWN, 225f, 225f)
        later(400)
        send(view, MotionEvent.ACTION_UP, 225f, 225f)
        later(1000)
        assertEquals(listOf(true to false) to 0, switches to lists)
    }

    @Test fun aTapRightAfterOpeningIsTheSecondOfTwoOnTheFace() {
        val view = screen(justOpened = true)
        later(200)
        centre(view)
        // A third is not a second pair.
        later(100); centre(view)
        later(1000)
        assertEquals(listOf(true to true), switches)
        assertEquals(0, lists)
    }

    @Test fun aTapElsewhereRightAfterOpeningChangesNoColours() {
        val view = screen(justOpened = true)
        later(200)
        tap(view, 225f, 30f)
        later(1000)
        assertEquals(emptyList<Any>(), switches)
    }

    @Test fun aTapOnAnEventOpensItAndTheDialStaysAsItWas() {
        val view = screen()
        val a = Math.toRadians(660 * .5 - 90)
        tap(view, 225 + 130 * cos(a).toFloat(), 225 + 130 * sin(a).toFloat())
        assertEquals(listOf("งานคลินิก"), touched)
        assertEquals(says(at(0, 625)), view.contentDescription)
    }

    @Test fun theCountdownSaysWhatIsLeft() {
        val e = week.events.first()
        assertEquals("เหลือ" to "1:35", Detail.status(e, at(0, 625)).let { it.words to it.time })
        assertEquals("เหลือ" to "1:05", Detail.status(e, at(0, 655)).let { it.words to it.time })
        assertEquals("เริ่มในอีก" to "2:05", Detail.status(week.beside(e, 1)!!, at(0, 655)).let { it.words to it.time })
    }

    private fun swipe(view: View, x: Float, y: Float, dx: Float, dy: Float = 0f) {
        send(view, MotionEvent.ACTION_DOWN, x, y)
        for (i in 1..10) send(view, MotionEvent.ACTION_MOVE, x + dx * i / 10, y + dy * i / 10)
        send(view, MotionEvent.ACTION_UP, x + dx, y + dy)
    }

    @Test fun aSwipeToTheRightGoesBackOneAndTurnsNothing() {
        val view = screen()
        // A short one, then one to the left: neither goes back.
        swipe(view, 20f, 225f, 90f)
        assertEquals(says(at(0, 625)), view.contentDescription)
        assertEquals(0, left)
        swipe(view, 20f, 225f, 250f, 30f)
        assertEquals(says(at(0, 625)), view.contentDescription)
        assertEquals(1, left)
        swipe(view, 225f, 225f, 180f)
        assertEquals(2, left)
    }

    @Test fun aDragAlongTheRingStillTurnsEvenToTheRight() {
        val view = screen()
        // Along the top to the right, and up from the left side.
        swipe(view, 150f, 85f, 150f)
        assertNotEquals(says(at(0, 625)), view.contentDescription)
        val turned = view.contentDescription
        swipe(view, 67f, 225f, 10f, -90f)
        assertNotEquals(turned, view.contentDescription)
        // Level at first, then up along the ring: no swipe after all.
        send(view, MotionEvent.ACTION_DOWN, 40f, 225f)
        send(view, MotionEvent.ACTION_MOVE, 80f, 225f)
        send(view, MotionEvent.ACTION_MOVE, 180f, 80f)
        send(view, MotionEvent.ACTION_UP, 225f, 60f)
        // The same, but let go level with where it began: over the top to the other side, it has turned.
        val before = view.contentDescription
        send(view, MotionEvent.ACTION_DOWN, 40f, 225f)
        for ((x, y) in listOf(80f to 225f, 120f to 100f, 225f to 45f, 330f to 85f, 405f to 225f)) send(view, MotionEvent.ACTION_MOVE, x, y)
        send(view, MotionEvent.ACTION_UP, 405f, 225f)
        assertNotEquals(before, view.contentDescription)
        assertEquals(0, left)
    }

    // ---- The activity and the store ----

    private fun zip(plan: WatchDial.Plan) = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(plan.render().encodeToByteArray()) } }.toByteArray()

    private fun plan(day: LocalDate, zone: ZoneId): WatchDial.Plan {
        fun ms(h: Int) = LocalDateTime.of(day, java.time.LocalTime.of(h, 0)).atZone(zone).toInstant().toEpochMilli()
        val d = day.toEpochDay().toInt()
        return WatchDial.Plan(d - 7, d + 31, listOf(WatchDial.Timed("ประชุม", ms(9), ms(10), blue, place = "ห้อง 2"), WatchDial.Timed("กินยา", ms(12), ms(12), task = true), WatchDial.Timed("โทร", ms(13), ms(13), green, task = true)), listOf(WatchDial.AllDay("หยุด", d, d, green)))
    }

    @Test fun whatThePhoneSentIsKeptAndReadOnThisClock() {
        assertNull(DialStore.book(context))
        val day = LocalDate.of(2026, 12, 25)
        DialStore.keep(context, zip(plan(day, ZoneId.systemDefault())))
        val book = DialStore.book(context)!!
        assertSame("read once", book, DialStore.book(context))
        assertEquals(listOf(Event("ประชุม", at(0, 540), at(0, 600), blue, place = "ห้อง 2"), task(0, "กินยา", 720), task(0, "โทร", 780).copy(color = green)), book.events)
        assertEquals(listOf(WholeDay("หยุด", friday, friday, green)), book.wholeDays)
        // Two hours east the same meeting is at 11, and the day off stays on its day.
        val here = ZoneId.of("Asia/Bangkok")
        val east = DialBook.of(plan(day, here), ZoneId.of("Asia/Tokyo"))
        assertEquals(at(0, 660), east.events.first().start)
        assertEquals(friday, east.wholeDays.single().first)
    }

    @Test fun anAnswerChangesTheLinesAtOnceAndIsKeptUntilThePhoneHasHeardOfIt() {
        val day = LocalDate.now().toEpochDay().toInt()
        val from = day * DialBook.DAY + 1110
        val stretch = LocalDate.now().atTime(18, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli().let { WatchFree.Stretch(it, it + 3_600_000) }
        fun sent(answered: Long) = zip(WatchDial.Plan(day - 7, day + 31, open = listOf(WatchFree.Day(day, listOf(stretch), maybe = listOf(stretch), entries = listOf(WatchFree.Entry("อบรมออนไลน์", ask = true)))), answered = answered))
        DialStore.keep(context, sent(0))
        val line = listOf(Stretch(from, from + 60))
        assertEquals(line, DialStore.book(context)!!.maybe)
        DialStore.answer(context, "อบรมออนไลน์", false)
        assertEquals(line to emptyList<Stretch>(), DialStore.book(context)!!.let { it.both to it.maybe })
        assertFalse(DialStore.partner(context, day)!!.entries.single().ask)
        // An older schedule that was on its way does not ask again.
        DialStore.keep(context, sent(0))
        assertEquals(line, DialStore.book(context)!!.both)
        // Heard, and then taken back on the phone: it is asked again.
        DialStore.keep(context, sent(Long.MAX_VALUE - 10))
        assertEquals(line, DialStore.book(context)!!.maybe)
        assertTrue(DialStore.partner(context, day)!!.entries.single().ask)
    }

    @Test fun aScheduleThatCannotBeReadLeavesTheLastOne() {
        DialStore.keep(context, zip(plan(LocalDate.of(2026, 12, 25), ZoneId.systemDefault())))
        val map = com.google.android.gms.wearable.DataMap()
        DialStore.fromPhone(context, map)
        DialStore.fromPhone(context, map.apply { putByteArray(WatchDial.KEY, byteArrayOf(1, 2, 3)) })
        assertEquals("ประชุม", DialStore.book(context)!!.events.first().title)
    }

    private fun dial(activity: DialActivity) = (activity.findViewById<View>(android.R.id.content) as ViewGroup).getChildAt(0) as DialView

    @Test fun twoTapsOnTheFaceSwitchTheColoursAndGoBackToIt() {
        assertFalse(DialStore.mono(context))
        // The second tap reached the face while the screen came up, so it comes as a new intent.
        val c = Robolectric.buildActivity(DialActivity::class.java).setup()
        c.newIntent(Intent())
        assertTrue(DialStore.mono(context))
        assertFalse("until the face has its picture this screen stays", c.get().isFinishing)
        DialPicture.onSent!!.invoke()
        assertTrue(c.get().isFinishing)
        // One tap, a while later: nothing changes and the dial stays.
        val again = Robolectric.buildActivity(DialActivity::class.java).setup()
        later(3000)
        assertTrue(DialStore.mono(context))
        assertFalse(again.get().isFinishing)
        // No answer from the face: the screen does not stay for ever.
        val third = Robolectric.buildActivity(DialActivity::class.java).setup()
        third.newIntent(Intent())
        assertFalse(DialStore.mono(context))
        later(3000)
        assertTrue(third.get().isFinishing)
    }

    @Test fun aScreenOpenedFromHereComesBackHereAndATapOnTheFaceStartsAnew() {
        val c = Robolectric.buildActivity(DialActivity::class.java).setup()
        val first = dial(c.get())
        // Past the time in which a tap is the second of two on the face.
        later(700)
        tap(first, first.width / 2f, first.height / 2f)
        later(1000)
        assertEquals(TodoActivity::class.java.name, shadowOf(c.get()).nextStartedActivity.component?.className)
        c.pause().stop()
        assertFalse("it waits under the list", c.get().isFinishing)
        // Left by the home button, then a tap on the face.
        c.newIntent(Intent())
        assertNotSame(first, dial(c.get()))
        assertFalse("that tap is not a second one", DialStore.mono(context))
        c.restart().resume()
        c.pause().stop()
        assertTrue("out of sight with nothing opened, it goes", c.get().isFinishing)
    }

    @Test fun turningTheDialAfterASwitchKeepsItOpen() {
        val c = Robolectric.buildActivity(DialActivity::class.java).setup()
        c.newIntent(Intent())
        drag(dial(c.get()), 90)
        later(3000)
        assertFalse(c.get().isFinishing)
    }

    @Test fun aPictureFitsTheMessageToTheFace() {
        val one = DialPicture.picture(at(0, 625), known, Dial.Look())
        // A busy day still has an hour and a half of pictures in one answer, for a watch that is asleep and does not ask.
        assertTrue("${one.size} bytes", one.size * 18 < DialPicture.ROOM)
        assertNotEquals(one.toList(), DialPicture.picture(at(0, 625), known, Dial.Look(mono = true)).toList())
    }
}
