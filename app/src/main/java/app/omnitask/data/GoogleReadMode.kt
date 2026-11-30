package app.omnitask.data

import android.content.Context

/**
 * The switch for the calendars read straight from Google ([GoogleOnlyCalendars]): off until the owner switches it on
 * in Settings (owner 30 Nov: the first build that read them on every start closed itself on the owner's phone, so the
 * new path starts off, as every new path should). Kept on this phone in its preferences, which every reader (screens,
 * widgets, the lock card, reminders) asks through [isOn], the one place it is read.
 */
object GoogleReadMode {
    private const val PREFS = "omni-google-read"
    private const val KEY = "on"

    fun isOn(context: Context): Boolean =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun set(context: Context, value: Boolean) {
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply()
    }
}
