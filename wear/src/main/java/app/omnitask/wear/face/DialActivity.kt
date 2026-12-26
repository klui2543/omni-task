package app.omnitask.wear.face

import android.animation.ValueAnimator
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.window.OnBackInvokedDispatcher
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToLong

/**
 * Opened by a tap on the watch face: the same dial, turned by a finger or the bezel to look at another time or day.
 * A tap on an event opens its countdown and details ([EventActivity]), one in the middle the list of every task and
 * event ([TodoActivity]; owner, 2026-12-26: "one tap for access the task and calendar"), and one on a line of the
 * partner's their day ([PartnerActivity]). All come back here.
 *
 * Two quick taps switch the colours off or on (owner, 2026-12-26: "to activate monochrome mode double tab the center,
 * 1 tap for the time scrolling"). A watch face cannot tell one tap from two, so the first tap always opens this screen;
 * the second then lands here, or on the face again when this screen was not up yet ([onNewIntent]), and takes the
 * owner back to the face once it has changed.
 *
 * A swipe to the right goes back one, as in the rest of Omni Watch (owner, 2026-12-26: "I want swipe to go back on watch").
 * The system's own swipe is off here, since it would take a finger that turns the dial ([DialView.swipes]).
 */
class DialActivity : Activity() {
    private lateinit var dial: DialView
    private var opened = 0L

    /** A screen opened from here covers this one, which waits for it to go back. */
    private var away = false
    private val leave = Runnable { finish() }

    /** What [DialPicture.onSent] is set to while this screen waits; the screen after it may wait as well. */
    private val sent = { finish() }

    /** In Standby the watch keeps an app on screen without stopping it, so this has to notice the screen going off. */
    private val clock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_SCREEN_OFF) dial.readClock() else if (isOff(context)) finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fresh()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT) { dial.performClick() }
        }
        registerReceiver(clock, IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
    }

    /** The dial as a tap on the face opens it. */
    private fun fresh() {
        opened = SystemClock.uptimeMillis()
        dial = DialView(
            this, { DialBook.minuteOf(LocalDateTime.now()) }, { DialStore.book(this) },
            mono = DialStore.mono(this), battery = DialStore.battery(this), openedAt = opened,
            onMono = { mono, andBack -> switch(mono, andBack) }, onTurn = ::stay, onOpen = { cover(EventActivity.of(this, it)) },
            onPartner = { cover(PartnerActivity.of(this, it)) },
            onTodos = { cover(Intent(this, TodoActivity::class.java)) }, back = ::finish,
        )
        setContentView(dial)
        dial.requestFocus()
    }

    private fun cover(screen: Intent) {
        away = true
        startActivity(screen)
    }

    override fun onResume() {
        super.onResume()
        away = false
        dial.readClock()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The owner left the screen opened from here by the watch's home button, and now taps the face anew.
        if (away) return fresh()
        // The second tap reached the face before this screen covered it.
        if (SystemClock.uptimeMillis() - opened < LATE_TAP_MS) dial.secondTap()
    }

    private fun switch(mono: Boolean, andBack: Boolean) {
        DialStore.setMono(this, mono)
        if (!andBack) return
        // Until the face has its new picture this screen covers the old one.
        DialPicture.onSent = sent
        dial.removeCallbacks(leave)
        dial.postDelayed(leave, NO_ANSWER_MS)
    }

    /** The owner started to turn the dial, so it stays. */
    private fun stay() {
        if (DialPicture.onSent === sent) DialPicture.onSent = null
        dial.removeCallbacks(leave)
    }

    /** Gone once it is out of sight, but for a screen opened from here, so that the watch face shows again and the next tap opens at the time it is then. */
    override fun onStop() {
        super.onStop()
        if (!away) finish()
    }

    override fun onDestroy() {
        stay()
        unregisterReceiver(clock)
        super.onDestroy()
    }

    private companion object {
        const val LATE_TAP_MS = 1_000L
        const val NO_ANSWER_MS = 2_500L
    }
}

/**
 * Whether the screen is off now. The system holds the word of it back from an app that is out of sight, so it can come
 * when the owner has just opened that app again.
 */
internal fun isOff(context: Context): Boolean = context.getSystemService(PowerManager::class.java)?.isInteractive != true

/**
 * [onMono] is called when two taps switched the colours, with whether they were taps on the face, which wants to go back
 * there. [onTurn]: the dial was touched for longer than a tap. [onOpen]: a tap on an event. [onPartner]: one on a line of the partner's, with its day. [onTodos]: one tap in the middle.
 */
class DialView(
    context: Context,
    private val time: () -> Long,
    private val schedule: () -> DialBook?,
    private var mono: Boolean = false,
    private val battery: Int? = null,
    private val openedAt: Long = 0,
    private val onMono: (Boolean, Boolean) -> Unit = { _, _ -> },
    private val onTurn: () -> Unit = {},
    private val onOpen: (Event) -> Unit = {},
    private val onPartner: (Long) -> Unit = {},
    private val onTodos: () -> Unit = {},
    private val back: () -> Unit,
) : View(context) {
    private var now = time()
    private var book = schedule()

    /** Exact, so that slow turning adds up. */
    private var turned = 0.0
    private var bezel = 0f
    private var angle = 0.0
    private var downX = 0f
    private var downY = 0f
    private var moved = false

    /** The finger that is down is swiping back, not turning the dial. */
    private var swiping = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var rewind: ValueAnimator? = null
    private var switched = false

    private val shown: Long get() = now + turned.roundToLong()

    /** One tap in the middle opens the list, but only once it is clear that no second one follows. */
    private val list = Runnable {
        waiting = false
        onTodos()
    }
    private var waiting = false

    private fun forget() {
        waiting = false
        removeCallbacks(list)
    }

    private val tick = object : Runnable {
        override fun run() {
            invalidate()
            postDelayed(this, 1000 - System.currentTimeMillis() % 1000)
        }
    }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        describe()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        post(tick)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(tick)
        forget()
        rewind?.cancel()
        super.onDetachedFromWindow()
    }

    /** Moves "now" on, and takes in a schedule that came meanwhile. A dial that has been turned stays on the time it was turned to. */
    fun readClock() {
        val was = now
        now = time()
        book = schedule()
        if (turned != 0.0) turn((was - now).toDouble()) else changed()
    }

    private fun turn(minutes: Double) {
        // No further than the phone has told of: past that an empty dial would look like free time.
        val from = book?.from ?: (now - 7 * DialBook.DAY)
        val until = book?.until ?: (now + 7 * DialBook.DAY)
        turned = (turned + minutes).coerceIn(minOf(from - now, 0).toDouble(), maxOf(until - 1 - now, 0).toDouble())
        changed()
    }

    /** Turns quickly back to now. */
    private fun rewind() {
        val from = turned
        rewind = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = REWIND_MS
            interpolator = DecelerateInterpolator(1.5f)
            addUpdateListener {
                turned = from * (it.animatedValue as Float)
                changed()
            }
            start()
        }
    }

    private fun changed() {
        describe()
        invalidate()
    }

    private fun describe() {
        contentDescription = "${Dial.day(shown)} ${Dial.clock(shown)}"
    }

    private fun switchMono(andBack: Boolean) {
        mono = !mono
        changed()
        onMono(mono, andBack)
    }

    /** The second of two quick taps that began on the watch face. */
    fun secondTap() {
        if (switched) return
        switched = true
        switchMono(andBack = true)
    }

    override fun onDraw(canvas: Canvas) {
        val scale = minOf(width, height) / Dial.SIZE
        canvas.translate((width - Dial.SIZE * scale) / 2, (height - Dial.SIZE * scale) / 2)
        canvas.scale(scale, scale)
        Dial.draw(canvas, now, shown, book, Dial.Look(mono, hands = true, second = LocalTime.now().second, battery = battery))
    }

    private fun toDial(pixels: Float) = pixels * Dial.SIZE / minOf(width, height)
    private fun angleOf(e: MotionEvent, finger: Int = 0) = Math.toDegrees(atan2(e.getY(finger) - height / 2.0, e.getX(finger) - width / 2.0))
    private fun fromCentre(e: MotionEvent) = toDial(hypot(e.x - width / 2f, e.y - height / 2f))

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                moved = false
                swiping = false
                angle = angleOf(e)
                rewind?.cancel()
                // Another touch than a second one in the middle is what the owner wants now, not the list.
                if (fromCentre(e) > Dial.HUB * Dial.scale(shown, book)) forget()
                // A second one counts from when the finger lands, however slowly it lifts.
                else removeCallbacks(list)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!moved && hypot(e.x - downX, e.y - downY) < slop) return true
                if (!moved) {
                    forget()
                    onTurn()
                    swiping = swipes(e)
                }
                moved = true
                // One that bends up or down along the ring turns it from there.
                if (swiping && !level(e)) {
                    swiping = false
                    angle = angleOf(e)
                }
                if (swiping) return true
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
            MotionEvent.ACTION_POINTER_DOWN -> {
                moved = true
                swiping = false
                angle = angleOf(e)
            }
            MotionEvent.ACTION_POINTER_UP -> angle = angleOf(e, if (e.actionIndex == 0) 1 else 0)
            MotionEvent.ACTION_CANCEL -> forget()
            MotionEvent.ACTION_UP -> when {
                !moved -> tap(e)
                // As in the system: a short one is taken back.
                swiping && e.x - downX > width * SWIPE -> performClick()
            }
        }
        return true
    }

    /**
     * Whether a finger that began to move goes back rather than turns: to the right and level, and where a turn does not go
     * that way: from the left side in or from the middle. At the top and the bottom, to the right is along the ring.
     */
    private fun swipes(e: MotionEvent): Boolean {
        if (e.x <= downX || !level(e)) return false
        val x = toDial(downX - width / 2f)
        val y = toDial(downY - height / 2f)
        return hypot(x, y) <= Dial.HUB || (x < 0 && abs(y) <= -x * LEVEL)
    }

    private fun level(e: MotionEvent) = abs(e.y - downY) <= max(abs(e.x - downX), slop.toFloat()) * LEVEL

    private fun tap(e: MotionEvent) {
        val scale = Dial.scale(shown, book)
        val deg = angleOf(e) + 90
        val r = fromCentre(e)
        when {
            r <= Dial.HUB * scale -> centre(e.eventTime)
            shown != now && Dial.onBack(toDial(e.x - width / 2f), toDial(e.y - height / 2f), scale) -> rewind()
            else -> Dial.partner(deg, r, shown, book, now)?.let(onPartner) ?: Dial.at(deg, r, shown, book)?.let(onOpen)
        }
    }

    private fun centre(at: Long) {
        when {
            // Already on the way back to the face.
            switched && at - openedAt in 0 until SETTLE_MS -> Unit
            at - openedAt in 0 until SECOND_TAP_MS -> secondTap()
            waiting -> {
                forget()
                switchMono(andBack = false)
            }
            else -> {
                waiting = true
                postDelayed(list, ViewConfiguration.getDoubleTapTimeout().toLong())
            }
        }
    }

    /** The way back, which the swipe and the watch's back button take too. */
    override fun performClick(): Boolean {
        super.performClick()
        forget()
        back()
        return true
    }

    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.action != MotionEvent.ACTION_SCROLL || !e.isFromSource(InputDevice.SOURCE_ROTARY_ENCODER)) return super.onGenericMotionEvent(e)
        // Clockwise arrives as a negative scroll. A bezel click is a whole 1; a smooth crown sends small parts of it.
        bezel -= e.getAxisValue(MotionEvent.AXIS_SCROLL)
        val clicks = bezel.toInt()
        bezel -= clicks
        if (clicks == 0) return true
        forget()
        onTurn()
        rewind?.cancel()
        turn(clicks * MINUTES_PER_CLICK)
        return true
    }

    private companion object {
        const val MINUTES_PER_DEGREE = 2.0
        const val MINUTES_PER_CLICK = 15.0
        const val MIN_RADIUS = 35f
        const val REWIND_MS = 450L

        /** How far across the screen a swipe goes back, and how much it may rise or fall for its length. */
        const val SWIPE = .25f
        const val LEVEL = .6f

        /** This screen takes a moment to come up, so a tap this soon after belongs to the one that opened it. */
        const val SECOND_TAP_MS = 500L
        const val SETTLE_MS = 2_500L
    }
}
