package app.omnitask.data

import android.content.Context
import app.omnitask.model.FreeTime

/**
 * What the owner said about the partner's all-day entries whose names do not say whether they take the day ("Or let me
 * tick yes or no if not sure", 2026-12-23): true for busy that day. Kept by name ([FreeTime.askKey]) on this phone
 * only, like whose calendar is whose.
 */
object PartnerAnswers {
    private const val PREFS = "omni-partner-answers"
    private const val TIME = "time of "

    fun all(context: Context): Map<String, Boolean> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.mapNotNull { (k, v) -> (v as? Boolean)?.let { k to it } }.toMap()

    /**
     * Keeps the answer for [title] that was given at [at]; null takes it back, so it is asked again. One given on the watch
     * out of reach can come after a later one given here, which then stays.
     */
    @Synchronized
    fun set(context: Context, title: String, busy: Boolean?, at: Long = System.currentTimeMillis()) {
        val kept = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = FreeTime.askKey(title)
        // Beside the answers, which [all] tells apart by their kind.
        val time = "$TIME$key"
        if (at < kept.getLong(time, 0)) return
        val prefs = kept.edit().putLong(time, at)
        if (busy == null) prefs.remove(key) else prefs.putBoolean(key, busy)
        prefs.apply()
    }
}
