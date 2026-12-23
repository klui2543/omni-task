package app.omnitask.install

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import app.omnitask.model.Appearance
import app.omnitask.model.Lang
import app.omnitask.model.load
import app.omnitask.model.tr
import app.omnitask.ui.C
import app.omnitask.ui.OmniTheme
import app.omnitask.ui.TS
import java.io.File
import kotlin.concurrent.thread

/**
 * The APK opened with Omni, or picked in Settings: a small box over whatever was on screen while [SelfInstall] hands it
 * to Android, which then asks by itself.
 */
class InstallActivity : ComponentActivity() {
    companion object {
        const val PATH = "path"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Lang.load(this)
        Appearance.load(this)
        // Opened with Omni, or picked in Settings: the uri. From the strip in the app: the file's path in Download.
        val uri: Uri? = intent?.data ?: intent?.getStringExtra(PATH)?.let { Uri.fromFile(File(it)) }
        if (uri == null) {
            finish()
            return
        }
        // Made again (the screen turned): the install already going is left to go on.
        if (savedInstanceState == null) {
            SelfInstall.reset()
            val app = applicationContext
            thread { SelfInstall.install(app, uri) }
        }
        setContent {
            OmniTheme {
                LaunchedEffect(SelfInstall.cancelled) { if (SelfInstall.cancelled) finish() }
                val error = SelfInstall.error
                AlertDialog(
                    onDismissRequest = { if (SelfInstall.error != null) finish() },
                    containerColor = C.raised,
                    title = { Text(tr("ลง Omni รุ่นใหม่", "Install the new Omni")) },
                    text = { Text(error ?: tr("กำลังเตรียมติดตั้ง แล้ว Android จะถามยืนยัน", "Getting ready; Android will ask to confirm"), color = if (error == null) C.text2 else C.red, fontSize = TS.body) },
                    confirmButton = { TextButton(onClick = { finish() }) { Text(tr("ปิด", "Close"), color = C.accent) } },
                )
            }
        }
    }
}
