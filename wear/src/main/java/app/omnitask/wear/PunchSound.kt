package app.omnitask.wear

import android.content.Context
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.util.Log

/**
 * The punch reminder's sound, on only where the owner switched it on at the watch app's first page (2026-12-26):
 * the watch's alarm sound, looping while the reminder rings, quiet with the buzz while a button is held.
 */
object PunchSound {
    private const val PREFS = "punch_sound"
    private const val KEY = "on"

    private var player: MediaPlayer? = null

    fun on(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun set(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
        if (!on) stop()
    }

    @Synchronized
    fun start(context: Context) {
        stop()
        if (on(context)) player = alarmSound(context)
    }

    @Synchronized
    fun hush(hush: Boolean) {
        player?.runCatching { if (hush) pause() else start() }
    }

    @Synchronized
    fun stop() {
        player?.runCatching { stop(); release() }
        player = null
    }
}

/** The watch's own alarm sound, looping and already playing; null on a watch without a speaker or sound. */
fun alarmSound(context: Context): MediaPlayer? {
    val uri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        ?: return null
    val player = MediaPlayer()
    return runCatching {
        player.setAudioAttributes(Buzz.ALARM)
        player.setDataSource(context, uri)
        player.isLooping = true
        player.prepare()
        player.start()
        player
    }.onFailure {
        Log.w("PunchSound", "could not play the alarm sound", it)
        player.release()
    }.getOrNull()
}
