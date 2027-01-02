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

    /**
     * `- title | site | #folder | 2026-12-02 | https://...`; a bar or line break in the title would break the fields.
     * A link to look at on a day carries ` | 📅 2026-12-24` after the address, and one already looked at ` | ✅ 2026-12-22`
     * (owner, 2026-12-22): the first five fields stay as they always were, so older lines and readers are untouched.
     */
    fun line(title: String, link: String, folder: String?, date: String, due: LocalDate? = null): String {
        val clean = title.replace('|', ' ').replace(Regex("\\s+"), " ").trim().ifEmpty { site(link) }
            // A title like "[D] ..." would make "- [D] ..." a task checkbox line: its brackets become round ones.
            .replace(Regex("^\\[(.)\\]"), "($1)")
        val tag = folder?.takeIf { it.isNotBlank() }?.let { "#" + it.replace('|', ' ').trim().replace(' ', '-') } ?: "-"
        return "- $clean | ${site(link)} | $tag | $date | ${link.trim()}" + (due?.let { " | $DUE $it" } ?: "")
    }

    private const val DUE = "📅"
    private const val SEEN = "✅"

    /**
     * One saved link. [raw] is its line and [file]/[index] where it was read, which is how a change finds it again
     * ([edit]). [due] is the day to look at it (only then is it on the calendar) and [seen] the day it was ticked.
     */
    data class Link(
        val raw: String, val title: String, val site: String, val folder: String?, val added: LocalDate?, val url: String,
        val due: LocalDate? = null, val seen: LocalDate? = null, val file: String = "", val index: Int = -1,
    ) {
        val isSeen get() = seen != null
        val key get() = "$file#$index"
    }

    private fun day(text: String) = runCatching { LocalDate.parse(text.trim()) }.getOrNull()
    private fun mark(field: String, sign: String): LocalDate? = field.trim().takeIf { it.startsWith(sign) }?.let { day(it.removePrefix(sign)) }

    /** A line read as a link; null for anything that is not one (the heading, a note the owner wrote by hand). */
    fun parse(raw: String, file: String = "", index: Int = -1): Link? {
        val text = raw.trimEnd()
        if (!text.startsWith("- ")) return null
        val f = text.removePrefix("- ").split(" | ")
        // Title, site, folder, day and address, then the marks: a title never holds a bar.
        if (f.size < 5) return null
        val marks = f.drop(5)
        if (marks.any { mark(it, DUE) == null && mark(it, SEEN) == null }) return null
        return Link(
            raw, f[0].trim(), f[1].trim(), f[2].trim().removePrefix("#").takeIf { it.isNotEmpty() && it != "-" }, day(f[3]), f[4].trim(),
            due = marks.firstNotNullOfOrNull { mark(it, DUE) }, seen = marks.firstNotNullOfOrNull { mark(it, SEEN) }, file = file, index = index,
        )
    }

    /** Every link of one file, in the order written. */
    fun links(text: String?, file: String = ""): List<Link> = text.orEmpty().split('\n').mapIndexedNotNull { i, l -> parse(l.removeSuffix("\r"), file, i) }

    /**
     * Every saved link, from Bookmark 1.md, 2.md, 3.md... and the first file's old name ([FIRST_OLD_PATH]). While both
     * names hold the same link it is listed once, from the new name. [read] gives a file's text by its path, null when
     * there is none; a failed read throws and the caller keeps what it had.
     */
    fun all(read: (String) -> String?): List<Link> {
        val out = ArrayList<Link>()
        var n = 1
        while (n <= MAX_FILES) {
            val text = read(path(n))
            // The first file may still sit under its old name, so file 1 missing does not end the run.
            if (text == null && n > 1) break
            out += links(text, path(n))
            n++
        }
        val have = out.map { it.added to it.url }.toSet()
        return out + links(read(FIRST_OLD_PATH), FIRST_OLD_PATH).filter { (it.added to it.url) !in have }
    }

    /**
     * [all], or null when not one Bookmark file was there: a folder the phone could not list looks the same, so the
     * caller keeps what it had. Files with no link left in them give an empty list, which is to be believed.
     */
    fun allOrNull(read: (String) -> String?): List<Link>? {
        var found = false
        return all { path -> read(path)?.also { found = true } }.takeIf { found }
    }

    /** [link] with its marks changed: only what follows the address is rewritten, the rest of the line stays as it is. */
    fun marked(link: Link, due: LocalDate? = link.due, seen: LocalDate? = link.seen): Link {
        val base = link.raw.trimEnd().split(" | ").take(5).joinToString(" | ")
        val raw = base + (due?.let { " | $DUE $it" } ?: "") + (seen?.let { " | $SEEN $it" } ?: "")
        return link.copy(raw = raw, due = due, seen = seen)
    }

    /**
     * [link] as the owner rewrote it on its edit page. Only a field that changed is written anew, so the day it was
     * shared, the seen tick and what was typed by hand stay. Null when [url] is not a web address.
     */
    fun edited(link: Link, title: String, url: String, folder: String?, due: LocalDate?): Link? {
        val address = url.trim()
        // An address typed by hand in the note is kept as it is; only a new one is checked.
        if (address != link.url && !Regex("https?://\\S+", RegexOption.IGNORE_CASE).matches(address)) return null
        val fields = link.raw.trimEnd().removePrefix("- ").split(" | ").take(5).toMutableList()
        val new = line(title, address, folder, "-").removePrefix("- ").split(" | ")
        if (title.trim() != link.title) fields[0] = new[0]
        if (address != link.url) {
            fields[1] = new[1]
            fields[4] = new[4]
        }
        if (folder != link.folder) fields[2] = new[2]
        val raw = "- " + fields.joinToString(" | ") + (due?.let { " | $DUE $it" } ?: "") + (link.seen?.let { " | $SEEN $it" } ?: "")
        return parse(raw, link.file, link.index)
    }

    /**
     * [text] with [from]'s line replaced by [to]'s: at its place, or where the same line sits now when lines moved.
     * Null when that line is gone or was changed elsewhere, so nobody else's edit is overwritten.
     */
    fun edit(text: String?, from: Link, to: Link): String? {
        val lines = (text ?: return null).split('\n').toMutableList()
        fun same(i: Int) = lines.getOrNull(i)?.removeSuffix("\r") == from.raw
        val at = if (same(from.index)) from.index else lines.indices.firstOrNull(::same) ?: return null
        lines[at] = to.raw + if (lines[at].endsWith("\r")) "\r" else ""
        return lines.joinToString("\n")
    }

    /** What the calendar shows on [day]: the links to look at then, the ones not seen first. */
    fun onDay(links: List<Link>, day: LocalDate): List<Link> = links.filter { it.due == day }.sortedBy { it.isSeen }

    /**
     * The links the list view and the widgets put among [day]'s work (owner, 2026-12-22: only links with a day): those
     * not seen yet, and on [today] also the ones already ticked, greyed, as finished work stays on today.
     */
    fun toSee(links: List<Link>, day: LocalDate, today: LocalDate): List<Link> = onDay(links, day).filter { !it.isSeen || day == today }

    /**
     * The links whose day went by without being seen, oldest first (owner, 2027-01-02: a link set for 1 January was
     * nowhere on the 2nd). They stay under Overdue and on today until they are ticked or given another day.
     */
    fun overdue(links: List<Link>, today: LocalDate): List<Link> = links.filter { !it.isSeen && it.due?.let { d -> d < today } == true }.sortedBy { it.due }

    /**
     * Where [held] is in [links] now: the same line, or the line at its place while that is still the same link (it was
     * ticked, renamed or given a day). Null when it is gone, so a page open on it never turns into another link's.
     */
    fun follow(links: List<Link>, held: Link): Link? =
        links.firstOrNull { it.key == held.key && it.raw == held.raw }
            ?: links.firstOrNull { it.file == held.file && it.raw == held.raw }
            ?: links.firstOrNull { it.key == held.key && (it.url == held.url || it.title == held.title && it.added == held.added) }

    /** [text] without [link]'s line, found as [edit] finds it; null when it is gone or was changed elsewhere. */
    fun removed(text: String?, link: Link): String? {
        val lines = (text ?: return null).split('\n').toMutableList()
        fun same(i: Int) = lines.getOrNull(i)?.removeSuffix("\r") == link.raw
        val at = if (same(link.index)) link.index else lines.indices.firstOrNull(::same) ?: return null
        lines.removeAt(at)
        return lines.joinToString("\n")
    }

    /** [links] once the line of [gone] has left its file: the links under it in that file move up one line. */
    fun without(links: List<Link>, gone: Link): List<Link> = links.filter { it != gone }
        .map { if (gone.index >= 0 && it.file == gone.file && it.index > gone.index) it.copy(index = it.index - 1) else it }

    /** The folders to pick links from when sending them to an AI, with their links not seen first; "" (no folder) comes last. */
    fun byFolder(links: List<Link>): List<Pair<String, List<Link>>> =
        links.groupBy { folderOf(it) ?: "" }.keys.sortedWith(compareBy<String> { it.isEmpty() }.thenBy { it })
            .map { f -> f to inFolder(links, f.ifEmpty { null }) }

    /**
     * What is sent to Claude or Gemini, or saved as Markdown, for the links chosen (owner, 2026-12-22: "making them help
     * us what to watch first"): the question, then the links under their folders.
     */
    fun forAi(chosen: List<Link>): String = buildString {
        append(
            tr(
                "ช่วยเลือกว่าฉันควรดูอะไรก่อน จากลิงก์ที่บันทึกไว้ ${chosen.size} ลิงก์\nจัด 5 อันดับแรก บอกเหตุผลสั้น ๆ และบอกว่าอันไหนข้ามได้\nถ้าเปิดลิงก์ไม่ได้ ให้บอกว่าตัดสินจากชื่อ\n",
                "Help me choose what to watch first from the ${chosen.size} links I saved\nRank the top 5 with a short reason each, and say which I can skip\nIf you cannot open a link, say that you judged it by its title\n",
            ),
        )
        byFolder(chosen).forEach { (folder, links) ->
            append("\n## ").append(folder.ifEmpty { tr("ไม่มีโฟลเดอร์", "No folder") }).append('\n')
            links.forEach { l ->
                // Square brackets would end the link's name early, and an address with brackets needs < > round it.
                val name = l.title.replace('[', '(').replace(']', ')')
                val address = if (l.url.any { it in "()" }) "<${l.url}>" else l.url
                append("- [").append(name).append("](").append(address).append(")").append(if (l.isSeen) tr(" (ดูแล้ว)", " (seen)") else "").append('\n')
            }
        }
    }

    /** The links in [folder] itself (null for those with none): not seen first, then the newest. */
    fun inFolder(links: List<Link>, folder: String?): List<Link> =
        links.filter { folderOf(it) == folder }.asReversed().sortedWith(compareBy<Link> { it.isSeen }.thenByDescending { it.added?.toString() ?: "" })

    /** Links whose title, site or address holds [query], in the same order. */
    fun search(links: List<Link>, query: String): List<Link> = query.trim().let { q ->
        if (q.isEmpty()) emptyList()
        else links.filter { it.title.contains(q, true) || it.site.contains(q, true) || it.url.contains(q, true) }.asReversed().sortedBy { it.isSeen }
    }

    /** The folder a link is filed in, under the name the project has now. */
    fun folderOf(link: Link): String? = link.folder?.let(ProjectNames::canonical)

    /** Every folder that holds a link, with the folders above it. */
    fun folders(links: List<Link>): List<String> =
        links.mapNotNull(::folderOf).distinct().flatMap { p -> p.split('/').let { parts -> parts.indices.map { parts.take(it + 1).joinToString("/") } } }.distinct().sorted()

    /** How many links in [folder] and under it are not seen yet. */
    fun unseen(links: List<Link>, folder: String): Int =
        links.count { l -> !l.isSeen && folderOf(l)?.let { it == folder || it.startsWith("$folder/") } == true }

    /** One saved link as the folder picker sees it: the folder it was filed in and the day it was shared (null when unreadable). */
    data class Use(val folder: String, val date: LocalDate?)

    /** The folder and day of each link that has a folder (`-` means none). */
    fun usesOf(links: List<Link>): List<Use> = links.mapNotNull { l -> l.folder?.let { Use(it, l.added) } }

    /** Every line of a Bookmark file that names a folder; anything else in the file is skipped. */
    fun uses(text: String?): List<Use> = usesOf(links(text))

    /** What a new file starts with, so a reader (or an AI) knows the fields without being told. */
    fun header(n: Int) = buildString {
        append("# Bookmark ${n.coerceAtLeast(1)}")
        append("\n\nลิงก์ที่แชร์เข้า Omni 1 บรรทัดต่อ 1 ลิงก์ ช่อง: ชื่อ | เว็บ | โฟลเดอร์ | วันที่ | ที่อยู่ลิงก์ ต่อท้ายได้ด้วย 📅 วันที่จะดู และ ✅ วันที่ดูแล้ว ใหม่สุดอยู่ท้ายไฟล์\n")
        append("เกิน $MAX_LINES บรรทัดหรือ $MAX_CHARS ตัวอักษร จะขึ้นไฟล์ใหม่ชื่อ ${fileName(n + 1)}\n\n")
    }
}
