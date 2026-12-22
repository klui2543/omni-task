package app.omnitask.ui

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.omnitask.model.Bookmarks
import app.omnitask.model.ObsidianSync
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The pages of a saved link: its edit page, choosing links to send to an AI, and the Obsidian strip (owner, 2026-12-22). */
@RunWith(AndroidJUnit4::class)
class BookmarkPagesTest {

    @get:Rule
    val rule = createComposeRule()

    private val links = Bookmarks.links(
        "- คลิปวิ่ง | youtube.com | #run | 2026-12-01 | https://youtube.com/watch?v=abc&t=10s\n" +
            "- บทความวิ่ง | x.org | #run | 2026-12-01 | https://x.org/long/path?a=1#part\n" +
            "- ดูแล้ว | x.org | #run | 2026-12-01 | https://x.org/seen | ✅ 2026-12-02\n" +
            "- เกม | y.org | #watchlist | 2026-12-01 | https://y.org/game",
        "f.md",
    )

    /** A tap inside a sheet: Robolectric's touches do not reach it, so its click action is called. */
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.press() = performSemanticsAction(SemanticsActions.OnClick)

    private fun shown(text: String) = rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun theEditPageHasTheTaskPagesChips() {
        val vm = TaskViewModel(ApplicationProvider.getApplicationContext<Application>())
        rule.setContent { OmniTheme { BookmarkEditSheet(links[1].key, vm.state.value.copy(bookmarks = links), vm) {} } }
        rule.waitForIdle()
        check(shown("บทความวิ่ง") && shown("f.md บรรทัด 2") && shown("https://x.org/long/path?a=1#part")) { "the page does not show the link" }
        check(!shown("พรุ่งนี้"))
        rule.onNodeWithText("วันที่จะดู").press()
        rule.waitForIdle()
        check(shown("พรุ่งนี้") && shown("สัปดาห์หน้า") && shown("เลือกวัน")) { "the day chip does not open its choices" }
    }

    @Test
    fun afterAFoldThePageIsStillOnItsOwnLink() {
        val vm = TaskViewModel(ApplicationProvider.getApplicationContext<Application>())
        val now = mutableStateOf(links)
        val fold = StateRestorationTester(rule)
        fold.setContent { OmniTheme { BookmarkEditSheet(links[1].key, vm.state.value.copy(bookmarks = now.value), vm) {} } }
        rule.waitForIdle()
        // The link above it is deleted, so another one stands at its old place; then the phone is folded.
        now.value = Bookmarks.without(links, links[0])
        rule.waitForIdle()
        fold.emulateSavedInstanceStateRestore()
        rule.waitForIdle()
        check(shown("บทความวิ่ง") && shown("f.md บรรทัด 1") && !shown("ดูแล้ว")) { "the page moved to another link" }
    }

    @Test
    fun chosenLinksAreCopiedWithTheirFullAddresses() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        rule.setContent { OmniTheme { BookmarkSendSheet(links, "") {} } }
        rule.waitForIdle()
        check(shown("เลือกไว้ 0 ลิงก์"))
        rule.onNodeWithText("เลือกทั้งหมด 3").press()
        rule.waitForIdle()
        // A link already seen is not taken by "select all".
        check(shown("เลือกไว้ 3 ลิงก์")) { "select all did not take the three unseen links" }
        rule.onNodeWithText("คัดลอก").press()
        rule.waitForIdle()
        // Android hides the clipboard from an app whose window is not in focus yet, as on a slow emulator: wait for the focus.
        var copied = ""
        val until = System.currentTimeMillis() + 10_000
        while (copied.isEmpty() && System.currentTimeMillis() < until) {
            rule.runOnUiThread { copied = context.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString().orEmpty() }
            if (copied.isEmpty()) Thread.sleep(200)
        }
        links.filter { !it.isSeen }.forEach { check(it.url in copied) { "the full address of ${it.title} is missing: $copied" } }
        check("https://x.org/seen" !in copied)
    }

    @Test
    fun aFolderOpenedFromItsPageComesChosen() {
        rule.setContent { OmniTheme { BookmarkSendSheet(links, "run") {} } }
        rule.waitForIdle()
        check(shown("เลือกไว้ 2 ลิงก์")) { "the folder stood in is not chosen" }
    }

    @Test
    fun theStripOpensObsidianOnlyOnATap() {
        val strip = mutableStateOf<ObsidianSync.Strip?>(null)
        var opened = 0
        rule.setContent { OmniTheme { ObsidianStrip(strip.value, { opened++ }, {}, {}) } }
        check(!shown("Obsidian"))
        strip.value = ObsidianSync.Strip.Stale(9 * 3_600_000L)
        rule.waitForIdle()
        rule.onNodeWithText("9 ชม. ที่แล้ว", substring = true).assertIsDisplayed()
        check(opened == 0)
        rule.onNodeWithText("อัปเดต ›").performClick()
        rule.waitForIdle()
        check(opened == 1)
        strip.value = ObsidianSync.Strip.Back(3)
        rule.waitForIdle()
        check(shown("ได้โน้ตใหม่ 3 ไฟล์"))
    }
}
