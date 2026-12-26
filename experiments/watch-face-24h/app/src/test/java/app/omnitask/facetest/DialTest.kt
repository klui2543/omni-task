package app.omnitask.facetest

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDateTime
import kotlin.math.cos
import kotlin.math.sin

/** Draws the dial with Android's own graphics and turns it like a finger and a bezel do. Pictures land in build/dial. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w227dp-h227dp-round-watch-xhdpi")
class DialTest {
    private val now = SampleDay.minuteOf(LocalDateTime.of(2026, 12, 24, 14, 20))

    private fun save(name: String, minute: Long, shown: Long = minute, scrub: Boolean = false) {
        val bitmap = Bitmap.createBitmap(450, 450, Bitmap.Config.ARGB_8888)
        Dial.draw(Canvas(bitmap), minute, shown, scrub)
        File("build/dial").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun drawsEveryHourOfTheWeek() {
        val bitmap = Bitmap.createBitmap(450, 450, Bitmap.Config.ARGB_8888)
        val start = SampleDay.minuteOf(LocalDateTime.of(2026, 12, 21, 0, 0))
        for (i in 0 until 7 * 24 * 4L) Dial.draw(Canvas(bitmap), start, start + i * 15, scrub = true)
        for (at in listOf(1430, 1860, 2210, 2300)) save("sample-$at", now - 860 + at)
        for (at in listOf(30, 465, 860, 1000, 1090, 1330)) save("face-$at", now - 860 + at)
        save("turned-9h", now, now + 540, scrub = true)
        save("turned-3h", now, now + 180, scrub = true)
        save("turned-0", now, now, scrub = true)
    }

    private fun open() = Robolectric.buildActivity(DialActivity::class.java).setup()

    private fun dial(activity: Activity): View = (activity.findViewById<View>(android.R.id.content) as android.view.ViewGroup).getChildAt(0)

    private fun send(view: View, action: Int, x: Float, y: Float) =
        MotionEvent.obtain(0, 0, action, x, y, 0).let { view.dispatchTouchEvent(it); it.recycle() }

    private fun drag(view: View, degrees: Int) {
        val c = view.width / 2f
        fun x(a: Int) = c + c * .7f * cos(Math.toRadians(a.toDouble())).toFloat()
        fun y(a: Int) = c + c * .7f * sin(Math.toRadians(a.toDouble())).toFloat()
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

    /** What the dial says, as minutes from when it was opened. It rounds to five minutes once turned. */
    private fun shown(view: View): Long {
        val words = view.contentDescription.toString()
        val opened = SampleDay.minuteOf(LocalDateTime.now())
        return (-3000L..3000L).first { "${Dial.day(opened + it)} ${Dial.clock(opened + it)}" == words }
    }

    @Test fun aTurnIsTwelveHoursEitherWay() {
        val view = dial(open().get())
        drag(view, 360)
        assertEquals(720.0, shown(view).toDouble(), 4.0)
        drag(view, 360)
        assertEquals(1440.0, shown(view).toDouble(), 4.0)
        drag(view, -720)
        assertEquals(0.0, shown(view).toDouble(), 4.0)
    }

    @Test fun aBezelClickIsAQuarterAndPartsAddUp() {
        val view = dial(open().get())
        scroll(view, -1f)
        assertEquals(15.0, shown(view).toDouble(), 4.0)
        scroll(view, 1f); scroll(view, 1f)
        assertEquals(-15.0, shown(view).toDouble(), 4.0)
        repeat(4) { scroll(view, -.25f) }
        assertEquals(0.0, shown(view).toDouble(), 4.0)
    }

    private var minute = now
    private var left = false

    /** The screen as it is at 14:20 on a Thursday: a shift from 8 to 16, a run at 17:30, dinner at 19 and a reminder at 22. */
    private fun screen() = DialView(open().get(), { minute }) { left = true }.apply { layout(0, 0, 450, 450) }

    private fun tap(view: View, minuteOfDay: Int, r: Float = 150f) {
        val a = Math.toRadians(minuteOfDay * .5 - 90)
        val x = 225 + r * cos(a).toFloat()
        val y = 225 + r * sin(a).toFloat()
        send(view, MotionEvent.ACTION_DOWN, x, y)
        send(view, MotionEvent.ACTION_UP, x, y)
    }

    @Test fun onlyATapInTheMiddleLeavesTheDial() {
        val view = screen()
        tap(view, 0, 200f)
        tap(view, 12 * 60 + 660)
        assertFalse(left)
        tap(view, 0, 0f)
        assertTrue(left)
    }

    @Test fun aTapOnAnEventOpensItsCountdownAndAnotherTapReturns() {
        val view = screen()
        tap(view, 15 * 60)
        assertEquals("เวรเช้า, 8:00 - 16:00, ห้องยา ชั้น 2, เหลือ 1:40", view.contentDescription)
        minute = now + 30
        view.readClock()
        assertEquals("เวรเช้า, 8:00 - 16:00, ห้องยา ชั้น 2, เหลือ 1:10", view.contentDescription)
        tap(view, 0, 0f)
        assertFalse(left)
        assertEquals("${Dial.day(minute)} 14:50", view.contentDescription)
    }

    @Test fun theBezelGoesFromEventToEvent() {
        val view = screen()
        tap(view, 18 * 60)
        assertEquals("ออกวิ่ง, 17:30 - 18:30, สวนลุมพินี, เริ่มในอีก 3:10", view.contentDescription)
        scroll(view, -1f); scroll(view, -1f)
        assertEquals("อาบน้ำ, 22:00, เริ่มในอีก 7:40", view.contentDescription)
        scroll(view, -1f)
        assertEquals("เวรดึก, 0:00 - 8:00, เริ่มในอีก 9:40", view.contentDescription)
        repeat(4) { scroll(view, 1f) }
        assertEquals("เวรเช้า, 8:00 - 16:00, ห้องยา ชั้น 2, เหลือ 1:40", view.contentDescription)
    }

    @Test fun severalBezelClicksAtOnceCountEach() {
        val view = screen()
        tap(view, 18 * 60)
        scroll(view, -3f)
        assertEquals("เวรดึก, 0:00 - 8:00, เริ่มในอีก 9:40", view.contentDescription)
    }

    @Test fun onlyWhatIsDrawnOpens() {
        // Tuesday 12:05: the reminder at 22:00 has no room on the dial, the evening shift covers that place.
        minute = SampleDay.minuteOf(LocalDateTime.of(2026, 12, 22, 12, 5))
        val shift = screen()
        tap(shift, 21 * 60 + 55)
        assertEquals("เวรบ่าย, 16:00 - 24:00, เริ่มในอีก 3:55", shift.contentDescription)
        // Wednesday 7:35: the run at 17:30 has no room either, and nothing is drawn there.
        minute = SampleDay.minuteOf(LocalDateTime.of(2026, 12, 23, 7, 35))
        val empty = screen()
        tap(empty, 17 * 60 + 20)
        assertEquals("${Dial.day(minute)} 7:35", empty.contentDescription)
    }

    @Test fun twoFingersAreNotATap() {
        val view = screen()
        val ids = Array(2) { MotionEvent.PointerProperties().apply { id = it } }
        val spots = arrayOf(MotionEvent.PointerCoords().apply { x = 225f; y = 40f }, MotionEvent.PointerCoords().apply { x = 225f; y = 375f })
        fun both(action: Int) = view.dispatchTouchEvent(MotionEvent.obtain(0, 0, action, 2, ids, spots, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0))
        send(view, MotionEvent.ACTION_DOWN, 225f, 40f)
        both(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT))
        both(MotionEvent.ACTION_POINTER_UP)
        send(view, MotionEvent.ACTION_UP, 225f, 375f)
        assertEquals("${Dial.day(now)} 14:20", view.contentDescription)
    }

    @Test fun aMiddleTapClosesTheScreen() {
        val activity = open().get()
        val view = dial(activity)
        val c = view.width / 2f
        send(view, MotionEvent.ACTION_DOWN, c, c); send(view, MotionEvent.ACTION_UP, c, c)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(activity.isFinishing)
    }

    @Test fun aTurnedDialOpensWhatItShows() {
        val view = screen()
        repeat(48) { scroll(view, -1f) }
        tap(view, 6 * 60)
        assertEquals("เวรดึก, 0:00 - 8:00, เริ่มในอีก 9:40", view.contentDescription)
        drag(view, 90)
        assertEquals("เวรดึก, 0:00 - 8:00, เริ่มในอีก 9:40", view.contentDescription)
        tap(view, 0, 0f)
        assertEquals("${Dial.day(now + 720)} 2:20", view.contentDescription)
    }

    @Test fun longNamesAreCutBetweenWords() {
        assertEquals("ประชุม" to "กรรมการยา", Dial.halves("ประชุมกรรมการยา"))
        assertEquals("Drug committee" to "meeting", Dial.halves("Drug committee meeting"))
        assertEquals(null, Dial.halves("Pharmacovigilance"))
        assertEquals(null, Dial.halves(""))
    }

    /** Saturday: a handover from 7:50 to 8:00, seen at 7:00, right after a long name. */
    @Test fun aTapAnywhereOnAPinOpensIt() {
        minute = SampleDay.minuteOf(LocalDateTime.of(2026, 12, 26, 7, 0))
        for (minuteOfDay in listOf(466, 475, 484)) {
            val view = screen()
            tap(view, minuteOfDay, 203f)
            assertEquals("ส่งเวร, 7:50 - 8:00, เริ่มในอีก 0:50", view.contentDescription)
        }
    }

    @Test fun aPinShowsTheFirstConsonant() {
        assertEquals(listOf("ท", "ว", "S", "7", "💊", ""), listOf("โทรหาคลินิก", "เวรดึก", "(SAP) login", "7-11", "💊", "").map(Dial::initial))
    }

    /** At 14:20 the shift from 8 to 16 has 100 of its 480 minutes left: 75 degrees of the ring. */
    @Test fun theRingEmptiesWithTheRunningEvent() {
        fun ring(minute: Long, deg: Int): Int {
            val bitmap = Bitmap.createBitmap(450, 450, Bitmap.Config.ARGB_8888)
            Dial.draw(Canvas(bitmap), minute)
            val a = Math.toRadians(deg - 90.0)
            return bitmap.getPixel((225 + 57 * cos(a)).toInt(), (225 + 57 * sin(a)).toInt())
        }
        val shift = SampleDay.items(now, now).first { it.title == "เวรเช้า" }.tone
        assertEquals(shift, ring(now, 60))
        assertTrue(ring(now, 200) != shift && ring(now, 200) != android.graphics.Color.BLACK)
        assertEquals(android.graphics.Color.WHITE, ring(now + 120, 200))
    }

    /** Calendars come in any colour, bright yellow and near black too. */
    @Test fun whiteWordsReadOnEveryColour() {
        for (color in listOf(0xFFF6BF26, 0xFFFFFFFF, 0xFF000000, 0xFF616161, 0xFF33B679, 0xFFD50000, 0xFF039BE5, 0xFF00FF00)) {
            val tone = Event("", 0, 60, color.toInt()).tone
            val contrast = androidx.core.graphics.ColorUtils.calculateContrast(android.graphics.Color.WHITE, tone)
            assertTrue("%x becomes %x, contrast $contrast".format(color, tone), contrast in 3.1..5.5)
        }
    }

    @Test fun drawsTheCountdown() {
        fun save(name: String, event: Event, after: Event?) {
            val bitmap = Bitmap.createBitmap(450, 450, Bitmap.Config.ARGB_8888)
            Detail.draw(Canvas(bitmap), event, after, now)
            File("build/dial").apply { mkdirs() }.resolve("$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val day = SampleDay.items(now - 600, now + 720)
        val run = day.first { it.title == "ออกวิ่ง" && it.start > now }
        save("detail-running", day.first { it.title == "เวรเช้า" && it.end > now }, run)
        save("detail-next", run, SampleDay.beside(run, 1))
        save("detail-long", Event("ประชุมคณะกรรมการเภสัชกรรมและการบำบัด ครั้งที่ 12", now + 2000, now + 2090, 0xFF0F8A7A.toInt(), "ห้องประชุมใหญ่ อาคารเฉลิมพระเกียรติ ชั้น 10"), Event("นัดเพื่อนที่ร้านกาแฟหน้าปากซอย", now + 2800, now + 2900, 0))
    }

    @Test fun standbyClosesIt() {
        val activity = open().get()
        activity.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(activity.isFinishing)
    }

    @Test fun outOfSightItCloses() {
        val controller = open()
        controller.pause().stop()
        assertTrue(controller.get().isFinishing)
    }
}
