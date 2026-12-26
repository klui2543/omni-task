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
     * Keeps the answer for [title]; null takes it back, so it is asked again. [at]: when it was given on the watch, whose
     * answer can come after a later one given here, which then stays; null for one given here now.
     */
    @Synchronized
    fun set(context: Context, title: String, busy: Boolean?, at: Long? = null) {
        val kept = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val key = FreeTime.askKey(title)
        // Beside the answers, which [all] tells apart by their kind.
        val time = "$TIME$key"
        val last = kept.getLong(time, 0)
        if (at != null && at < last) return
        // Later than the one before it, also when the watch's clock is ahead.
        val prefs = kept.edit().putLong(time, at ?: maxOf(System.currentTimeMillis(), last + 1))
        if (busy == null) prefs.remove(key) else prefs.putBoolean(key, busy)
        prefs.apply()
    }
}
