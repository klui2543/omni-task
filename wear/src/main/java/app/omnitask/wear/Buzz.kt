package app.omnitask.wear

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * The watch's one vibrator, shared by the wake alarm and the punch reminder: it stops when the last of them
 * is off. Android stops an app's vibration when the screen is put to sleep (a palm on the watch), so it starts again then.
 */
object Buzz {
    val ALARM: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    private val on = HashSet<Any>()
    private var vibrator: Vibrator? = null

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            Handler(Looper.getMainLooper()).postDelayed({ again(context) }, 500)
        }
    }

    @Synchronized
    fun start(context: Context, owner: Any) {
        if (on.isEmpty()) context.applicationContext.registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
        on += owner
        again(context)
    }

    @Synchronized
    private fun again(context: Context) {
        if (on.isEmpty()) return
        val v = context.applicationContext.getSystemService(VibratorManager::class.java).defaultVibrator
        vibrator = v
        @Suppress("DEPRECATION")
        v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 900, 400), 0), ALARM)
    }

    @Synchronized
    fun stop(context: Context, owner: Any) {
        if (!on.remove(owner) || on.isNotEmpty()) return
        context.applicationContext.unregisterReceiver(screenOff)
        vibrator?.cancel()
        vibrator = null
    }
}
