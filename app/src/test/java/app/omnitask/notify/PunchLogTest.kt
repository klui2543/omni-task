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

    private fun ms(h: Int, m: Int, s: Int) =
        java.time.LocalDateTime.of(2026, 12, 21, h, m, s).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()

    @Test
    fun aTryThatNeverCameTellsWhichExtraAlarmDidAndHowLongTheAppWasHeld() {
        val s = PunchLog.summary(listOf(
            e(8, 0, 0, "punch-test", Step.TRY_PRESSED),
            e(8, 0, 1, "punch-test-in", Step.TRY_SET, "2026-12-21T08:00:11"),
            e(8, 0, 1, "punch-test-in", Step.PROBES_SET, "${ms(8, 0, 31)} ${ms(8, 0, 46)}"),
            e(8, 0, 32, "punch-test-in", Step.PROBE_CLOCK, "${ms(8, 0, 31)}"),
            e(8, 0, 32, "punch-test-in", Step.HELD, "${ms(8, 0, 6)} 26000 4000"),
            e(8, 0, 40, "punch-test-in", Step.LONG_WAKE, "${ms(8, 0, 28)} 12400 RESCAN"),
            e(8, 3, 0, "punch-test-in", Step.HELD, "${ms(8, 0, 47)} 133000 0"),
            e(8, 3, 0, "punch-test-in", Step.WATCHED),
        ))!!
        assertTrue(s.title, s.title.endsWith("ตั้งแล้ว ตัวปลุกยังไม่มา"))
        assertTrue(s.bad)
        assertTrue(s.lines.toString(), s.lines.contains("ลองแบบนาฬิกาปลุก: ตั้ง 08:00:31 ถึงจริง 08:00:32 (จอล็อก)"))
        assertTrue(s.lines.toString(), s.lines.contains("ลองแบบตัวแยก: ตั้ง 08:00:46 ถึงจริง ยังไม่ถึง"))
        assertTrue(s.lines.toString(), s.lines.contains("เครื่องพักแอป: 08:00:06 นาน 26 วินาที (ทั้งเครื่องหลับ 4 วินาที), 08:00:47 นาน 133 วินาที (ทั้งเครื่องหลับ 0 วินาที)"))
        assertTrue(s.lines.toString(), s.lines.contains("ตัวปลุกอื่นที่ทำงานนาน: ตรวจแผนใหม่ 08:00:28 นาน 12 วินาที"))
    }

    @Test
    fun aRealReminderAfterATryHasNoLinesOfTheTry() {
        val s = PunchLog.summary(listOf(
            e(8, 0, 1, "punch-test-in", Step.TRY_SET, "2026-12-21T08:00:11"),
            e(8, 0, 1, "punch-test-in", Step.PROBES_SET, "1 2"),
            e(8, 0, 20, "punch-in-a", Step.FIRED, "1"),
            e(8, 1, 16, "punch-test-in", Step.WATCHED),
        ))!!
        assertTrue(s.title, s.title.startsWith("เตือนล่าสุด"))
        assertFalse(s.lines.toString(), s.lines.any { it.startsWith("ลองแบบ") || it.startsWith("เครื่องพักแอป") })
    }

    @Test
    fun aSecondPressIsNotToldWithTheFirstOnesExtraAlarms() {
        val s = PunchLog.summary(listOf(
            e(8, 0, 20, "punch-test", Step.TRY_PRESSED),
            e(8, 0, 21, "punch-test-in", Step.HELD, "${ms(8, 0, 6)} 9000 0"),
            e(8, 0, 22, "punch-test-in", Step.TRY_SET, "2026-12-21T08:00:32"),
            e(8, 0, 22, "punch-test-in", Step.PROBES_SET, "${ms(8, 0, 52)} ${ms(8, 1, 7)}"),
            e(8, 0, 31, "punch-test-in", Step.PROBE_CLOCK, "${ms(8, 0, 31)}"),
            e(8, 0, 50, "punch-test-in", Step.EXITED, "${ms(8, 5, 40)} ${ms(8, 0, 30)} 13"),
        ))!!
        assertTrue(s.lines.toString(), s.lines.contains("ลองแบบนาฬิกาปลุก: ตั้ง 08:00:52 ถึงจริง ยังไม่ถึง"))
        assertTrue(s.lines.toString(), s.lines.contains("แอปถูกปิด: 08:05:40 หยุดวิ่งตั้งแต่ 08:00:30 เหตุหมายเลข 13"))
        assertFalse(s.lines.toString(), s.lines.any { it.startsWith("เครื่องพักแอป") })
    }

    @Test
    fun everyStillTimeIsKeptWithHowLongThePhoneSlept() {
        val h = PunchProbe.Held(0, 0, 1_000)
        assertNull(h.beat(600, 600, 1_600))
        assertEquals("1600 20000 15000", h.beat(20_600, 5_600, 21_600))
        assertNull(h.beat(21_100, 6_100, 22_100))
        assertEquals("22100 60000 0", h.beat(81_100, 66_100, 82_100))
    }
}
