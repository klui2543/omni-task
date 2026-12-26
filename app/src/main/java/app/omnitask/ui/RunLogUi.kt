package app.omnitask.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import app.omnitask.data.RunLogSync
import app.omnitask.widget.FreeTimeWidget
import app.omnitask.model.tr
import app.omnitask.time.*
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/** The run note's switch, under the sleep one, and what the last read brought (owner's pick from the mock, 2026-12-22). */
@Composable
fun RunLogSetting(context: Context) {
    val app = context.applicationContext
    LaunchedEffect(Unit) { RunLogSync.sync(app, force = true) }
    val control = rememberRunLogControl(app)
    SettingSwitch(
        tr("บันทึกการวิ่งจากนาฬิกา", "Log runs from the watch"),
        tr(
            "ผ่าน Health Connect อ่านการวิ่ง ระยะ ชีพจร ชีพจรขณะพัก จังหวะก้าว การนอน น้ำหนัก และไขมัน เขียนลงโน้ตใน vault เองทุกไม่กี่ชั่วโมง",
            "Through Health Connect: runs, distance, heart rate, resting heart rate, cadence, sleep, weight and body fat, written into a vault note every few hours",
        ),
        RunLogSync.on,
        control.set,
    )
    if (RunLogSync.on) RunLogState(app, control.ask)
}

/** Turns the run note's switch, and asks for what it reads. */
class RunLogControl(val set: (Boolean) -> Unit, val ask: () -> Unit)

@Composable
fun rememberRunLogControl(app: Context): RunLogControl {
    val scope = rememberCoroutineScope()
    val ask = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) {
        scope.launch { RunLogSync.sync(app, force = true) }
    }
    val allow = { ask.launch(RunLogSync.permissions(app)) }
    return RunLogControl(
        set = { v ->
            RunLogSync.setOn(app, v)
            if (!v) scope.launch { FreeTimeWidget.refresh(app) }
            if (v) scope.launch {
                RunLogSync.sync(app, force = true)
                if (RunLogSync.status == RunLogSync.Status.NO_PERMISSION) allow()
            }
        },
        ask = allow,
    )
}

/** How the last read went, and a tap to allow what is not. [troubles]: only what the owner has to do something about. */
@Composable
fun RunLogState(app: Context, ask: () -> Unit, troubles: Boolean = false) {
    val muted = Modifier.padding(bottom = 12.dp)
    val tap = Modifier.padding(bottom = 12.dp).clip(RoundedCornerShape(6.dp)).clickable(onClick = ask).padding(vertical = 4.dp)
    when (RunLogSync.status) {
        RunLogSync.Status.OFF, RunLogSync.Status.READING -> if (!troubles) Text(tr("กำลังอ่านข้อมูลการวิ่ง", "Reading runs"), muted, color = C.muted, fontSize = TS.caption)
        RunLogSync.Status.NO_APP -> Text(tr("มือถือนี้เปิด Health Connect ไม่ได้", "Health Connect is not available on this phone"), muted, color = C.muted, fontSize = TS.caption)
        RunLogSync.Status.UPDATE -> Text(tr("ต้องอัปเดต Health Connect ใน Play Store ก่อน", "Update Health Connect in the Play Store first"), muted, color = C.muted, fontSize = TS.caption)
        RunLogSync.Status.NO_VAULT -> Text(tr("ยังไม่ได้เลือกโฟลเดอร์ vault", "No vault folder chosen yet"), muted, color = C.muted, fontSize = TS.caption)
        RunLogSync.Status.NO_PERMISSION -> Text(tr("ยังไม่ได้อนุญาตให้อ่านการวิ่ง แตะเพื่ออนุญาต", "Not allowed to read runs yet: tap to allow"), tap, color = C.accentText, fontSize = TS.caption)
        RunLogSync.Status.FAILED -> Text(tr("บันทึกการวิ่งไม่ได้: ", "Could not log runs: ") + (RunLogSync.failure ?: ""), muted, color = C.red, fontSize = TS.caption)
        RunLogSync.Status.OK -> {
            val at = RunLogSync.doneAt(app)?.let { java.time.LocalDateTime.ofInstant(Instant.ofEpochMilli(it), ZoneId.systemDefault()) }
            val lines = buildList {
                if (at != null) add(tr("ล่าสุด ", "Last read ") + "${at.dayOfMonth}/${at.monthValue} ${hhmm(at.hour, at.minute)}" + (RunLogSync.runs?.let { tr(" พบวิ่ง $it ครั้งใน ${RunLogSync.days} วัน", ", $it runs in ${RunLogSync.days} days") } ?: ""))
                if (RunLogSync.missing.isNotEmpty()) add(tr("ไม่พบใน Health Connect: ", "Not in Health Connect: ") + RunLogSync.missing.joinToString(", "))
            }
            if (!troubles) Text(lines.joinToString("\n"), muted, color = C.muted, fontSize = TS.caption)
            if (RunLogSync.denied.isNotEmpty()) Text(
                tr("ยังไม่ได้อนุญาต: ", "Not allowed yet: ") + RunLogSync.denied.joinToString(", ") + tr(" แตะเพื่ออนุญาต", " (tap to allow)"),
                tap, color = C.accentText, fontSize = TS.caption,
            )
            if (!troubles && !RunLogSync.background) Text(
                tr("ยังอ่านได้เฉพาะตอนเปิดแอป แตะเพื่ออนุญาตให้อ่านเบื้องหลัง", "Reads only while the app is open: tap to allow background reads"),
                tap, color = C.accentText, fontSize = TS.caption,
            )
        }
    }
}
