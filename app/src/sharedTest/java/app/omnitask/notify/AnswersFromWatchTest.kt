package app.omnitask.notify

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.omnitask.data.PartnerAnswers
import app.omnitask.model.WatchFree
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** What is said about the partner on the watch and on the phone: the later one counts, and each answer of the watch once. */
@RunWith(AndroidJUnit4::class)
class AnswersFromWatchTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext<Application>()

    private fun clear() = listOf("omni-watch-answers", "omni-partner-answers").forEach { context.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit() }

    @Before fun before() = clear()

    @After fun after() = clear()

    private fun hear(title: String, busy: Boolean, at: Long) = AnswersFromWatch.keep(context, WatchFree.render(listOf(WatchFree.Answer(title, busy, at))))

    @Test
    fun anAnswerIsKeptOnceUnderTheNameItWasAskedBy() {
        assertTrue(hear("Ambu กินเลี้ยง ", true, 100))
        assertEquals(100L, AnswersFromWatch.heard(context))
        assertEquals(mapOf("ambu กินเลี้ยง" to true), PartnerAnswers.all(context))
        // Taken back here, and the watch sends the old one again.
        PartnerAnswers.set(context, "Ambu กินเลี้ยง", null)
        assertFalse(hear("Ambu กินเลี้ยง ", true, 100))
        assertEquals(emptyMap<String, Boolean>(), PartnerAnswers.all(context))
    }

    @Test
    fun theLaterAnswerCountsWhereverItWasGiven() {
        val now = System.currentTimeMillis()
        PartnerAnswers.set(context, "ก", false)
        // Given on the watch an hour before, out of reach until now: heard, but the one here stays.
        assertTrue(hear("ก", true, now - 3_600_000))
        assertEquals(mapOf("ก" to false), PartnerAnswers.all(context))
        // From a watch whose clock is ahead, and then changed here.
        hear("ก", true, now + 3_600_000)
        assertEquals(mapOf("ก" to true), PartnerAnswers.all(context))
        PartnerAnswers.set(context, "ก", false)
        assertEquals(mapOf("ก" to false), PartnerAnswers.all(context))
    }
}
