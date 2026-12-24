package app.omnitask.notify

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.omnitask.time.*
import kotlinx.datetime.LocalDateTime
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * "ลองเตือนตอนนี้" as the owner presses it (2026-12-21: "No notify after press the button", nothing in the shade):
 * the try must put the punch reminder up within [PunchAlarm.TEST_SECONDS] and a little, with the screen on and with it
 * off. [PunchLog] says which step it stopped at when it does not. Android emulator only.
 */
@RunWith(AndroidJUnit4::class)
class PunchTryTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext<Application>()
    private val shell get() = InstrumentationRegistry.getInstrumentation().uiAutomation

    private fun run(cmd: String) = shell.executeShellCommand(cmd).close()

    private var before: NotifySettings? = null

    @After
    fun after() {
        PunchAlarm.TEST_IDS.forEach { PunchAlarm.cancel(context, it) }
        before?.let { Scheduler.saveSettings(context, it) }
        run("input keyevent KEYCODE_WAKEUP")
        run("wm dismiss-keyguard")
    }

    private fun tryNow(screenOff: Boolean) {
        if (Build.VERSION.SDK_INT >= 33) shell.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        PunchAlarm.ensureChannel(context)
        before = Scheduler.loadSettings(context)
        val settings = before!!.copy(punchOn = true)
        Scheduler.saveSettings(context, settings)
        Scheduler.punchTest(context, settings)
        // An alarm clock, as a real punch reminder is: the owner's OPPO held the other kind back with the screen locked
        // (2026-12-24). [PunchProbe]'s own alarm clock comes 20 seconds later, so it does not pass for it.
        val left = context.getSystemService(AlarmManager::class.java).nextAlarmClock?.let { it.triggerTime - System.currentTimeMillis() }
        assertTrue("the try is not an alarm clock: the next one is in $left ms", left != null && left <= PunchAlarm.TEST_SECONDS * 1000)
        if (screenOff) run("input keyevent KEYCODE_SLEEP")
        val nm = context.getSystemService(NotificationManager::class.java)
        val until = System.currentTimeMillis() + (PunchAlarm.TEST_SECONDS + 30) * 1000
        var up = false
        while (!up && System.currentTimeMillis() < until) {
            Thread.sleep(500)
            up = nm.activeNotifications.any { it.notification.channelId == PunchAlarm.CHANNEL || it.notification.channelId == PunchAlarm.CHANNEL_STILL }
        }
        val log = PunchLog.entries(context).joinToString("\n") { "${it.at} ${it.id} ${it.step} ${it.note} [${it.state}]" }
        assertTrue("no punch reminder came up (screenOff=$screenOff). Steps kept:\n$log", up)
        // No watch here, so the phone itself must vibrate once the watch had its time to answer.
        val answered = System.currentTimeMillis() + 10_000
        while (PunchAlarm.TEST_IDS.none(PunchAlarm::buzzes) && System.currentTimeMillis() < answered) Thread.sleep(200)
        assertTrue("the reminder came up but the phone stays still with no watch (screenOff=$screenOff)", PunchAlarm.TEST_IDS.any(PunchAlarm::buzzes))
        // On the vibrating channel by then, whose vibration does not need the app.
        val vibrating = System.currentTimeMillis() + 3_000
        fun onVibrating() = nm.activeNotifications.any { it.notification.channelId == PunchAlarm.CHANNEL && it.notification.flags and Notification.FLAG_INSISTENT != 0 }
        while (!onVibrating() && System.currentTimeMillis() < vibrating) Thread.sleep(200)
        assertTrue("the reminder stays on the still channel with no watch (screenOff=$screenOff)", onVibrating())
    }

    @Test
    fun tryComesUpWithTheScreenOn() = tryNow(screenOff = false)

    @Test
    fun tryComesUpWithTheScreenOff() = tryNow(screenOff = true)

    /** Swiped away it comes back and buzzes on; after a hold it stays away (owner, 2026-12-24, "กดค้างทุกทาง"). */
    @Test
    fun swipedAwayItComesBack() {
        tryNow(screenOff = false)
        val nm = context.getSystemService(NotificationManager::class.java)
        fun up() = nm.activeNotifications.firstOrNull { it.notification.channelId == PunchAlarm.CHANNEL || it.notification.channelId == PunchAlarm.CHANNEL_STILL }
        fun swipe(n: Notification, tag: String?, id: Int) {
            nm.cancel(tag, id)
            n.deleteIntent.send()
        }
        val first = up()!!
        swipe(first.notification, first.tag, first.id)
        val until = System.currentTimeMillis() + 20_000
        fun back() = up()?.let { it.postTime > first.postTime } == true
        while (!back() && System.currentTimeMillis() < until) Thread.sleep(200)
        assertTrue("swiped away, it did not come back", back())
        // The wake that brought it back is over by then.
        Thread.sleep(3_000)
        assertTrue("it came back but the phone is still", PunchAlarm.TEST_IDS.any(PunchAlarm::buzzes))
        PunchAlarm.TEST_IDS.forEach { PunchAlarm.cancel(context, it) }
        first.notification.deleteIntent.send()
        Thread.sleep(5_000)
        assertTrue("it came back after it was ended", up() == null)
    }

    /** The two extra alarms and the watch of the app ([PunchProbe]) all end in the log, with the screen off too. */
    @Test
    fun aTryKeepsWhatItsExtraAlarmsDid() {
        val since = LocalDateTime.now()
        tryNow(screenOff = true)
        val wanted = setOf(PunchLog.Step.PROBES_SET, PunchLog.Step.PROBE_CLOCK, PunchLog.Step.PROBE_SERVICE, PunchLog.Step.WATCHED)
        val until = System.currentTimeMillis() + 100_000
        var kept = emptyList<PunchLog.Entry>()
        while (System.currentTimeMillis() < until) {
            kept = PunchLog.entries(context).filter { it.at >= since }
            if (kept.map { it.step }.containsAll(wanted)) break
            Thread.sleep(1_000)
        }
        assertTrue("missing ${wanted - kept.map { it.step }.toSet()}: $kept", kept.map { it.step }.containsAll(wanted))
    }
}
