package app.omnitask.notify

import android.content.Context
import app.omnitask.data.PartnerAnswers
import app.omnitask.model.WatchFree
import app.omnitask.widget.FreeTimeWidget
import kotlinx.coroutines.runBlocking

/** Keeps what the owner said on the watch about the partner's all-day entries with what was said on the phone ([PartnerAnswers]). */
object AnswersFromWatch {
    private const val HEARD = "heard"

    private fun prefs(context: Context) = context.getSharedPreferences("omni-watch-answers", Context.MODE_PRIVATE)

    /** The time of the last answer kept, as the next schedule tells the watch. */
    fun heard(context: Context): Long = prefs(context).getLong(HEARD, 0)

    /** Each answer counts once: the watch sends one again until it knows it was heard, and the owner may have changed it here since. */
    @Synchronized
    internal fun keep(context: Context, text: String?): Boolean {
        val news = WatchFree.parse(text).filter { it.at > heard(context) }.sortedBy { it.at }
        news.forEach { PartnerAnswers.set(context, it.title, it.busy, it.at) }
        if (news.isNotEmpty()) prefs(context).edit().putLong(HEARD, news.last().at).commit()
        return news.isNotEmpty()
    }

    /** Ends when the watch was told, as the phone may freeze the app after it. */
    fun received(context: Context, text: String?) {
        if (!keep(context, text)) return
        runBlocking {
            DialToWatch.sendNow(context)
            FreeTimeWidget.refresh(context)
        }
    }
}
