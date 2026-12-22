package app.omnitask.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.omnitask.model.ObsidianSync.Strip
import app.omnitask.model.ObsidianSync.ago
import app.omnitask.model.tr

/**
 * One line at the top of every page about syncing with Obsidian (owner's mock, 2026-12-22): amber when it has not been
 * open for hours, with one tap to open it; while it syncs, that the app waits; then green with how many notes came in.
 */
@Composable
fun ObsidianStrip(strip: Strip?, onOpen: () -> Unit, onCheck: () -> Unit, onHide: () -> Unit) {
    if (strip == null) return
    val came = strip is Strip.Back && (strip.notes ?: 0) > 0
    val text = when (strip) {
        is Strip.Stale -> tr("โน้ตในเครื่องอาจเก่า Obsidian เปิดล่าสุด ${ago(strip.agoMs)}", "The notes here may be old: Obsidian was last open ${ago(strip.agoMs)}")
        Strip.Waiting -> tr("เปิด Obsidian แล้ว รอซิงก์เสร็จแล้วกลับมาที่ Omni", "Obsidian is open: come back to Omni once it has synced")
        is Strip.Back -> when (strip.notes) {
            null -> tr("กลับมาจาก Obsidian แล้ว แต่นับไม่ได้ว่าได้โน้ตใหม่กี่ไฟล์", "Back from Obsidian; how many notes came in could not be counted")
            0 -> tr("ยังไม่มีโน้ตใหม่จาก Obsidian ถ้ายังซิงก์ไม่เสร็จ แตะเพื่อเปิดอีกครั้ง", "No new notes from Obsidian yet: tap to open it again if it was still syncing")
            else -> tr("อัปเดตแล้ว ได้โน้ตใหม่ ${strip.notes} ไฟล์", "Updated: ${strip.notes} new or changed notes")
        }
    }
    val action = when {
        strip is Strip.Stale -> tr("อัปเดต ›", "Update ›")
        strip is Strip.Waiting -> tr("กลับมาแล้ว", "I am back")
        strip is Strip.Back && strip.notes != 0 -> null
        else -> tr("เปิด ›", "Open ›")
    }
    val tint = if (came) C.accentText else C.amber
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(if (came) C.limeSoft else C.amberSoft)
            .clickable(onClick = if (strip is Strip.Waiting) onCheck else if (strip is Strip.Back && strip.notes != 0) onHide else onOpen).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), color = tint, fontSize = TS.caption)
        if (action != null) Text(action, color = tint, fontSize = TS.caption, fontWeight = FontWeight.Bold)
    }
}
