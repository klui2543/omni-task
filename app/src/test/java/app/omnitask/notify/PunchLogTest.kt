package app.omnitask.notify

import app.omnitask.notify.PunchLog.Entry
import app.omnitask.notify.PunchLog.Step
import kotlinx.datetime.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The settings' story of the last punch reminder (owner's pick ข, 2026-12-21), from the steps [PunchLog] keeps. */
class PunchLogTest {

    private val locked = "locked=y;screenOn=n;notifications=y;channel=4;fullScreen=n;exact=y"
    private fun e(h: Int, m: Int, s: Int, id: String, step: Step, note: String = "", state: String = locked) =
        Entry(LocalDateTime(2026, 12, 21, h, m, s), id, step, state, note)

    @Test
    fun nothingKeptShowsNothing() = assertNull(PunchLog.summary(emptyList()))

    @Test
    fun aTryThatCameButDidNotShowSaysSoWithThePhoneState() {
        val s = PunchLog.summary(listOf(
            e(8, 15, 0, "punch-test-in", Step.TRY_SET, "2026-12-21T08:15:10"),
            e(8, 15, 12, "punch-test-in", Step.FIRED, ""),
        ))!!
        assertTrue(s.title, s.title.startsWith("ลองเตือนล่าสุด 08:15"))
        assertTrue(s.title, s.title.endsWith("ปลุกมาแล้ว แต่ไม่ได้เด้ง"))
        assertTrue(s.bad)
        assertEquals("เวลาตั้ง 08:15:10 ถึงจริง 08:15:12", s.lines[0])
        assertTrue(s.lines.contains("จอล็อกอยู่: ใช่"))
        assertTrue(s.lines.contains("สิทธิ์เต็มจอ: ปิด"))
        assertTrue(s.lines.contains("ช่องแจ้งเตือน: สูง"))
    }

    @Test
    fun aTryNotComeYetSaysTheAlarmHasNotCome() {
        val s = PunchLog.summary(listOf(e(8, 15, 0, "punch-test-out", Step.TRY_SET, "2026-12-21T08:15:10")))!!
        assertTrue(s.title, s.title.endsWith("ตั้งแล้ว ตัวปลุกยังไม่มา"))
        assertEquals("เวลาตั้ง 08:15:10 ถึงจริง ยังไม่ถึง", s.lines[0])
    }

    @Test
    fun theLatestReminderIsTheOneTold() {
        val s = PunchLog.summary(listOf(
            e(8, 15, 0, "punch-test-in", Step.TRY_SET, "2026-12-21T08:15:10"),
            e(8, 15, 12, "punch-test-in", Step.FIRED),
            e(8, 15, 12, "punch-test-in", Step.POSTED),
            e(8, 15, 13, "punch-test-in", Step.SCREEN_OPENED),
            e(16, 30, 1, "punch-out-x", Step.FIRED),
            e(16, 30, 1, "punch-out-x", Step.NOT_UP),
        ))!!
        assertTrue(s.title, s.title.startsWith("เตือนล่าสุด 16:30"))
        assertTrue(s.title, s.title.endsWith("ระบบเอาแจ้งเตือนออก"))
    }

    @Test
    fun fullScreenOpenedIsGood() {
        val s = PunchLog.summary(listOf(
            e(8, 15, 0, "punch-test-in", Step.TRY_SET, "2026-12-21T08:15:10"),
            e(8, 15, 12, "punch-test-in", Step.FIRED),
            e(8, 15, 12, "punch-test-in", Step.POSTED),
            e(8, 15, 13, "punch-test-in", Step.SCREEN_OPENED),
        ))!!
        assertFalse(s.bad)
        assertTrue(s.title, s.title.endsWith("ขึ้นเต็มจอ"))
    }

    @Test
    fun aTryThatCouldNotBeSetShowsTheError() {
        val s = PunchLog.summary(listOf(e(8, 0, 0, "punch-test", Step.TRY_FAILED, "IllegalStateException: boom")))!!
        assertTrue(s.title, s.title.endsWith("ตั้งเตือนไม่ได้"))
        assertTrue(s.lines.contains("ข้อผิดพลาด: IllegalStateException: boom"))
    }

    @Test
    fun aStepRoundTripsThroughItsLine() {
        val x = e(8, 15, 0, "punch-in-a", Step.POSTED, "a\tb")
        assertEquals(x.copy(note = "a b"), PunchLog.decode(PunchLog.encode(x)))
    }
}
