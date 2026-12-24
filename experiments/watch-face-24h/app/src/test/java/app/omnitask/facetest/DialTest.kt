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

    @Test fun onlyATapInTheMiddleGoesBack() {
        val activity = open().get()
        val view = dial(activity)
        val c = view.width / 2f
        send(view, MotionEvent.ACTION_DOWN, c * 1.7f, c); send(view, MotionEvent.ACTION_UP, c * 1.7f, c)
        assertFalse(activity.isFinishing)
        send(view, MotionEvent.ACTION_DOWN, c, c); send(view, MotionEvent.ACTION_UP, c, c)
        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(activity.isFinishing)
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
