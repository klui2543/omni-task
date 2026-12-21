package app.omnitask.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import app.omnitask.model.tr
import app.omnitask.notify.PunchAlarm
import app.omnitask.notify.PunchStore

/**
 * The red strip at the top of the app (owner's pick ก, 2026-12-22) while the punch clock is on and Android 14's full
 * screen permission is gone (it went after an update): "เปิดสิทธิ์" opens that permission's own page for this app.
 * Checked again every time the app comes back, so it goes once the permission is given.
 */
@Composable
fun PunchPermStrip() {
    val context = LocalContext.current
    var checked by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { checked++ }
    val missing = remember(checked) { PunchStore.isOn(context) && PunchAlarm.tryBlock(context) == PunchAlarm.TryBlock.NO_FULL_SCREEN }
    if (!missing) return
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(C.redSoft)
            .clickable { openFullScreenSettings(context) }.padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            tr("เตือนทาบบัตรยังเด้งเต็มจอไม่ได้ สิทธิ์เต็มจอหาย", "The punch reminder cannot open full screen: that permission is gone"),
            Modifier.weight(1f), color = C.red, fontSize = TS.caption,
        )
        Text(tr("เปิดสิทธิ์ ›", "Allow ›"), color = C.red, fontSize = TS.caption, fontWeight = FontWeight.Bold)
    }
}

/** Opens Android 14's page for this app's full screen permission; the notification settings list it too. */
fun openFullScreenSettings(context: android.content.Context) {
    if (Build.VERSION.SDK_INT < 34) return
    context.startActivity(fullScreenSettingsIntent(context).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

fun fullScreenSettingsIntent(context: android.content.Context): Intent =
    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}"))
