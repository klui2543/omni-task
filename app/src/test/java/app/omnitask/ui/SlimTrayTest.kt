package app.omnitask.ui

import app.omnitask.ui.Places.TrayAction
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The slim mode tray (owner's picks, 2026-12-01): search, the pencil (calendar view only) and add, in a row opened by one
 * round button. Only in slim mode on the phone's layout; off, or on the side rail, no tray and the pages keep their buttons.
 * Since 2026-12-22 the folder of saved links sits before add, always (owner: "inside the ball").
 * New feature, so there is no earlier behaviour to control against.
 */
class SlimTrayTest {

    @Test
    fun calendarViewHasSearchPencilAndAddInThatOrder() =
        assertEquals(listOf(TrayAction.SEARCH, TrayAction.PENCIL, TrayAction.BOOKMARKS, TrayAction.ADD), Places.trayActions(slim = true, rail = false, hasSearch = true, hasPencil = true))

    @Test
    fun otherViewsHaveNoPencil() =
        assertEquals(listOf(TrayAction.SEARCH, TrayAction.BOOKMARKS, TrayAction.ADD), Places.trayActions(slim = true, rail = false, hasSearch = true, hasPencil = false))

    @Test
    fun pagesWithoutSearchStillHaveAdd() =
        assertEquals(listOf(TrayAction.BOOKMARKS, TrayAction.ADD), Places.trayActions(slim = true, rail = false, hasSearch = false, hasPencil = false))

    @Test
    fun noTrayOutsideSlimModeOrOnTheRail() {
        assertEquals(emptyList<TrayAction>(), Places.trayActions(slim = false, rail = false, hasSearch = true, hasPencil = true))
        assertEquals(emptyList<TrayAction>(), Places.trayActions(slim = true, rail = true, hasSearch = true, hasPencil = true))
    }
}
