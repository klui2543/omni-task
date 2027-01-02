package app.omnitask.notify
import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.omnitask.model.PunchClock
import app.omnitask.time.*
import kotlinx.datetime.LocalDateTime
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/** The deck of unfinished work keeps out of the way of a punch reminder, and not for ever. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class NagLaterTest {
    @Test
    fun itWaitsForAPunchReminderForAnHourAtMost() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val now = LocalDateTime.now()
        AlarmReceiver.ensureChannels(context)
        NagStore.save(context, Scheduler.loadSettings(context).copy(nagOn = true))
        PunchAlarm.ring(context, "punch-out:x", PunchClock.Block(now.minusMinutes(480), now.minusMinutes(20)).encode(), still = false)
        fun put() = Shadows.shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms
            .any { "nag-later" in Shadows.shadowOf(it.operation).savedIntent.data.toString() }
        NagAlarm.ring(context, "nag-later", now.minusMinutes(50).toString())
        check(!put())
        NagAlarm.ring(context, "nag-later", now.minusMinutes(15).toString())
        check(put())
        check(NagStore.kept(context).deck == null)
    }
}
