package app.omnitask.notify

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.omnitask.time.*
import kotlinx.datetime.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The night rounds' own lead and span outlive the app, and stay out of the preferences that go to the vault. */
@RunWith(AndroidJUnit4::class)
class PunchNightStoreTest {

    @Test
    fun theNightLeadAndSpanAreKeptOnThisPhoneOnly() {
        val context: Context = ApplicationProvider.getApplicationContext<Application>()
        val before = Scheduler.loadSettings(context)
        try {
            val set = before.copy(
                punchNightOn = true, punchNightFrom = LocalTime.of(22, 30), punchNightTo = LocalTime.of(5, 0), punchNightLeadMinutes = 75,
            )
            Scheduler.saveSettings(context, set)
            assertEquals(set, Scheduler.loadSettings(context))
            assertTrue(Scheduler.prefs(context).all.keys.none { it.contains("punch", ignoreCase = true) || it.contains("nightLead") })
        } finally {
            Scheduler.saveSettings(context, before)
        }
    }
}
