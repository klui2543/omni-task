package app.omnitask.install

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import app.omnitask.MainActivity
import app.omnitask.R
import app.omnitask.model.Lang
import app.omnitask.model.load
import app.omnitask.model.tr
import app.omnitask.notify.AlarmReceiver
import app.omnitask.notify.PunchAlarm
import app.omnitask.notify.PunchStore
import java.io.File

/**
 * Omni installing its own new version (owner's pick "มีทั้งสองทาง", 2026-12-23). Android's own installer turns the full
 * screen permission off on every install from a file; an installer may say what it should be, so Omni installs the
 * update itself and asks for it to stay on when it is on. It is never turned on for someone who has it off, only this
 * app's own package is accepted, and Android still asks before installing and refuses another signing key.
 */
object SelfInstall {
    private const val TAG = "SelfInstall"
    private const val PREFS = "self_install"
    private const val PENDING = "pending"

    /** What went wrong, in the owner's words; null while nothing has. */
    var error by mutableStateOf<String?>(null)

    /** Set once Android is done with a try that did not replace the app: the install screen closes. */
    var cancelled by mutableStateOf(false)

    /** A new try starts with nothing left from the last one. */
    fun reset() {
        error = null
        cancelled = false
    }

    /** Copies [uri] and hands it to Android's package installer. Reads the whole file, so never on the main thread. */
    fun install(context: Context, uri: Uri) {
        reset()
        runCatching { commit(context.applicationContext, uri) }.onFailure {
            Log.e(TAG, "could not install", it)
            error = tr("ติดตั้งไม่ได้: ", "Could not install: ") + (it.message ?: it.javaClass.simpleName)
        }
    }

    private fun commit(context: Context, uri: Uri) {
        val file = File.createTempFile("update", ".apk", context.cacheDir)
        try {
            val input = context.contentResolver.openInputStream(uri) ?: kotlin.error(tr("เปิดไฟล์ไม่ได้", "cannot open the file"))
            input.use { from -> file.outputStream().use { from.copyTo(it) } }
            val pm = context.packageManager
            val apk = pm.getPackageArchiveInfo(file.path, PackageManager.GET_CONFIGURATIONS)
            if (apk == null || !NewVersion.isPhoneApp(context, apk)) {
                error = tr("ไฟล์นี้ไม่ใช่ APK ของ Omni มือถือ", "This file is not an APK of Omni for the phone")
                return
            }
            val installer = pm.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(context.packageName)
            if (Build.VERSION.SDK_INT >= 34) {
                params.setPermissionState(
                    Manifest.permission.USE_FULL_SCREEN_INTENT,
                    if (PunchAlarm.canFullScreen(context)) PackageInstaller.SessionParams.PERMISSION_STATE_GRANTED
                    else PackageInstaller.SessionParams.PERMISSION_STATE_DEFAULT,
                )
            }
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                try {
                    session.openWrite("omni.apk", 0, file.length()).use { out ->
                        file.inputStream().use { it.copyTo(out) }
                        session.fsync(out)
                    }
                    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(PENDING, true).commit()
                    val result = PendingIntent.getBroadcast(
                        context, id, Intent(context, InstallReceiver::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
                    )
                    session.commit(result.intentSender)
                } catch (e: Exception) {
                    session.abandon()
                    throw e
                }
            }
        } finally {
            file.delete()
        }
    }

    /** The install did not go through: nothing to announce at the next replace. */
    internal fun forget(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(PENDING).apply()
    }

    /** After this app is replaced by its own install: says so, and whether the full screen permission is still on. */
    fun replaced(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(PENDING, false)) return
        forget(context)
        Lang.load(context)
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        val text = when {
            !PunchStore.isOn(context) -> tr("แตะเพื่อเปิดแอป", "Tap to open the app")
            PunchAlarm.canFullScreen(context) -> tr("สิทธิ์เต็มจอ: ยังเปิดอยู่", "Full screen permission: still on")
            else -> tr("สิทธิ์เต็มจอ: ปิดอยู่ เปิดแอปแล้วแตะแถบแดง", "Full screen permission: off. Open the app and tap the red strip")
        }
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val note = NotificationCompat.Builder(context, AlarmReceiver.CHANNEL_DIGEST)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(tr("Omni อัปเดตแล้ว", "Omni is updated"))
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(TAG.hashCode(), note) }
            .onFailure { Log.w(TAG, "could not say the app is updated", it) }
    }
}

/** What Android's installer answers: it wants the owner's yes, or the install ended without replacing the app. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Lang.load(context)
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val ask = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                runCatching { context.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure {
                    Log.e("SelfInstall", "could not ask", it)
                    SelfInstall.error = tr("เปิดหน้ายืนยันของ Android ไม่ได้", "Could not open Android's confirm page")
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                SelfInstall.forget(context)
                SelfInstall.cancelled = true
            }
            else -> {
                SelfInstall.forget(context)
                SelfInstall.error = tr("ติดตั้งไม่สำเร็จ ", "Install failed ") +
                    "($status ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()})"
            }
        }
    }
}
