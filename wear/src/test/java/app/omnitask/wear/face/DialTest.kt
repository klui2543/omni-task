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
import app.omnitask.model.WatchTodo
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
        File("build/dial").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val turning = Dial.Look(hands = true, second = 28, battery = 22)

    @Test fun drawsTheMomentsOfTheMock() {
        save("p1", at(0, 1280), book(listOf(task(1, "อาบน้ำนอน", 0))), look = Dial.Look(battery = 41))
        save("p2", at(1, 158), book(listOf(event(3, "I-19 รอบ", 990, 1290, blue))), at(3, 901), turning)
        save("work", at(0, 625), week)
        save("work-mono", at(0, 625), week, look = Dial.Look(mono = true, battery = 64))
        save("overlap", at(0, 625), week, at(2, 750), turning)
        save("monday", at(0, 625), week, at(3, 901), turning)
        save("none", at(0, 625), null)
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
    private val switches = ArrayList<Pair<Boolean, Boolean>>()

    @After fun over() { DialPicture.onSent = null }

    private fun host() = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()

    /** The screen as it is on the Friday of the mock at 10:25, opened a while ago unless [justOpened]. */
    private fun screen(book: DialBook? = week, justOpened: Boolean = false): DialView {
        SystemClock.setCurrentTimeMillis(100_000)
        val view = DialView(
            host(), { minute }, { book }, openedAt = if (justOpened) SystemClock.uptimeMillis() else SystemClock.uptimeMillis() - 5_000,
            onMono = { mono, andBack -> switches += mono to andBack },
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

    @Test fun oneTapInTheMiddleLeavesAndTwoSwitchTheColours() {
        val view = screen()
        centre(view)
        assertEquals("it waits for a second tap", 0, left)
        later(100)
        centre(view)
        later(1000)
        assertEquals(listOf(true to false), switches)
        assertEquals(0, left)
        centre(view); later(100); centre(view)
        later(1000)
        assertEquals(listOf(true to false, false to false), switches)
        centre(view)
        later(1000)
        assertEquals(1, left)
    }

    @Test fun aTapRightAfterOpeningIsTheSecondOfTwoOnTheFace() {
        val view = screen(justOpened = true)
        later(200)
        centre(view)
        // A third is not a second pair.
        later(100); centre(view)
        later(1000)
        assertEquals(listOf(true to true), switches)
        assertEquals(0, left)
    }

    @Test fun aTapElsewhereRightAfterOpeningChangesNoColours() {
        val view = screen(justOpened = true)
        later(200)
        tap(view, 225f, 30f)
        later(1000)
        assertEquals(emptyList<Any>(), switches)
    }

    @Test fun aTapOnAnEventOpensItsCountdownAndTheBezelGoesOn() {
        val view = screen()
        val a = Math.toRadians(660 * .5 - 90)
        tap(view, 225 + 130 * cos(a).toFloat(), 225 + 130 * sin(a).toFloat())
        assertEquals("งานคลินิก, 8:30 - 12:00, เหลือ 1:35", view.contentDescription)
        minute += 30
        view.readClock()
        assertEquals("งานคลินิก, 8:30 - 12:00, เหลือ 1:05", view.contentDescription)
        scroll(view, -1f)
        assertEquals("โทรหาแม่, 13:00 - 13:05, เริ่มในอีก 2:05", view.contentDescription)
        view.performClick()
        assertEquals(says(minute), view.contentDescription)
        assertEquals(0, left)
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
        // From a countdown to the dial, wherever it starts, and from the dial to the face.
        val a = Math.toRadians(660 * .5 - 90)
        tap(view, 225 + 130 * cos(a).toFloat(), 225 + 130 * sin(a).toFloat())
        swipe(view, 100f, 80f, -200f)
        assertTrue(view.contentDescription.startsWith("งานคลินิก"))
        swipe(view, 100f, 80f, 250f, 40f)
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

    @Test fun aScheduleThatCannotBeReadLeavesTheLastOne() {
        DialStore.keep(context, zip(plan(LocalDate.of(2026, 12, 25), ZoneId.systemDefault())))
        val map = com.google.android.gms.wearable.DataMap()
        DialStore.fromPhone(context, map)
        DialStore.fromPhone(context, map.apply { putByteArray(WatchDial.KEY, byteArrayOf(1, 2, 3)) })
        assertEquals("ประชุม", DialStore.book(context)!!.events.first().title)
    }

    private fun todos(today: Int, vararg late: Int) = late.mapIndexed { i, n -> WatchTodo.Todo("t$i", listOf("ส่งใบเบิกค่าอบรม", "ต่อประกันรถ", "จองตั๋วรถไฟ", "ซื้อยาสีฟัน")[i], listOf(WatchTodo.Run(today, today + 20, n))) }

    private fun counted(ticks: List<WatchTodo.Tick> = emptyList()): DialBook {
        val day = friday.toInt()
        val plan = WatchDial.Plan(day - 7, day + 31, allDay = listOf(WatchDial.AllDay("วันคริสต์มาส", day, day, green)), todos = todos(day, 2, 1, 0, 0))
        return DialBook.of(plan, ZoneId.of("Asia/Bangkok"), ticks)
    }

    @Test fun theCountOfTasksIsATabAfterTheOthersAndATapOpensTheList() {
        val book = counted()
        assertEquals(4, book.left(at(0, 625)))
        save("todo", at(0, 625), book)
        save("todo-mono", at(0, 625), book, look = Dial.Look(mono = true, battery = 64))
        assertTrue(Dial.onTodo(45.0, 214f, at(0, 625), book))
        // The other tab, the slices and the rest of the rim are not it.
        assertFalse(Dial.onTodo(15.0, 214f, at(0, 625), book))
        assertFalse(Dial.onTodo(45.0, 150f, at(0, 625), book))
        assertFalse(Dial.onTodo(75.0, 214f, at(0, 625), book))
        // They are today's: another day has no count, and neither has a day with nothing left.
        assertFalse(Dial.onTodo(15.0, 214f, at(1, 800), book, now = at(0, 625)))
        var opened = 0
        val view = DialView(host(), { at(0, 625) }, { book }, onTodos = { opened++ }, back = {}).apply { layout(0, 0, 450, 450) }
        tap(view, 225 + 212 * sin(Math.toRadians(45.0)).toFloat(), 225 - 212 * cos(Math.toRadians(45.0)).toFloat())
        assertEquals(1, opened)
        assertTrue(view.contentDescription.endsWith("งาน 4"))
    }

    @Test fun aTickHereCountsAtOnceAndTheTabGoesWithTheLast() {
        val day = friday.toInt()
        fun tick(i: Int) = WatchTodo.Tick("t$i", true, 5L + i, "x", day, 0)
        assertEquals(3, counted(listOf(tick(0))).left(at(0, 625)))
        val none = counted(List(4, ::tick))
        assertEquals(0, none.left(at(0, 625)))
        assertFalse(Dial.onTodo(45.0, 214f, at(0, 625), none))
    }

    @Test fun aTickIsKeptUntilThePhoneHasHeardOfIt() {
        val day = LocalDate.now().toEpochDay().toInt()
        val plan = WatchDial.Plan(day - 7, day + 31, todos = todos(day, 2, 0))
        DialStore.keep(context, zip(plan))
        assertEquals(listOf("ส่งใบเบิกค่าอบรม", "ต่อประกันรถ"), DialStore.todos(context).map { it.title })
        DialStore.tick(context, DialStore.todos(context).first(), true)
        assertEquals(listOf(true, false), DialStore.todos(context).map { it.done })
        assertTrue(DialStore.todos(context).first().waiting)
        // An older schedule that was on its way changes nothing.
        DialStore.keep(context, zip(plan.copy(timed = listOf(WatchDial.Timed("x", 0, 0)))))
        assertTrue(DialStore.todos(context).first().done)
        // The phone could not write it: the row is open again, and says so.
        DialStore.keep(context, zip(plan.copy(heard = Long.MAX_VALUE - 10, refused = listOf("t0"))))
        assertEquals(listOf(true, false), DialStore.todos(context).map { it.refused })
        assertFalse(DialStore.todos(context).first().done)
        // The next one counts although the phone's mark is ahead of this clock.
        DialStore.tick(context, DialStore.todos(context).first(), true)
        assertTrue(DialStore.todos(context).first().done)
    }

    /** Lays the list out and draws it, since there is no window to take a picture of. */
    @Test fun theListIsHeldToTickAndTappedToTakeBack() {
        val day = LocalDate.now().toEpochDay().toInt()
        DialStore.keep(context, zip(WatchDial.Plan(day - 7, day + 31, todos = todos(day, 2, 1, 0, 0), heard = 0)))
        val activity = Robolectric.buildActivity(TodoActivity::class.java).setup()
        val view = (activity.get().findViewById<View>(android.R.id.content) as ViewGroup).getChildAt(0)
        later(100)
        fun picture(name: String) {
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File("build/dial").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        picture("list")
        val x = view.width / 2f
        val y = view.height * .42f
        fun done() = DialStore.todos(context).map { it.done }
        // Compose counts a held finger on the real clock, not on the test's.
        fun wait(ms: Long) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end) { Thread.sleep(10); later(10) } }
        fun move(from: Float, by: Float) {
            for (i in 1..6) { send(view, MotionEvent.ACTION_MOVE, x, from + by * i / 6); later(16) }
        }
        // Let go too soon, or dragged away, it is not a tick.
        send(view, MotionEvent.ACTION_DOWN, x, y); wait(200); send(view, MotionEvent.ACTION_UP, x, y); wait(1100)
        assertEquals(0, done().count { it })
        // A slow slide to the side is on its way back, not a hold.
        send(view, MotionEvent.ACTION_DOWN, x, y)
        for (i in 1..6) { send(view, MotionEvent.ACTION_MOVE, x + i * 10, y); later(16) }
        wait(1200); send(view, MotionEvent.ACTION_UP, x + 60, y); later(300)
        assertEquals(0, done().count { it })
        send(view, MotionEvent.ACTION_DOWN, x, y); later(50); move(y, -60f); wait(1200); send(view, MotionEvent.ACTION_UP, x, y - 60); later(300)
        assertEquals(0, done().count { it })
        send(view, MotionEvent.ACTION_DOWN, x, y - 60); later(16); move(y - 60, 200f); send(view, MotionEvent.ACTION_UP, x, y + 140); later(1500)
        send(view, MotionEvent.ACTION_DOWN, x, y); wait(1200)
        assertEquals(listOf(true, false, false, false), done())
        // The same finger lifting does not take it back.
        send(view, MotionEvent.ACTION_UP, x, y); later(300)
        assertEquals(1, done().count { it })
        picture("list-done")
        tap(view, x, y); later(300)
        assertEquals(0, done().count { it })
        activity.pause().stop().destroy()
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

    @Test fun turningTheDialAfterASwitchKeepsItOpen() {
        val c = Robolectric.buildActivity(DialActivity::class.java).setup()
        c.newIntent(Intent())
        drag(dial(c.get()), 90)
        later(3000)
        assertFalse(c.get().isFinishing)
    }

    @Test fun aPictureFitsTheMessageToTheFace() {
        val one = DialPicture.picture(at(0, 625), week, Dial.Look())
        // A busy day still has an hour and a half of pictures in one answer, for a watch that is asleep and does not ask.
        assertTrue("${one.size} bytes", one.size * 18 < DialPicture.ROOM)
        assertNotEquals(one.toList(), DialPicture.picture(at(0, 625), week, Dial.Look(mono = true)).toList())
    }
}
