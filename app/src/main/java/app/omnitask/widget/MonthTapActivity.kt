package app.omnitask.widget

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import kotlinx.coroutines.launch

/**
 * Takes a tap on a widget: ‹ › on the month and Today widgets, a question on the secretary widget, and the
 * ring that ticks a task on any widget. It is never seen, and it stays until the widget shows the tap.
 *
 * The owner's phone (OPPO, ColorOS) freezes the app a few seconds after it was last used, even with its battery use
 * unrestricted, and holds what is sent to a frozen app: broadcasts, and the start of a foreground service, waited
 * about five seconds now and then and then arrived together. Starting an activity is a user's action the phone carries
 * out at once, so the app is woken for every tap. An activity that finished at once (as before 2026-12-21) let the
 * phone freeze the app again before the widget was drawn (owner: "widget all not responsive as should be"), so this one
 * stays in front until the tap's new picture is handed to the launcher ([MonthTapService.tapNow]), at most [HOLD_MS].
 * Its window is fully transparent (alpha 0) and takes no touches: Android lets touches through a window over another
 * app only then, so the next tap reaches the widget under it, and such a window does not change the status bar. It
 * lives in a task of its own that stays out of the recent apps.
 */
class MonthTapActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Made again (the phone folded or turned while it waited): the tap was taken by the first one.
        if (savedInstanceState != null) return leave()
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        window.attributes = window.attributes.apply { alpha = 0f }
        noTransition()
        WidgetLog.attach(this)
        val began = SystemClock.elapsedRealtime()
        WidgetLog.add("tap received through the activity")
        val work = intent?.let { MonthTapService.tapNow(applicationContext, it) }
        if (work == null) return leave()
        // The work goes on; the app is let go after this long whatever it is doing.
        Handler(Looper.getMainLooper()).postDelayed({ leave() }, HOLD_MS)
        LiveWidgets.scope.launch {
            work.join()
            WidgetLog.add("tap activity held the app ${WidgetLog.ms(began)} ms")
            runOnUiThread { leave() }
        }
    }

    private fun leave() {
        if (isFinishing) return
        finish()
        noTransition()
    }

    private companion object {
        const val HOLD_MS = 6_000L
    }

    @Suppress("DEPRECATION")
    private fun noTransition() {
        if (Build.VERSION.SDK_INT >= 34) {
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            overridePendingTransition(0, 0)
        }
    }
}
