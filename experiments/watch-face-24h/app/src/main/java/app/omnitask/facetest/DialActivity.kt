package app.omnitask.facetest

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.os.Bundle
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import java.time.LocalDateTime
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToLong

/** Opened by a tap on the watch face: the same dial, turned by a finger or the bezel to look at another time or day. */
class DialActivity : Activity() {
    private lateinit var dial: DialView

    /** In Standby the watch keeps an app on screen without stopping it, so this has to notice the screen going off. */
    private val clock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) finish() else dial.readClock()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dial = DialView(this) { finish() }
        setContentView(dial)
        dial.requestFocus()
        registerReceiver(clock, IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
    }

    /** Gone once it is out of sight, so that the watch face shows again and the next tap opens at the time it is then. */
    override fun onStop() {
        super.onStop()
        finish()
    }

    override fun onDestroy() {
        unregisterReceiver(clock)
        super.onDestroy()
    }
}

class DialView(context: Context, private val back: () -> Unit) : View(context) {
    private var now = SampleDay.minuteOf(LocalDateTime.now())

    /** Exact, so that slow turning adds up; what is shown is rounded to five minutes once it has moved. */
    private var turned = 0.0
    private var bezel = 0f
    private var angle = 0.0
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private val shown: Long get() = if (turned == 0.0) now else ((now + turned) / 5).roundToLong() * 5

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        describe()
    }

    /** Moves "now" on. A dial that has been turned stays on the time it was turned to. */
    fun readClock() {
        val was = now
        now = SampleDay.minuteOf(LocalDateTime.now())
        if (turned != 0.0) turned += (was - now).toDouble()
        describe()
        invalidate()
    }

    private fun turn(minutes: Double) {
        turned = (turned + minutes).coerceIn(-7.0 * SampleDay.DAY, 30.0 * SampleDay.DAY)
        describe()
        invalidate()
    }

    private fun describe() {
        contentDescription = "${Dial.day(shown)} ${Dial.clock(shown)}"
    }

    override fun onDraw(canvas: Canvas) {
        val scale = minOf(width, height) / Dial.SIZE
        canvas.translate((width - Dial.SIZE * scale) / 2, (height - Dial.SIZE * scale) / 2)
        canvas.scale(scale, scale)
        Dial.draw(canvas, now, shown, scrub = true)
    }

    private fun angleOf(e: MotionEvent, finger: Int = 0) = Math.toDegrees(atan2(e.getY(finger) - height / 2.0, e.getX(finger) - width / 2.0))
    private fun fromCentre(e: MotionEvent) = hypot(e.x - width / 2f, e.y - height / 2f) * Dial.SIZE / minOf(width, height)

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                moved = false
                angle = angleOf(e)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!moved && hypot(e.x - downX, e.y - downY) < slop) return true
                moved = true
                val at = angleOf(e)
                // Near the centre a small move is a wild angle, so the finger only counts further out.
                if (fromCentre(e) > MIN_RADIUS) {
                    var step = at - angle
                    if (step > 180) step -= 360 else if (step < -180) step += 360
                    turn(step * MINUTES_PER_DEGREE)
                }
                angle = at
            }
            // Either finger may become the first one here; without these two lines the dial would jump to it.
            MotionEvent.ACTION_POINTER_DOWN -> angle = angleOf(e)
            MotionEvent.ACTION_POINTER_UP -> angle = angleOf(e, if (e.actionIndex == 0) 1 else 0)
            MotionEvent.ACTION_UP -> if (!moved && fromCentre(e) <= Dial.HUB + 4) performClick()
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        back()
        return true
    }

    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.action != MotionEvent.ACTION_SCROLL || !e.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) return super.onGenericMotionEvent(e)
        // Clockwise arrives as a negative scroll. A bezel click is a whole 1; a smooth crown sends small parts of it.
        bezel -= e.getAxisValue(MotionEvent.AXIS_SCROLL)
        val clicks = bezel.toInt()
        bezel -= clicks
        if (clicks != 0) turn(clicks * MINUTES_PER_CLICK)
        return true
    }

    private companion object {
        const val MINUTES_PER_DEGREE = 2.0
        const val MINUTES_PER_CLICK = 15.0
        const val MIN_RADIUS = 35f
    }
}
