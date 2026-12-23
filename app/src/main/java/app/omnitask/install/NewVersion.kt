package app.omnitask.install

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Log
import androidx.core.content.pm.PackageInfoCompat
import java.io.File

/**
 * A newer Omni waiting in the Download folder (owner's pick "ดูใน Download ให้เอง", 2026-12-24). Reading that folder
 * takes Android 11's all files access; Omni looks there for APK files only.
 */
object NewVersion {
    private const val TAG = "NewVersion"

    /** The APK to offer: where it is, and the version it would bring. */
    data class Found(val path: String, val name: String, val code: Long)

    /** What each file turned out to be, so a file is opened once; a file still downloading changes its key. */
    private val read = HashMap<String, Found?>()

    /** Before Android 11 there is no such access to ask for, and nothing is looked for. */
    val possible: Boolean get() = Build.VERSION.SDK_INT >= 30

    /** Null when Android cannot say (no storage volume, as under the unit tests): then nothing is shown or asked. */
    fun allowed(): Boolean? {
        if (Build.VERSION.SDK_INT < 30) return false
        return runCatching { Environment.isExternalStorageManager() }
            .onFailure { Log.w(TAG, "cannot tell whether files may be read", it) }.getOrNull()
    }

    /** Android's page where the owner turns the access on for this app. */
    fun openAccessPage(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        val own = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
        return runCatching { context.startActivity(own) }
            .recoverCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
            .onFailure { Log.w(TAG, "could not open the files access page", it) }.isSuccess
    }

    /** The newest APK of this app in Download (or a folder right under it) that is newer than the installed one. */
    @Synchronized
    fun find(context: Context): Found? {
        if (allowed() != true) return null
        val pm = context.packageManager
        val installed = PackageInfoCompat.getLongVersionCode(pm.getPackageInfo(context.packageName, 0))
        @Suppress("DEPRECATION")
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return downloads.walkTopDown().maxDepth(2)
            // A leading dot is Android's own name for a file in the bin or still downloading.
            .filter { it.isFile && !it.name.startsWith(".") && it.extension.equals("apk", ignoreCase = true) }
            .mapNotNull { file ->
                val key = "${file.path}|${file.length()}|${file.lastModified()}"
                if (!read.containsKey(key)) read[key] = look(context, file)
                read[key]
            }
            .filter { it.code > installed }
            .maxByOrNull { it.code }
    }

    private fun look(context: Context, file: File): Found? {
        val apk = context.packageManager.getPackageArchiveInfo(file.path, PackageManager.GET_CONFIGURATIONS) ?: return null
        if (!isPhoneApp(context, apk)) return null
        return Found(file.path, apk.versionName.orEmpty(), PackageInfoCompat.getLongVersionCode(apk))
    }

    /** This app's own phone APK. The watch app has the same package name, and would replace this one if installed here. */
    fun isPhoneApp(context: Context, apk: PackageInfo): Boolean =
        apk.packageName == context.packageName && apk.reqFeatures.orEmpty().none { it.name == PackageManager.FEATURE_WATCH }
}
