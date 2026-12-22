package app.omnitask.model

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Owner, 2026-12-02: shared links go to the Bookmark note, built for an AI to retrieve, and a new file past 200 lines or 10,000 characters. */
class BookmarksTest {
    @Test fun oneLineHoldsEveryField() {
        assertEquals(
            "- บทความยา | example.com | #Omni | 2026-12-02 | https://www.example.com/a?x=1",
            Bookmarks.line("บทความยา", "https://www.example.com/a?x=1", "Omni", "2026-12-02"),
        )
    }

    @Test fun barsAndBreaksInTheTitleDoNotBreakTheFields() {
        val l = Bookmarks.line("a | b\nc", "https://x.org", null, "2026-12-02")
        assertEquals("- a b c | x.org | - | 2026-12-02 | https://x.org", l)
        assertEquals(5, l.removePrefix("- ").split(" | ").size)
    }

    @Test fun lineIsNotATaskCheckbox() {
        assertFalse(Bookmarks.line("t", "https://x.org", null, "d").startsWith("- ["))
        // Reddit-style titles: "[D] ..." must not turn the line into a checkbox the task reader picks up.
        val reddit = Bookmarks.line("[D] Discussion", "https://reddit.com/r/x", null, "d")
        assertEquals("- (D) Discussion | reddit.com | - | d | https://reddit.com/r/x", reddit)
        assertFalse(Regex("^\\s*-\\s+\\[(.)\\]\\s+").containsMatchIn(reddit))
    }

    @Test fun aTrailingLineBreakIsNotCountedAsALine() {
        assertTrue(Bookmarks.fits((1..199).joinToString("\n") { "x" } + "\n"))
    }

    @Test fun splitsAtTwoHundredLinesOrTenThousandCharacters() {
        assertTrue(Bookmarks.fits((1..199).joinToString("\n") { "x" }))
        assertFalse(Bookmarks.fits((1..200).joinToString("\n") { "x" }))
        assertTrue(Bookmarks.fits("a".repeat(9_999)))
        assertFalse(Bookmarks.fits("a".repeat(10_000)))
    }

    /** Owner's pick ก, 2026-12-02: the split files sit in a folder named after them, numbered from the first. */
    @Test fun filesLiveInTheirOwnFolderNumberedFromOne() {
        assertEquals("Bookmark 1.md", Bookmarks.fileName(1))
        assertEquals("Bookmark 2.md", Bookmarks.fileName(2))
        assertEquals("📁 Folder/หลังบ้าน/Omni/Bookmark/Bookmark 1.md", Bookmarks.path(1))
        assertEquals("📁 Folder/หลังบ้าน/Omni/Bookmark/Bookmark 3.md", Bookmarks.path(3))
        assertTrue(Bookmarks.header(1).startsWith("# Bookmark 1\n"))
        assertTrue("Bookmark 2.md" in Bookmarks.header(1))
    }

    private val file1 = "# Bookmark 1\n\nคำอธิบาย\n\n- a | x.org | #My-space/ai-r2r | 2026-12-01 | https://x.org/a\n- b | y.org | - | 2026-12-02 | https://y.org/b?q=1\n"
    private val d22 = LocalDate(2026, 12, 22)
    private val d24 = LocalDate(2026, 12, 24)

    /** The files are read by number, as they are written, until one is missing (no folder listing is needed). */
    @Test fun allReadsFilesInOrderUntilOneIsMissing() {
        val files = mapOf(Bookmarks.path(1) to file1, Bookmarks.path(2) to "# Bookmark 2\n\n- c | z.org | #My-space/Run | 2026-12-02 | https://z.org\n")
        val asked = ArrayList<String>()
        val links = Bookmarks.all { p -> asked += p; files[p] }
        assertEquals(listOf("a", "b", "c"), links.map { it.title })
        assertEquals(listOf("My-space/ai-r2r", "My-space/Run"), Bookmarks.usesOf(links).map { it.folder })
        assertEquals(listOf(Bookmarks.path(1), Bookmarks.path(2), Bookmarks.path(3), Bookmarks.FIRST_OLD_PATH), asked)
        assertEquals(emptyList(), Bookmarks.all { null })
        // A failed read is not an empty file: it reaches the caller.
        assertTrue(runCatching { Bookmarks.all { error("no network") } }.isFailure)
    }

    @Test fun theOldFirstNameIsReadToo_aLinkInBothIsListedOnce() {
        assertEquals(listOf("a", "b"), Bookmarks.all { p -> file1.takeIf { p == Bookmarks.FIRST_OLD_PATH } }.map { it.title })
        val both = Bookmarks.all { p -> file1.takeIf { p == Bookmarks.path(1) || p == Bookmarks.FIRST_OLD_PATH } }
        assertEquals(listOf(Bookmarks.path(1), Bookmarks.path(1)), both.map { it.file })
    }

    @Test fun dayAndSeenComeAfterTheAddressAndReadBack() {
        val raw = Bookmarks.line("a", "https://x.org/a", "งาน", "2026-12-01", d24)
        assertEquals("- a | x.org | #งาน | 2026-12-01 | https://x.org/a | 📅 2026-12-24", raw)
        val l = Bookmarks.parse(raw)!!
        assertEquals(d24, l.due); assertFalse(l.isSeen); assertEquals("https://x.org/a", l.url)
        val seen = Bookmarks.marked(l, seen = d22)
        assertEquals("$raw | ✅ 2026-12-22", seen.raw)
        assertEquals(seen, Bookmarks.parse(seen.raw))
        // Unticked, and the day taken off: the line is what sharing wrote.
        assertEquals("- a | x.org | #งาน | 2026-12-01 | https://x.org/a", Bookmarks.marked(seen, due = null, seen = null).raw)
        assertEquals(1, Bookmarks.uses(seen.raw).size)
    }

    @Test fun aLineThatIsNotALinkIsLeftAlone() {
        assertEquals(null, Bookmarks.parse("- จดเอง"))
        assertEquals(null, Bookmarks.parse("คำอธิบาย | a | b | c | d"))
        assertEquals(null, Bookmarks.parse("- a | x.org | - | 2026-12-01 | https://x.org | โน้ตของฉัน"))
    }

    @Test fun tickingChangesOnlyItsOwnLine() {
        val b = Bookmarks.links(file1, "f")[1]
        val out = Bookmarks.edit(file1, b, Bookmarks.marked(b, seen = d22))!!
        assertEquals(file1.replace("https://y.org/b?q=1", "https://y.org/b?q=1 | ✅ 2026-12-22"), out)
        // Back again: byte for byte what it was.
        val ticked = Bookmarks.links(out, "f")[1]
        assertEquals(file1, Bookmarks.edit(out, ticked, Bookmarks.marked(ticked, seen = null)))
    }

    @Test fun aLineThatMovedIsFoundAndAChangedOneIsNotOverwritten() {
        val b = Bookmarks.links(file1, "f")[1]
        val to = Bookmarks.marked(b, seen = d22)
        val moved = "ใหม่\n$file1"
        assertEquals(moved.replace(b.raw, to.raw), Bookmarks.edit(moved, b, to))
        assertEquals(null, Bookmarks.edit(file1.replace("- b |", "- b แก้ชื่อ |"), b, to))
        assertEquals(null, Bookmarks.edit(null, b, to))
    }

    @Test fun windowsLineEndsStay() {
        val crlf = file1.replace("\n", "\r\n")
        val b = Bookmarks.links(crlf, "f")[1]
        val out = Bookmarks.edit(crlf, b, Bookmarks.marked(b, seen = d22))!!
        assertEquals(crlf.replace("https://y.org/b?q=1", "https://y.org/b?q=1 | ✅ 2026-12-22"), out)
    }

    @Test fun foldersCountWhatIsNotSeenAndOnlyDatedLinksAreOnADay() {
        val links = Bookmarks.links(
            "- a | x | #งาน/บทความ | 2026-12-01 | https://a\n- b | x | #งาน/บทความ | 2026-12-02 | https://b | ✅ 2026-12-03\n" +
                "- c | x | #งาน | 2026-12-03 | https://c | 📅 2026-12-24\n- d | x | - | 2026-12-04 | https://d",
        )
        assertEquals(listOf("งาน", "งาน/บทความ"), Bookmarks.folders(links))
        assertEquals(2, Bookmarks.unseen(links, "งาน"))
        assertEquals(1, Bookmarks.unseen(links, "งาน/บทความ"))
        assertEquals(listOf("a", "b"), Bookmarks.inFolder(links, "งาน/บทความ").map { it.title })
        assertEquals(listOf("d"), Bookmarks.inFolder(links, null).map { it.title })
        assertEquals(listOf("c"), Bookmarks.onDay(links, d24).map { it.title })
        assertEquals(emptyList(), Bookmarks.onDay(links, d22))
        assertEquals(listOf("c"), Bookmarks.search(links, "https://C").map { it.title })
    }

    @Test fun fileTwoIsReadWhenTheFirstStillHasItsOldName() {
        val files = mapOf(Bookmarks.FIRST_OLD_PATH to file1, Bookmarks.path(2) to "- c | z.org | - | 2026-12-02 | https://z.org\n")
        assertEquals(listOf("c", "a", "b"), Bookmarks.all { files[it] }.map { it.title })
    }

    @Test fun aBarInAFolderNameDoesNotBreakTheLine() {
        assertEquals("a-b", Bookmarks.parse(Bookmarks.line("t", "https://x.org", "a|b", "2026-12-01"))!!.folder)
    }

    @Test
    fun anEditChangesOnlyWhatWasRewritten() {
        val link = Bookmarks.parse("- ข้าวผัด | youtube.com | #อาหาร | 2026-12-22 | https://youtube.com/a | ✅ 2026-12-22", "f", 3)!!
        val renamed = Bookmarks.edited(link, "ข้าว | ผัดกุ้ง", link.url, link.folder, null)!!
        assertEquals("- ข้าว ผัดกุ้ง | youtube.com | #อาหาร | 2026-12-22 | https://youtube.com/a | ✅ 2026-12-22", renamed.raw)
        assertEquals(3, renamed.index)
        val moved = Bookmarks.edited(link, link.title, "https://www.example.org/b", null, null)!!
        assertEquals("- ข้าวผัด | example.org | - | 2026-12-22 | https://www.example.org/b | ✅ 2026-12-22", moved.raw)
        assertEquals(link.raw, Bookmarks.edited(link, link.title, link.url, link.folder, null)!!.raw)
        val typed = Bookmarks.parse("- โน้ต | x | - | 2026-12-22 | www.x.com")!!
        assertEquals("- โน้ตใหม่ | x | - | 2026-12-22 | www.x.com", Bookmarks.edited(typed, "โน้ตใหม่", typed.url, null, null)!!.raw)
        assertNull(Bookmarks.edited(link, link.title, "not a link", link.folder, null))
        assertNull(Bookmarks.edited(link, link.title, "https://a.com/x y", link.folder, null))
    }

    // ---- links on the list and the widgets, the edit page, and sending them to an AI (owner, 2026-12-22) ----

    private val some = Bookmarks.links(
        "# Bookmark\n- เก่า | x | #งาน | 2026-12-01 | https://a | 📅 2026-12-20\n- วันนี้ | x | #งาน | 2026-12-02 | https://b | 📅 2026-12-22\n" +
            "- ดูแล้ววันนี้ | x | #run | 2026-12-02 | https://c | 📅 2026-12-22 | ✅ 2026-12-22\n- ดูแล้วพฤ | x | - | 2026-12-03 | https://d | 📅 2026-12-24 | ✅ 2026-12-22\n" +
            "- ไม่มีวัน | x | - | 2026-12-04 | https://e",
        "f.md",
    )

    @Test fun onlyDatedLinksShowAndASeenOneOnlyToday() {
        assertEquals(listOf("วันนี้", "ดูแล้ววันนี้"), Bookmarks.toSee(some, d22, d22).map { it.title })
        assertEquals(emptyList(), Bookmarks.toSee(some, d24, d22))
    }

    @Test fun anOpenPageFollowsItsLinkAndNeverBecomesAnother() {
        val held = some[1]
        val ticked = Bookmarks.marked(held, seen = d22)
        assertEquals(ticked, Bookmarks.follow(some.map { if (it == held) ticked else it }, held))
        val renamed = Bookmarks.edited(held, "ชื่อใหม่", held.url, held.folder, held.due)!!
        assertEquals(renamed, Bookmarks.follow(some.map { if (it == held) renamed else it }, held))
        // The line above it was taken out: it moved up, and another link stands at its old place.
        val moved = Bookmarks.without(some, some[0])
        assertEquals(held.index - 1, Bookmarks.follow(moved, held)!!.index)
        assertNull(Bookmarks.follow(Bookmarks.without(some, held), held))
    }

    @Test fun noFileAtAllIsNotTheSameAsNoLinksLeft() {
        assertNull(Bookmarks.allOrNull { null })
        assertEquals(emptyList(), Bookmarks.allOrNull { if (it == Bookmarks.path(1)) "# Bookmark\n" else null })
        assertEquals(2, Bookmarks.allOrNull { if (it == Bookmarks.FIRST_OLD_PATH) file1 else null }?.size)
    }

    @Test fun deletingTakesOutThatLineOnly() {
        val text = "# Bookmark\r\n- a | x | - | d | https://a\r\n- b | x | - | d | https://b\r\n- a | x | - | d | https://a\r\n"
        val links = Bookmarks.links(text, "f.md")
        assertEquals("# Bookmark\r\n- a | x | - | d | https://a\r\n- b | x | - | d | https://b\r\n", Bookmarks.removed(text, links[2]))
        // Moved since it was read: found by its text. Changed elsewhere or gone: nothing is cut.
        assertEquals("new\n# Bookmark\r\n- a | x | - | d | https://a\r\n- a | x | - | d | https://a\r\n", Bookmarks.removed("new\n$text", links[1]))
        assertNull(Bookmarks.removed(text.replace("| https://b", "| https://b2"), links[1]))
        assertNull(Bookmarks.removed(null, links[1]))
        assertEquals(Bookmarks.links(Bookmarks.removed(text, links[0]), "f.md"), Bookmarks.without(links, links[0]))
    }

    @Test fun whatIsSentIsTheQuestionThenTheLinksUnderTheirFolders() {
        val links = Bookmarks.links(
            "- ไม่มีที่ | x | - | 2026-12-04 | https://e\n- [D] วิ่ง | x | #run | 2026-12-02 | https://en.wikipedia.org/wiki/Pace_(speed)\n- เกม | x | #watchlist | 2026-12-01 | https://b",
        )
        val sent = Bookmarks.forAi(links)
        assertTrue(Bookmarks.forAi(listOf(some[2])).endsWith("- [ดูแล้ววันนี้](https://c) (ดูแล้ว)\n"))
        assertTrue(sent.startsWith("ช่วยเลือกว่าฉันควรดูอะไรก่อน จากลิงก์ที่บันทึกไว้ 3 ลิงก์\n"))
        assertTrue(
            sent.endsWith(
                "\n## run\n- [(D) วิ่ง](<https://en.wikipedia.org/wiki/Pace_(speed)>)\n\n## watchlist\n- [เกม](https://b)\n\n## ไม่มีโฟลเดอร์\n- [ไม่มีที่](https://e)\n",
            ),
            sent,
        )
    }
}
