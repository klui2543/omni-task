package app.omnitask.wear.face

import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.wear.watchfacepush.WatchFacePushManager
import androidx.wear.watchfacepush.WatchFacePushManagerFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import app.omnitask.wear.R

/**
 * Puts the calendar watch face (wear/face, carried as an asset) on the watch and makes it the active one, or says what
 * stopped it. Opened from its own icon; a newer face in an update of Omni Watch goes on when it is opened again.
 */
class FaceActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var button: Button
    private var step: Job? = null
    private val push: WatchFacePushManager by lazy { WatchFacePushManagerFactory.createWatchFacePushManager(this) }

    private val askToSet = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) run(::activate) else say(getString(R.string.face_by_hand))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 15f
            setTextColor(Color.WHITE)
        }
        button = Button(this).apply {
            text = getString(R.string.face_use)
            isEnabled = false
            setOnClickListener {
                if (checkSelfPermission(SET_ACTIVE) == PackageManager.PERMISSION_GRANTED) run(::activate)
                else askToSet.launch(SET_ACTIVE)
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.BLACK)
            val side = resources.displayMetrics.widthPixels / 7
            setPadding(side, 0, side, 0)
            addView(status)
            addView(button)
        })
    }

    override fun onStart() {
        super.onStart()
        // Watch Face Push came with Wear OS 6.
        if (Build.VERSION.SDK_INT < 36) return say(getString(R.string.face_old_watch))
        run(::install)
        // The schedule may have come before this app did; it redraws the face too.
        DialStore.redraw(this)
        DialStore.catchUp(applicationContext)
    }

    private fun say(text: String) {
        status.text = text
    }

    private fun run(work: suspend () -> Unit) {
        button.isEnabled = false
        val before = step
        step = lifecycleScope.launch {
            // One at a time: coming back from the permission question starts both steps.
            before?.join()
            button.isEnabled = false
            try {
                withTimeout(WAIT_MS) { work() }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "The watch did not answer", e)
                say(getString(R.string.face_no_answer))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Watch face step failed", e)
                say(getString(R.string.face_failed, e.message ?: e.javaClass.simpleName) + "\n" + getString(R.string.face_by_hand))
            }
            button.isEnabled = true
        }
    }

    private suspend fun installed() =
        push.listWatchFaces().installedWatchFaceDetails.firstOrNull { it.packageName == getString(R.string.face_package) }

    private suspend fun install() {
        say(getString(R.string.face_putting))
        val token = getString(R.string.face_token)
        val apk = withContext(Dispatchers.IO) {
            File(cacheDir, "face.apk").also { f ->
                assets.open("default_watchface.apk").use { from -> f.outputStream().use(from::copyTo) }
            }
        }
        val version = packageManager.getPackageArchiveInfo(apk.path, 0)?.longVersionCode ?: error("no watch face in this app")
        val there = installed()
        if (there == null || there.versionCode < version) {
            ParcelFileDescriptor.open(apk, ParcelFileDescriptor.MODE_READ_ONLY).use { file ->
                if (there == null) push.addWatchFace(file, token) else push.updateWatchFace(there.slotId, file, token)
            }
        }
        say(if (push.isWatchFaceActive(getString(R.string.face_package))) getString(R.string.face_in_use) else getString(R.string.face_there))
    }

    private suspend fun activate() {
        val face = installed() ?: return say(getString(R.string.face_missing))
        try {
            push.setWatchFaceAsActive(face.slotId)
        } catch (e: WatchFacePushManager.SetWatchFaceAsActiveException) {
            // The watch lets an app do this only once; after that the owner picks the face.
            Log.w(TAG, "Not set as active", e)
            return say(getString(R.string.face_by_hand))
        }
        say(getString(R.string.face_in_use))
    }

    private companion object {
        const val TAG = "FaceActivity"
        const val WAIT_MS = 60_000L
        const val SET_ACTIVE = "com.google.wear.permission.SET_PUSHED_WATCH_FACE_AS_ACTIVE"
    }
}
