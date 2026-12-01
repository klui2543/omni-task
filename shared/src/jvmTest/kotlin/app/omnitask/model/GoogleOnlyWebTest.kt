package app.omnitask.model

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The phone reads Google's calendar list the way the web app does (web/src/calendar.ts): calendars with selected not
 * false, asked with minAccessRole=reader. If the web copy changes its rule, this fails, so the two are looked at together.
 */
class GoogleOnlyWebTest {

    private val web = File("../web/src/calendar.ts")

    @Test
    fun theWebAppReadsTheListByTheSameRule() {
        assertTrue(web.isFile, "web/src/calendar.ts not found from ${File(".").absolutePath}")
        val text = web.readText()
        assertTrue("minAccessRole=${GoogleOnly.MIN_ACCESS_ROLE}" in text, "the web app no longer asks minAccessRole=${GoogleOnly.MIN_ACCESS_ROLE}")
        assertTrue(Regex("""\.filter\(\(c\) => c\.selected !== false\)""").containsMatchIn(text), "the web app no longer keeps selected !== false")
        // The same answers for the same list: what the web keeps (selected !== false) the phone counts as shown in Google.
        val body = """{"items":[{"id":"a@x","summary":"A"},{"id":"b@x","summary":"B","selected":true},{"id":"c@x","summary":"C","selected":false}]}"""
        val (listed, _) = GoogleOnly.parseList(body)!!
        assertEquals(listOf("a@x", "b@x"), listed.filter { GoogleOnly.shownInGoogle(it) }.map { it.id })
    }
}
