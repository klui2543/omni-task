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
            e(16, 30, 1, "punch-out-x", Step.POSTED),
        ))!!
        assertTrue(s.title, s.title.startsWith("เตือนล่าสุด 16:30"))
        assertTrue(s.title, s.title.endsWith("ส่งแจ้งเตือนแล้ว จอเต็มไม่ขึ้น"))
        assertTrue(s.bad)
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
        assertTrue(s.title, s.title.endsWith("ขึ้นเต็มจอบนหน้าล็อก"))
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

    @Test
    fun aPressNotSetYetSaysSo() {
        val s = PunchLog.summary(listOf(e(8, 0, 0, "punch-test", Step.TRY_PRESSED)))!!
        assertTrue(s.title, s.title.endsWith("กดแล้ว ยังตั้งเตือนไม่เสร็จ"))
    }

    @Test
    fun aTryIsToldFromItsPressAndARealOneBetweenIsLeftOut() {
        val s = PunchLog.summary(listOf(
            e(8, 0, 0, "punch-test", Step.TRY_PRESSED),
            e(8, 0, 1, "punch-test-in", Step.TRY_SET, "2026-12-21T08:00:11"),
            e(8, 0, 5, "punch-in-a", Step.FIRED, "1"),
            e(8, 0, 12, "punch-test-in", Step.FIRED, "1"),
        ))!!
        assertTrue(s.title, s.title.startsWith("ลองเตือนล่าสุด 08:00"))
        assertEquals("เวลาตั้ง 08:00:11 ถึงจริง 08:00:12", s.lines[0])
    }

    @Test
    fun postedWithThePhoneUnlockedIsNotBad() {
        val open = "locked=n;screenOn=y;notifications=y;channel=4;fullScreen=y;exact=y"
        val s = PunchLog.summary(listOf(
            e(9, 0, 0, "punch-in-a", Step.FIRED, state = open),
            e(9, 0, 0, "punch-in-a", Step.POSTED, state = open),
        ))!!
        assertFalse(s.bad)
    }

    @Test
    fun wholeMinutesKeepTheirSeconds() {
        val s = PunchLog.summary(listOf(e(8, 15, 0, "punch-test-in", Step.TRY_SET, "2026-12-21T08:15")))!!
        assertEquals("เวลาตั้ง 08:15:00 ถึงจริง ยังไม่ถึง", s.lines[0])
    }

    @Test
    fun anAppStartThatLostThePermissionIsTold() {
        val s = PunchLog.summary(listOf(
            e(8, 15, 0, "punch-test-in", Step.TRY_SET, "2026-12-21T08:15:10"),
            e(8, 15, 12, "punch-test-in", Step.FIRED),
            e(9, 0, 0, "punch-app", Step.APP_STATE, "before=y 0.2.579 now=n 0.2.581"),
        ))!!
        assertTrue(s.lines.last(), s.lines.last().endsWith("09:00 before=y 0.2.579 now=n 0.2.581"))
        // The app step is not a step of the reminder: the story's title and outcome stay the reminder's.
        assertTrue(s.title, s.title.endsWith("ปลุกมาแล้ว แต่ไม่ได้เด้ง"))
    }
}
