package app.omnitask.model

import kotlin.test.Test
import kotlin.test.assertEquals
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

    /** The picker reads the files by number, as they are written, until one is missing (no folder listing is needed). */
    @Test fun allUsesReadsFilesInOrderUntilOneIsMissing() {
        val files = mapOf(
            1 to "# Bookmark 1\n\n- a | x.org | #My-space/ai-r2r | 2026-12-01 | https://x.org/a\n",
            2 to "# Bookmark 2\n\n- b | y.org | #My-space/Run | 2026-12-02 | https://y.org/b\n",
        )
        val asked = ArrayList<Int>()
        val uses = Bookmarks.allUses { n -> asked += n; files[n] }
        assertEquals(listOf("My-space/ai-r2r", "My-space/Run"), uses.map { it.folder })
        assertEquals(listOf(1, 2, 3), asked)
        assertEquals(emptyList(), Bookmarks.allUses { null })
        // A failed read is not an empty file: it reaches the caller.
        assertTrue(runCatching { Bookmarks.allUses { error("no network") } }.isFailure)
    }
}
