package app.omnitask.model

/**
 * When the notes on this phone are due a sync, and what the strip at the top of the app says about it (owner,
 * 2026-12-22: "fix the indicators to notify when to refresh connection from obsidian"). The phone's notes change only
 * while Obsidian is open, so they are old once it has not been opened for [STALE_MS]. The app only says so: Obsidian
 * opens on the owner's tap, never by itself (owner, 2026-12-01).
 */
object ObsidianSync {
    private const val HOUR = 3_600_000L
    const val STALE_MS = 6 * HOUR

    /** The notes listed for counting are used only when read this soon after the tap, before Obsidian brings new ones in. */
    const val LIST_WITHIN_MS = 5_000L

    /** What the strip shows; none when the notes are fresh or nothing is known. */
    sealed interface Strip {
        /** Obsidian was last opened [agoMs] ago. */
        data class Stale(val agoMs: Long) : Strip
        /** Obsidian was opened from here; the owner comes back when it has synced. */
        data object Waiting : Strip
        /** Back in the app: [notes] new or changed since the tap, null when they could not be counted. */
        data class Back(val notes: Int?) : Strip
    }

    /**
     * When Obsidian was last open: the newest of its own files' time ([touched], it writes them while open) and the
     * time it was opened from this app ([opened]). Null when neither is known.
     */
    fun lastOpen(touched: Long?, opened: Long?): Long? = listOfNotNull(touched, opened).filter { it > 0 }.maxOrNull()

    /** The strip for [last] at [now]; an unknown time says nothing rather than guess. */
    fun strip(last: Long?, now: Long): Strip.Stale? = last?.let { now - it }?.takeIf { it > STALE_MS }?.let { Strip.Stale(it) }

    /** How many notes in [after] are new or changed since [before] (each path with its time and size). */
    fun changed(before: Map<String, String>, after: Map<String, String>): Int = after.count { (path, stamp) -> before[path] != stamp }

    /** "9 ชม. ที่แล้ว", in days from two days on. */
    fun ago(ms: Long): String = (ms.coerceAtLeast(0) / HOUR).let { h ->
        when {
            h < 1 -> tr("ไม่ถึง 1 ชม. ที่แล้ว", "less than an hour ago")
            h < 48 -> tr("$h ชม. ที่แล้ว", "$h h ago")
            else -> tr("${h / 24} วันที่แล้ว", "${h / 24} days ago")
        }
    }

    /** The line under "อัปเดตจาก Obsidian" in the menu and the settings. */
    fun lastText(last: Long?, now: Long): String =
        if (last == null) tr("ไม่รู้ว่าเปิด Obsidian ล่าสุดเมื่อไร", "Not known when Obsidian was last open")
        else tr("เปิดล่าสุด ", "Last open ") + ago(now - last)
}
