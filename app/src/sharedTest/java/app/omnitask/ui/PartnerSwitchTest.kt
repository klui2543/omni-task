package app.omnitask.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.omnitask.data.CalendarReader
import app.omnitask.data.FreeTimeSource
import app.omnitask.data.GoogleReadMode
import app.omnitask.model.Profile
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The switch "ปฏิทินของแฟน" under a calendar's label and colour (owner, 2026-12-23): whose it is, whatever its label. */
@RunWith(AndroidJUnit4::class)
class PartnerSwitchTest {

    @get:Rule
    val rule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val job = -987654321L

    @After
    fun clear() = CalendarStyles.set(context, job, null)

    @Test
    fun theSwitchSaysWhoseItIsAndKeepsTheLabel() {
        CalendarStyles.set(context, job, CalendarStyles.Style(1, "เบบี้รักยิ้ม"))
        assertFalse(CalendarStyles.isPartner(job))
        rule.setContent { OmniTheme { Column { CalendarStyleEditor(context, job) } } }
        rule.onNode(isToggleable()).assertIsOff().performClick()
        rule.waitForIdle()
        rule.onNode(isToggleable()).assertIsOn()
        assertEquals(CalendarStyles.Style(1, "เบบี้รักยิ้ม", partner = true), CalendarStyles.of(job))
        assertEquals(setOf(job), CalendarStyles.partners())
        // The app's usual colour takes the colour and the label back, not whose it is.
        rule.onNodeWithText("ใช้สีเดิมของแอป").performClick()
        rule.waitForIdle()
        assertTrue(CalendarStyles.isPartner(job))
        assertNull(CalendarStyles.label(job))
        rule.onNode(isToggleable()).performClick()
        rule.waitForIdle()
        assertNull("nothing left to keep", CalendarStyles.of(job))
    }

    @Test
    fun thePartnersCalendarTakesNoneOfTheOwnersTimeEvenWithNoLabel() {
        CalendarStyles.set(context, job, CalendarStyles.Style(null, "", partner = true))
        val calendars = listOf(CalendarReader.Calendar(job, "Job", "Google", isGoogle = true, visible = true, writable = false, direct = true))
        assertEquals(setOf(job), realDayFacts(calendars, Profile(), emptyMap()).othersCalendars)
        assertEquals("แฟน", CalendarStyles.whose(job))
    }

    @Test
    fun whatWasKeptBeforeTheSwitchStillReads() {
        assertEquals(CalendarStyles.Style(1, "แฟน", partner = true), CalendarStyles.decode("1|แฟน", null))
        assertEquals(CalendarStyles.Style(1, "เบบี้รักยิ้ม"), CalendarStyles.decode("1|เบบี้รักยิ้ม", null))
        assertEquals("switched off stays off, whatever the label", CalendarStyles.Style(null, "แฟน"), CalendarStyles.decode("|แฟน", false))
    }

    @Test
    fun theSwitchIsKeptBesideTheColourAndLabelWhichAnOlderBuildStillReads() {
        listOf(CalendarStyles.Style(null, "แฟน"), CalendarStyles.Style(null, "", partner = true), CalendarStyles.Style(0, "เบบี้รักยิ้ม", partner = true)).forEach {
            CalendarStyles.set(context, job, it)
            assertEquals(it, CalendarStyles.kept(context)[job])
        }
        val prefs = context.getSharedPreferences("omni-calendar-style", Context.MODE_PRIVATE)
        assertEquals("0|เบบี้รักยิ้ม", prefs.getString(job.toString(), null))
        CalendarStyles.set(context, job, null)
        assertNull(CalendarStyles.kept(context)[job])
    }

    @Test
    fun aPartnersCalendarReadFromGoogleIsMissedWhileThatReadingIsOff() {
        val was = GoogleReadMode.isOn(context)
        try {
            GoogleReadMode.set(context, false)
            assertFalse(FreeTimeSource.partnerMissing(context))
            CalendarStyles.set(context, job, CalendarStyles.Style(null, "เบบี้รักยิ้ม", partner = true))
            assertTrue(FreeTimeSource.partnerMissing(context))
            GoogleReadMode.set(context, true)
            assertFalse("gone from Google's list, or on the phone now: it must not hold the rest back for good", FreeTimeSource.partnerMissing(context))
        } finally {
            GoogleReadMode.set(context, was)
        }
    }
}
