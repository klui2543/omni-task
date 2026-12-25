package app.omnitask.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.omnitask.MainActivity
import app.omnitask.PunchActivity
import app.omnitask.R
import app.omnitask.model.PunchClock
import app.omnitask.model.tr
import kotlinx.datetime.LocalDateTime
import java.time.ZoneId
import app.omnitask.time.*

/**
 * The card in the notification shade that counts down to the next punch (owner's pick ก, 2026-12-21: one card, always
 * up while the punch clock switch is on). It is quiet (no sound, no vibration, no full screen: its own low channel,
 * apart from the reminder's), the number runs by itself ([NotificationCompat.Builder.setChronometerCountDown]), and its
 * second line says the punch after that one, or why the alarm will not ring as it should ([PunchAlarm.tryBlock]).
 * "ทาบแล้ว" logs the punch like the reminder's button does ([PunchAlarm.done]), so the
 * card moves on to the next one, and a punch in said early is asked about again before work. Every plan ([Scheduler.reschedule]) calls [update], so it follows the calendars.
 */
object PunchCountdown {

    private const val TAG = "PunchCountdown"
    const val CHANNEL = "punch-countdown"
    private const val TAG_NOTIFICATION = "punch-countdown"
    private const val NOTIFICATION_ID = 7_431

    fun ensureChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, tr("นับถอยหลังทาบบัตร", "Punch clock countdown"), NotificationManager.IMPORTANCE_LOW).apply {
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /** Puts the card up for [next], or takes it down when there is none (the switch off, nothing ahead). */
    fun update(context: Context, next: PunchClock.Next?, now: LocalDateTime, after: PunchClock.Next? = null) {
        val nm = NotificationManagerCompat.from(context)
        if (next == null) return nm.cancel(TAG_NOTIFICATION, NOTIFICATION_ID)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "punch countdown not shown: notifications are not allowed")
            return
        }
        ensureChannel(context)
        // A card that says the full screen permission is gone opens that permission's page; any other opens the app.
        val toPermission = Build.VERSION.SDK_INT >= 34 && PunchAlarm.tryBlock(context) == PunchAlarm.TryBlock.NO_FULL_SCREEN
        val open = PendingIntent.getActivity(
            context, 0,
            if (toPermission) app.omnitask.ui.fullScreenSettingsIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            else Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val id = next.id
        // A round whose end is asked on the punch-in screen: "ทาบแล้ว" opens the screen, as on the reminder.
        val logged = if (next.kind == PunchClock.Kind.IN && next.block.askEnd) {
            PendingIntent.getActivity(
                context, id.hashCode(), PunchActivity.intent(context, id, next.block.encode()),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        } else {
            broadcast(context, PunchAlarm.ACTION_DONE, id)
        }
        val problem = problem(context)
        val line = problem ?: after?.let { PunchClock.nextAfter(it, now) }
        val b = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(PunchClock.nextTitle(next))
            .setContentText(line)
            .setStyle(line?.let { NotificationCompat.BigTextStyle().bigText(it) })
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(true)
            .setWhen(next.target.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
            .setUsesChronometer(true)
            .setChronometerCountDown(true)
            .setContentIntent(open)
            .addAction(0, tr("ทาบแล้ว", "Punched"), logged)
            // This round's reminder is not rung again, and unlike "ทาบแล้ว" not asked about before work either.
            .addAction(0, tr("ข้ามรอบนี้", "Skip this one"), broadcast(context, PunchAlarm.ACTION_SKIP, id, request = 1))
        nm.notify(TAG_NOTIFICATION, NOTIFICATION_ID, b.build())
    }

    /** Why the alarm will not ring as it should, in a line for the card; null when nothing stops it. */
    fun problem(context: Context): String? = when (PunchAlarm.tryBlock(context)) {
        null, PunchAlarm.TryBlock.NOTIFICATIONS_OFF -> null
        PunchAlarm.TryBlock.CHANNEL_LOW -> tr("⚠ เตือนจะไม่เด้ง: ช่องแจ้งเตือนทาบบัตรถูกลดระดับ แตะเพื่อแก้", "⚠ The alarm will not pop up: its channel was turned down. Tap to fix")
        PunchAlarm.TryBlock.NO_FULL_SCREEN -> tr("⚠ เตือนจะไม่เด้งเต็มจอ: สิทธิ์เต็มจอหาย แตะเพื่อเปิดสิทธิ์", "⚠ No full screen: not allowed yet. Tap to fix")
        PunchAlarm.TryBlock.NO_EXACT -> tr("⚠ เตือนอาจมาช้า: ยังไม่ได้อนุญาตปลุกตรงเวลา แตะเพื่อแก้", "⚠ The alarm may be late: exact alarms not allowed. Tap to fix")
    }

    private fun broadcast(context: Context, action: String, id: String, request: Int = 0): PendingIntent =
        PendingIntent.getBroadcast(
            context, request, PunchAlarm.intent(context, action, id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}
