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

    fun all(context: Context): Map<String, Boolean> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.mapNotNull { (k, v) -> (v as? Boolean)?.let { k to it } }.toMap()

    /** Keeps the answer for [title]; null takes it back, so it is asked again. */
    fun set(context: Context, title: String, busy: Boolean?) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        val key = FreeTime.askKey(title)
        if (busy == null) prefs.remove(key) else prefs.putBoolean(key, busy)
        prefs.apply()
    }
}
