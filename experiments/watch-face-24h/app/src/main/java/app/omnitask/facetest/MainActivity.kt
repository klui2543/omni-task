package app.omnitask.facetest

import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.Color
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
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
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

/** Puts the watch face on the watch and makes it the active one, or says what stopped it. */
class MainActivity : ComponentActivity() {
    private lateinit var status: TextView
    private lateinit var button: Button
    private var step: Job? = null
    private val push: WatchFacePushManager by lazy { WatchFacePushManagerFactory.createWatchFacePushManager(this) }

    private val askToSet = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) run(::activate) else say(BY_HAND)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        status = TextView(this).apply {
            gravity = Gravity.CENTER
            textSize = 15f
            setTextColor(Color.WHITE)
        }
        button = Button(this).apply {
            text = getString(R.string.set_face)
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
        run(::install)
        // Fresh pictures whenever the app is opened, in case the watch has not asked for a while.
        for (source in listOf(BigPicture::class.java, SmallPicture::class.java)) {
            ComplicationDataSourceUpdateRequester.create(this, ComponentName(this, source)).requestUpdateAll()
        }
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
                say("นาฬิกาไม่ตอบ ปิดแอปนี้แล้วเปิดใหม่")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Watch face step failed", e)
                say("ไม่สำเร็จ: ${e.message ?: e.javaClass.simpleName}\n$BY_HAND")
            }
            button.isEnabled = true
        }
    }

    private suspend fun installed() =
        push.listWatchFaces().installedWatchFaceDetails.firstOrNull { it.packageName == getString(R.string.face_package) }

    private suspend fun install() {
        say("กำลังใส่หน้าปัด")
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
        say(if (push.isWatchFaceActive(getString(R.string.face_package))) IN_USE else "ใส่หน้าปัดแล้ว\nกดปุ่มเพื่อใช้")
    }

    private suspend fun activate() {
        val face = installed() ?: return say("ยังไม่มีหน้าปัด เปิดแอปนี้ใหม่")
        try {
            push.setWatchFaceAsActive(face.slotId)
        } catch (e: WatchFacePushManager.SetWatchFaceAsActiveException) {
            // The watch lets an app do this only once; after that the owner picks the face.
            Log.w(TAG, "Not set as active", e)
            return say(BY_HAND)
        }
        say(IN_USE)
    }

    private companion object {
        const val TAG = "FaceTest"
        const val WAIT_MS = 60_000L
        const val SET_ACTIVE = "com.google.wear.permission.SET_PUSHED_WATCH_FACE_AS_ACTIVE"
        const val IN_USE = "ใช้หน้าปัดนี้อยู่\nกดปุ่มข้างกลับไปดูได้เลย"
        const val BY_HAND = "กดค้างที่หน้าปัดเดิม แล้วเลือก ลองหน้าปัด 12 ชม."
    }
}
