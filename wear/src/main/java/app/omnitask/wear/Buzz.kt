package app.omnitask.wear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * The watch's one vibrator, shared by the wake alarm and the punch reminder: it stops when the last of them
 * is off. Android stops an app's vibration when the screen is put to sleep (a palm on the watch), so it starts again then
 * for an owner that asks for it.
 */
object Buzz {
    val ALARM: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val on = HashSet<Any>()
    private var vibrator: Vibrator? = null
    private var listening = false
    private var hushed = false

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            Handler(Looper.getMainLooper()).postDelayed({ again(context) }, 500)
        }
    }

    @Synchronized
    fun start(context: Context, owner: Any, pastScreenOff: Boolean = false) {
        if (pastScreenOff && !listening) {
            context.applicationContext.registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
            listening = true
        }
        on += owner
        hushed = false
        again(context)
    }

    @Synchronized
    private fun again(context: Context) {
        if (on.isEmpty() || hushed) return
        val v = vibrator(context)
        vibrator = v
        @Suppress("DEPRECATION")
        v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 900, 400), 0), ALARM)
    }

    /** Quiet while a button is held ([hush] true), and on again after. */
    @Synchronized
    fun hush(context: Context, hush: Boolean) {
        hushed = hush
        PunchSound.hush(hush)
        if (hush) vibrator?.cancel() else again(context)
    }

    /** One short buzz, when nothing rings: the hold counted. */
    @Synchronized
    fun tick(context: Context) {
        if (on.isEmpty()) vibrator(context).vibrate(VibrationEffect.createOneShot(80, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun vibrator(context: Context): Vibrator {
        val app = context.applicationContext
        // Wear OS 3 (API 30) has no VibratorManager.
        @Suppress("DEPRECATION")
        return if (Build.VERSION.SDK_INT >= 31) app.getSystemService(VibratorManager::class.java).defaultVibrator else app.getSystemService(Vibrator::class.java)
    }

    @Synchronized
    fun stop(context: Context, owner: Any) {
        if (!on.remove(owner)) return
        // A button held on the one that stops may have quieted the other too.
        hushed = false
        if (on.isNotEmpty()) return again(context)
        if (listening) context.applicationContext.unregisterReceiver(screenOff)
        listening = false
        vibrator?.cancel()
        vibrator = null
    }
}
