package app.omnitask.ui

import android.content.Intent
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.omnitask.install.InstallActivity
import app.omnitask.install.NewVersion
import app.omnitask.model.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The strip at the top of the app for a newer Omni in Download: "ติดตั้ง" installs it through Omni, so the permissions
 * stay. Until Omni may look in Download it asks for that instead. Looked again every time the app comes back.
 */
@Composable
fun UpdateStrip() {
    if (!NewVersion.possible) return
    val context = LocalContext.current
    var checked by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { checked++ }
    val allowed = remember(checked) { NewVersion.allowed() }
    var found by remember { mutableStateOf<NewVersion.Found?>(null) }
    LaunchedEffect(checked) {
        found = withContext(Dispatchers.IO) { runCatching { NewVersion.find(context.applicationContext) }
                .onFailure { Log.w("NewVersion", "could not look in Download", it) }.getOrNull() }
    }
    val new = found
    val now = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
    if (allowed == false) {
        Strip(
            tr("ให้ Omni หารุ่นใหม่เอง", "Let Omni find new versions"),
            tr("ต้องอนุญาตให้ดูไฟล์ในโฟลเดอร์ Download", "It needs to see the files in Download"),
            tr("อนุญาต ›", "Allow ›"),
        ) {
            if (!NewVersion.openAccessPage(context)) {
                Toast.makeText(context, tr("เปิดหน้าสิทธิ์ของ Android ไม่ได้", "Could not open Android's permission page"), Toast.LENGTH_LONG).show()
            }
        }
    } else if (new != null) {
        Strip(
            tr("มีรุ่นใหม่ ${new.name}", "New version ${new.name}"),
            tr("ตอนนี้ใช้ $now สิทธิ์ที่เปิดไว้ไม่หาย", "Now $now. Your permissions stay"),
            tr("ติดตั้ง ›", "Install ›"),
        ) { context.startActivity(Intent(context, InstallActivity::class.java).putExtra(InstallActivity.PATH, new.path)) }
    }
}

@Composable
private fun Strip(title: String, sub: String, action: String, onTap: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(C.accentSoft)
            .border(1.dp, C.accent, RoundedCornerShape(12.dp))
            .clickable(onClick = onTap).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = C.text, fontSize = TS.body, fontWeight = FontWeight.Bold)
            Text(sub, color = C.text2, fontSize = TS.caption)
        }
        Text(action, color = C.accent, fontSize = TS.caption, fontWeight = FontWeight.Bold)
    }
}
