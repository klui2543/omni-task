package app.omnitask.model

import kotlinx.datetime.LocalDate

/**
 * Links shared into Omni go to the Bookmark note (owner's picks, 2026-12-02): one plain bullet per link, so one search
 * of the note hands an AI the title, site, folder, day and address together. It is not a checkbox line, so the task views
 * never read it as a task. The files live in their own folder, Omni/Bookmark (owner's pick ก, 2026-12-02): a file that
 * passes [MAX_LINES] lines or [MAX_CHARS] characters is left as it is and the next links go to the next file
 * (Bookmark 1.md, Bookmark 2.md, Bookmark 3.md...).
 */
object Bookmarks {
    const val FOLDER = "📁 Folder/หลังบ้าน/Omni/Bookmark"
    const val MAX_LINES = 200
    const val MAX_CHARS = 10_000
    /** A stop for the reading loop; a vault with this many Bookmark files would be 2,000,000 characters of links. */
    const val MAX_FILES = 200

    /** `Bookmark 1.md`, `Bookmark 2.md`, `Bookmark 3.md`... */
    fun fileName(n: Int) = "Bookmark ${n.coerceAtLeast(1)}.md"

    fun path(n: Int) = "$FOLDER/${fileName(n)}"

    /**
     * The first file's old name. Until the rename to `Bookmark 1.md` reaches a device (Drive can lag behind Obsidian),
     * the first file is still there under this name, and reading or writing only `Bookmark 1.md` would miss it.
     */
    const val FIRST_OLD_PATH = "$FOLDER/Bookmark.md"

    /** Whether one more link still goes in this file's text. */
    fun fits(text: String) = text.trimEnd('\n').lines().size < MAX_LINES && text.length < MAX_CHARS

    /** The site of an address: `https://www.example.com/a/b` is `example.com`. */
    fun site(link: String) = link.substringAfter("://", link).substringBefore('/').substringBefore('?').substringBefore('#').removePrefix("www.")

    /** `- title | site | #folder | 2026-12-02 | https://...`; a bar or line break in the title would break the fields. */
    fun line(title: String, link: String, folder: String?, date: String): String {
        val clean = title.replace('|', ' ').replace(Regex("\\s+"), " ").trim().ifEmpty { site(link) }
            // A title like "[D] ..." would make "- [D] ..." a task checkbox line: its brackets become round ones.
            .replace(Regex("^\\[(.)\\]"), "($1)")
        val tag = folder?.takeIf { it.isNotBlank() }?.let { "#" + it.trim().replace(' ', '-') } ?: "-"
        return "- $clean | ${site(link)} | $tag | $date | ${link.trim()}"
    }

    /** One saved link as the folder picker sees it: the folder it was filed in and the day it was shared (null when unreadable). */
    data class Use(val folder: String, val date: LocalDate?)

    /** Every line of a Bookmark file that names a folder (`-` means none); anything else in the file is skipped. */
    fun uses(text: String?): List<Use> = text.orEmpty().lines().mapNotNull { raw ->
        if (!raw.startsWith("- ")) return@mapNotNull null
        val f = raw.removePrefix("- ").split(" | ")
        // Title, site, folder, day and address: a title never holds a bar, so anything but 5 fields is not ours.
        if (f.size != 5) return@mapNotNull null
        val folder = f[2].trim().removePrefix("#").takeIf { it.isNotEmpty() && it != "-" } ?: return@mapNotNull null
        Use(folder, runCatching { LocalDate.parse(f[3].trim()) }.getOrNull())
    }

    /**
     * Every saved link's folder and day, reading Bookmark 1.md, 2.md, 3.md... one after another until a file is missing:
     * the way the files are written (see [fits]), so no folder listing is needed. [read] gives a file's text by its
     * number, null when there is none; a failed read throws and the caller keeps what it had.
     */
    fun allUses(read: (Int) -> String?): List<Use> {
        val out = ArrayList<Use>()
        var n = 1
        while (n <= MAX_FILES) { out += uses(read(n) ?: break); n++ }
        return out
    }

    /** What a new file starts with, so a reader (or an AI) knows the fields without being told. */
    fun header(n: Int) = buildString {
        append("# Bookmark ${n.coerceAtLeast(1)}")
        append("\n\nลิงก์ที่แชร์เข้า Omni 1 บรรทัดต่อ 1 ลิงก์ ช่อง: ชื่อ | เว็บ | โฟลเดอร์ | วันที่ | ที่อยู่ลิงก์ ใหม่สุดอยู่ท้ายไฟล์\n")
        append("เกิน $MAX_LINES บรรทัดหรือ $MAX_CHARS ตัวอักษร จะขึ้นไฟล์ใหม่ชื่อ ${fileName(n + 1)}\n\n")
    }
}
