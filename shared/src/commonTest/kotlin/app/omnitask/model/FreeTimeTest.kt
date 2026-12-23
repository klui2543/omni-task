package app.omnitask.model

import app.omnitask.notify.CalendarEvent
import app.omnitask.time.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The owner's free time (specs/free-time), on the real shifts of 22 December 2026 to January 2027 as the mock the
 * owner picked showed them.
 */
class FreeTimeTest {

    private val shiftCal = 7L
    private val ownCal = 3L
    private val partnerCal = 5L
    private val profile = Profile(exists = true, wake = LocalTime.of(7, 0), sleep = LocalTime.of(22, 30))
    private val facts = RealDay.Facts(
        job = RealDay.Job.WEEKDAYS,
        daysOff = mapOf(d("2026-12-31") to "วันสิ้นปี", d("2027-01-01") to "วันขึ้นปีใหม่"),
        shiftCalendars = setOf(shiftCal), othersCalendars = setOf(partnerCal),
    )
    private var id = 1L

    private fun d(s: String) = LocalDate.parse(s)
    private fun timed(cal: Long, title: String, from: String, to: String) = CalendarEvent(id++, title, LocalDateTime.parse(from), LocalDateTime.parse(to), calendarId = cal)
    private fun allDay(cal: Long, title: String, day: String, days: Long = 1) =
        CalendarEvent(id++, title, d(day).atStartOfDay(), d(day).plusDays(days).atStartOfDay(), allDay = true, calendarId = cal)

    private val shifts = listOf("2026-12-22", "2026-12-24", "2026-12-26", "2026-12-27", "2026-12-28", "2026-12-30", "2027-01-05")
        .map { timed(shiftCal, "O11 รอบ 3", "${it}T02:30", "${it}T08:30") } +
        listOf("2026-12-23", "2026-12-28", "2027-01-03").map { timed(shiftCal, "O11 รอบ 1", "${it}T16:30", "${it}T21:30") }

    private fun input(events: List<CalendarEvent> = shifts, facts: RealDay.Facts = this.facts, now: String = "2026-12-22T17:00", memory: DayFill.Memory = DayFill.Memory(), sleeps: List<SleepSession>? = null) =
        DayFill.Input(emptyList(), events, profile, facts, LocalDateTime.parse(now), memory, sleeps = sleeps)

    private fun slept(from: String, to: String) = SleepSession(LocalDateTime.parse(from), LocalDateTime.parse(to))

    private fun days(inp: DayFill.Input = input(), from: String = "2026-12-22", to: String = "2027-01-31") = FreeTime.days(inp, d(from), d(to))
    private fun List<FreeTime.Day>.on(s: String) = first { it.date == d(s) }
    private fun FreeTime.Day.text() = free.joinToString { FreeTime.hm(it.from) + "-" + FreeTime.hm(it.to) }

    @Test
    fun theWeekOfTheMock() {
        val week = days()
        assertEquals("16:45-24:00", week.on("2026-12-22").text())
        assertEquals("21:45-24:00", week.on("2026-12-23").text())
        assertEquals("16:45-24:00", week.on("2026-12-24").text())
        assertEquals("16:45-24:00", week.on("2026-12-25").text(), "a night shift at 02:30 moves nothing the evening before")
        assertEquals("08:45-24:00", week.on("2026-12-26").text(), "no sleep is taken off that the watch has not recorded")
        assertNull(week.on("2026-12-26").nap)
        assertEquals("21:45-24:00", week.on("2026-12-28").text())
        assertNull(week.on("2026-12-24").nap)
    }

    @Test
    fun theProfilesSleepTimesChangeNothing() {
        val early = Profile(exists = true, wake = LocalTime.of(4, 0), sleep = LocalTime.of(20, 0))
        val late = Profile(exists = true, wake = LocalTime.of(11, 0), sleep = LocalTime.of(2, 0))
        fun on(p: Profile) = days(DayFill.Input(emptyList(), shifts, p, facts, LocalDateTime.parse("2026-12-22T17:00"), DayFill.Memory()))
        assertEquals(on(early), on(late))
        assertEquals("08:00-24:00", on(late).on("2026-12-31").text())
    }

    @Test
    fun aDaysPiecesCoverItWithoutHoles() {
        days().forEach { day ->
            assertEquals(0, day.pieces.first().from)
            assertEquals(1440, day.pieces.last().to)
            day.pieces.zipWithNext { a, b -> assertEquals(a.to, b.from); assertTrue(a.kind != b.kind) }
        }
    }

    @Test
    fun nowIsFreeUntilMidnight() {
        val now = assertNotNull(FreeTime.now(days(), LocalDateTime.parse("2026-12-22T17:00")))
        assertTrue(now.free)
        assertEquals("ว่างถึง 24:00", FreeTime.headline(now))
        assertEquals("เหลือ 7 ชม.", FreeTime.detail(now))
        assertEquals(listOf(FreeTime.Piece(1020, 1440, FreeTime.Kind.FREE)), now.bar)
    }

    @Test
    fun aBusyNowSaysWhenItIsFreeAgain() {
        fun at(s: String) = assertNotNull(FreeTime.now(days(), LocalDateTime.parse(s))).let { FreeTime.headline(it) to FreeTime.detail(it) }
        assertEquals("ทำงานถึง 16:30" to "ว่างอีกที วันนี้ 16:45 นาน 7 ชม. 15 น.", at("2026-12-22T12:00"))
        assertEquals("ทำงานถึง 16:30" to "ว่างอีกที วันนี้ 21:45 นาน 2 ชม. 15 น.", at("2026-12-23T12:00"))
        assertEquals("อยู่เวรถึง 21:30" to "ว่างอีกที วันนี้ 21:45 นาน 2 ชม. 15 น.", at("2026-12-23T18:00"))
        assertEquals("ยังไม่ว่าง", at("2026-12-22T16:35").first)
        assertEquals("ว่างถึง 24:00", at("2026-12-22T22:00").first)
        assertEquals("ยังไม่ว่าง" to "ว่างอีกที วันนี้ 16:45 นาน 7 ชม. 15 น.", at("2026-12-25T00:10"))
        assertEquals("ยังไม่ว่าง" to "ว่างอีกที วันนี้ 16:45 นาน 7 ชม. 15 น.", at("2026-12-25T08:10"), "the job comes next: no time that reads as free from then")
        assertEquals("ยังไม่ว่าง" to "ว่างอีกที วันนี้ 08:00 นาน 16 ชม.", at("2026-12-31T07:30"))
        assertEquals("อยู่เวรถึง 08:30", at("2026-12-24T03:00").first)
    }

    @Test
    fun theSleepAfterANightShiftIsTheWatchsAndNeverAGuess() {
        val sleeps = listOf(
            slept("2026-12-25T22:00", "2026-12-26T01:45"), // before the shift
            slept("2026-12-26T09:10", "2026-12-26T12:40"),
            slept("2026-12-26T22:30", "2026-12-27T01:30"), // the next night
            slept("2026-12-25T13:00", "2026-12-25T14:00"), // no night shift that morning
        )
        val week = days(input(sleeps = sleeps))
        val day = week.on("2026-12-26")
        assertEquals(FreeTime.Span(9 * 60 + 10, 12 * 60 + 40), day.nap)
        assertEquals("12:40-24:00", day.text())
        assertNull(week.on("2026-12-25").nap)
        val now = assertNotNull(FreeTime.now(week, LocalDateTime.parse("2026-12-26T10:00")))
        assertEquals("นอนถึง 12:40", FreeTime.headline(now))
    }

    @Test
    fun besideTheHeadlineTodayGoesUnsaid() {
        fun at(s: String) = FreeTime.side(assertNotNull(FreeTime.now(days(), LocalDateTime.parse(s))))
        assertEquals(FreeTime.Side("เหลืออีก", null, "7 ชม.", null), at("2026-12-22T17:00"))
        assertEquals(FreeTime.Side("ว่างอีกที", "16:45", "นาน 7 ชม. 15 น.", null), at("2026-12-22T12:00"))
    }

    @Test
    fun besideTheHeadlineAnotherDayIsNamed() {
        val all = days(input(shifts + timed(ownCal, "ค่าย", "2027-01-15T18:00", "2027-01-17T11:00")))
        val now = assertNotNull(FreeTime.now(all.filter { it.date >= d("2027-01-16") }, LocalDateTime.parse("2027-01-16T09:00")))
        assertEquals("ว่างอีกที พรุ่งนี้", assertNotNull(FreeTime.side(now)).lead)
    }

    @Test
    fun aShiftPastMidnightTellsItsRealEnd() {
        val all = days(input(shifts + timed(shiftCal, "O9 รอบ 2", "2027-01-12T21:30", "2027-01-13T02:30") + timed(shiftCal, "ต่อเวร", "2027-01-13T02:30", "2027-01-13T08:30")))
        fun at(s: String) = assertNotNull(FreeTime.now(all.filter { it.date >= LocalDateTime.parse(s).date }, LocalDateTime.parse(s)))
        assertEquals("อยู่เวรถึง 08:30", FreeTime.headline(at("2027-01-12T22:00")), "the shift right after it counts on")
        assertEquals(1440, at("2027-01-12T22:00").until, "drawn again at midnight all the same")
        assertEquals("อยู่เวรถึง 08:30", FreeTime.headline(at("2027-01-13T01:00")))
    }

    @Test
    fun anEventOverDaysNamesTheDayItEnds() {
        val all = days(input(shifts + timed(ownCal, "ค่าย", "2027-01-15T18:00", "2027-01-17T20:00")))
        val now = assertNotNull(FreeTime.now(all.filter { it.date >= d("2027-01-15") }, LocalDateTime.parse("2027-01-15T19:00")))
        assertEquals("มีนัดถึง อาทิตย์ 20:00", FreeTime.headline(now))
        for (start in listOf("2027-01-15T18:00", "2027-01-16T08:00")) {
            val short = days(input(shifts + timed(ownCal, "ค่าย", start, "2027-01-17T11:00")))
            val sat = assertNotNull(FreeTime.now(short.filter { it.date >= d("2027-01-16") }, LocalDateTime.parse("2027-01-16T09:00")))
            assertEquals("มีนัดถึง พรุ่งนี้ 11:00", FreeTime.headline(sat))
        }
    }

    @Test
    fun aShiftWithHoursIsToldBeforeOneWithout() {
        val all = days(input(shifts + allDay(shiftCal, "I-8", "2026-12-23")))
        val now = assertNotNull(FreeTime.now(all.filter { it.date >= d("2026-12-23") }, LocalDateTime.parse("2026-12-23T17:00")))
        assertEquals("อยู่เวรถึง 21:30", FreeTime.headline(now))
    }

    @Test
    fun theBarOfAShiftGoesOnToTheFreeTimeAfterIt() {
        val now = assertNotNull(FreeTime.now(days().filter { it.date >= d("2026-12-23") }, LocalDateTime.parse("2026-12-23T18:00")))
        assertEquals(listOf(FreeTime.Piece(1080, 1290, FreeTime.Kind.SHIFT), FreeTime.Piece(1290, 1305, FreeTime.Kind.REST), FreeTime.Piece(1305, 1440, FreeTime.Kind.FREE)), now.bar)
    }

    @Test
    fun anEventInTheDayJobDoesNotEndIt() {
        val lunch = timed(ownCal, "ประชุม", "2026-12-23T13:00", "2026-12-23T14:00")
        val now = assertNotNull(FreeTime.now(days(input(shifts + lunch)).filter { it.date >= d("2026-12-23") }, LocalDateTime.parse("2026-12-23T10:00")))
        assertEquals("ทำงานถึง 16:30", FreeTime.headline(now))
    }

    @Test
    fun theLastMinuteAndTheFirstOfAStretch() {
        fun at(s: String) = assertNotNull(FreeTime.now(days(), LocalDateTime.parse(s)))
        assertEquals("เหลือ 1 น.", FreeTime.detail(at("2026-12-22T23:59")))
        assertFalse(at("2026-12-23T00:00").free)
        assertFalse(at("2026-12-22T16:44").free)
        assertTrue(at("2026-12-22T16:45").free)
    }

    @Test
    fun theFreestDayIsToldWithNoWordForWhatItSuits() {
        val week = days(to = "2026-12-28")
        val freest = FreeTime.freest(week)
        assertEquals(week.filter { it.total > 0 }.maxOf { it.total }, freest.first().total)
        assertEquals(freest.map { it.total }.sortedDescending(), freest.map { it.total })
        // A morning after a night shift counts like any other day: it is free time all the same.
        assertTrue(freest.any { it.date == d("2026-12-26") })
        // No word for deep or light work, on a weekday or after a night shift.
        assertNull(FreeTime.fit(week.on("2026-12-25")))
        assertNull(FreeTime.fit(week.on("2026-12-26")))
    }

    @Test
    fun theMonthsFullDaysOffAndLongRun() {
        val all = days()
        val dec = FreeTime.month(all.filter { it.date.monthNumber == 12 })
        assertEquals(listOf(d("2026-12-31")), dec.off.map { it.date })
        assertEquals(6, dec.nights)
        assertEquals(9, dec.run.size)
        assertEquals(dec.run.maxOf { it.total }, dec.freestInRun?.total)
        assertTrue(FreeTime.month(all.filter { it.date.monthNumber == 1 }).off.any { it.date == d("2027-01-01") })
        assertNull(dec.unknownFrom)
    }

    @Test
    fun aMonthNotPostedYetIsNeverPromised() {
        val feb = days(from = "2027-02-01", to = "2027-02-28")
        assertTrue(feb.none { it.posted })
        assertTrue(FreeTime.freest(feb).isEmpty())
        assertTrue(feb.all { FreeTime.fit(it) == FreeTime.Fit.UNKNOWN })
        val m = FreeTime.month(feb)
        assertTrue(m.off.isEmpty() && m.freestInRun == null && m.run.isEmpty())
        assertEquals(d("2027-02-01"), m.unknownFrom)
        assertTrue(days(from = "2027-01-28").all { it.posted }, "a month with a shift in it is posted to its end")
    }

    @Test
    fun anEmptyShiftCalendarIsNotAMonthWithoutShifts() {
        assertTrue(days(input(emptyList())).none { it.posted })
        assertTrue(days(input(emptyList(), facts.copy(shiftCalendars = emptySet()))).all { it.posted }, "no shift calendar: nothing to wait for")
    }

    @Test
    fun aShiftWithoutHoursTakesTheDayButANoteAboutShiftsDoesNot() {
        val with = days(input(shifts + allDay(shiftCal, "I-8 รอบกลางวัน", "2027-01-17") + allDay(ownCal, "ตารางเวรออก", "2027-01-24")))
        assertEquals("", with.on("2027-01-17").text())
        assertFalse(with.on("2027-01-17").dayOff)
        val now = assertNotNull(FreeTime.now(with.filter { it.date >= d("2027-01-17") }, LocalDateTime.parse("2027-01-17T10:00")))
        assertEquals("มีเวรวันนี้ ไม่ระบุเวลา", FreeTime.headline(now))
        assertTrue(with.on("2027-01-24").dayOff)
        // Nor does such a note post the shifts of its month.
        assertFalse(days(input(shifts + allDay(ownCal, "ตารางเวรออก", "2027-02-20")), from = "2027-02-10", to = "2027-02-10").single().posted)
    }

    @Test
    fun someoneElsesCalendarChangesNothing() {
        val theirs = listOf(timed(partnerCal, "คลังยาดี ท่าพระ", "2026-12-22T17:00", "2026-12-22T22:00"), allDay(partnerCal, "ไปเที่ยวเชียงใหม่", "2026-12-25"))
        assertEquals(days(), days(input(shifts + theirs)))
    }

    @Test
    fun theTimeTogetherIsWhatThePartnerHasFreeToo() {
        val theirs = listOf(
            timed(partnerCal, "ประชุม", "2026-12-26T10:00", "2026-12-26T13:00"), timed(partnerCal, "ตีแบด", "2026-12-26T17:00", "2026-12-26T18:30"),
            timed(partnerCal, "เดินทาง", "2026-12-24T18:00", "2026-12-25T17:00"),
            allDay(partnerCal, "กลับบ้าน", "2026-12-25", 2),
        )
        val with = FreeTime.withPartner(days(), theirs)
        fun both(s: String) = with.on(s).both.joinToString { FreeTime.hm(it.from) + "-" + FreeTime.hm(it.to) }
        assertEquals("", both("2026-12-26"), "กลับบ้าน takes its whole days")
        val timed = FreeTime.withPartner(days(), theirs.filter { !it.allDay })
        assertEquals("08:45-10:00, 13:00-17:00, 18:30-24:00", timed.on("2026-12-26").both.joinToString { FreeTime.hm(it.from) + "-" + FreeTime.hm(it.to) })
        assertEquals("16:45-18:00", both("2026-12-24"), "an entry past midnight takes both evenings")
        assertEquals("17:00-24:00", timed.on("2026-12-25").both.joinToString { FreeTime.hm(it.from) + "-" + FreeTime.hm(it.to) })
        assertEquals("21:45-24:00", both("2026-12-23"), "only inside what the owner has free")
        assertEquals(listOf(FreeTime.Theirs("กลับบ้าน", true)), with.on("2026-12-26").theirs)
        assertEquals(emptyList(), with.on("2026-12-27").theirs)
        assertEquals(days().map { it.free }, with.map { it.free }, "the owner's own numbers stay")
        assertEquals("15:00-17:00, 18:30-24:00", timed.on("2026-12-26").from(15 * 60).both.joinToString { FreeTime.hm(it.from) + "-" + FreeTime.hm(it.to) })
        assertEquals("13:00-17:00, 18:30-24:00", timed.on("2026-12-26").from(9 * 60 + 50).both.joinToString { FreeTime.hm(it.from) + "-" + FreeTime.hm(it.to) }, "ten minutes left is not an hour together")
        val moment = FreeTime.withPartner(days(), listOf(timed(partnerCal, "เตือน", "2026-12-26T09:20", "2026-12-26T09:20")))
        assertEquals(moment.on("2026-12-26").free, moment.on("2026-12-26").both, "an entry with no length takes nothing")
        assertEquals(d("2026-12-26"), FreeTime.togetherDays(timed.filter { it.date <= d("2026-12-26") }).first().date)
        // With January's shifts not out yet, its days may still fill up.
        val december = FreeTime.withPartner(days(input(shifts.filter { it.begin.date < d("2027-01-01") })), theirs)
        assertTrue(december.any { !it.posted && it.both.isNotEmpty() })
        assertTrue(FreeTime.togetherDays(december).let { t -> t.isNotEmpty() && t.all { it.posted } })
    }

    @Test
    fun anAllDayEntryOfThePartnersIsReadByItsNameOrAsked() {
        // The names in the partner's own calendar, December 2026 to February 2027.
        listOf("จ่าย shopee", "จ่ายบัตร Kbank 2 ใบ", "ตัดรอบ ttb", "จ่ายค่าทริป", "วันหยุด").forEach { assertEquals(FreeTime.Whole.NOTHING, FreeTime.whole(it), it) }
        listOf("กลับบ้าน", "ไปเที่ยววันหยุด", "Japan trip", "ลา", "ลา 2 วัน").forEach { assertEquals(FreeTime.Whole.DAY, FreeTime.whole(it), it) }
        assertEquals(FreeTime.Whole.SHIFT, FreeTime.whole("ซ้อมเวร"))
        listOf("Ambu กินเลี้ยง", "ปีใหม่ฝ่าย", "ตีแบดพี่ๆ", "หยุดเวร", "เวรดึก", "จ่ายค่าเวร", "จ่ายยา", "ลาบ", "Stripe").forEach { assertEquals(FreeTime.Whole.ASK, FreeTime.whole(it), it) }
    }

    @Test
    fun nothingIsSharedOnADayStillToAnswerAndTheAnswerDecides() {
        val theirs = listOf(allDay(partnerCal, "Ambu กินเลี้ยง", "2026-12-26"), allDay(partnerCal, "ambu กินเลี้ยง ", "2027-01-09"), allDay(partnerCal, "จ่าย shopee", "2026-12-25"))
        val asked = FreeTime.withPartner(days(), theirs)
        assertTrue(asked.on("2026-12-26").let { it.unsure && it.both.isEmpty() })
        assertEquals(asked.on("2026-12-25").free, asked.on("2026-12-25").both, "a payment takes nothing")
        assertEquals(listOf(FreeTime.Ask("Ambu กินเลี้ยง", d("2026-12-26"), null, more = 1)), FreeTime.asks(asked), "one name is one question")
        val key = FreeTime.askKey("Ambu กินเลี้ยง")
        val busy = FreeTime.withPartner(days(), theirs, mapOf(key to true))
        assertTrue(busy.on("2026-12-26").let { !it.unsure && it.both.isEmpty() } && busy.on("2027-01-09").both.isEmpty())
        assertEquals(true, FreeTime.asks(busy).single().answer, "an answered one stays, to be changed")
        val home = FreeTime.withPartner(days(), theirs + allDay(partnerCal, "กลับบ้าน", "2026-12-26"))
        assertTrue(home.on("2026-12-26").let { !it.unsure && it.both.isEmpty() }, "busy anyway: nothing to ask that day")
        assertEquals(d("2027-01-09"), FreeTime.asks(home).single().date)
        val free = FreeTime.withPartner(days(), theirs, mapOf(key to false))
        assertEquals(free.on("2026-12-26").free, free.on("2026-12-26").both)
    }

    @Test
    fun aShiftOfThePartnersWithNoTimesTakesTheHoursOfADay() {
        val with = FreeTime.withPartner(days(), listOf(allDay(partnerCal, "ซ้อมเวร", "2027-01-09")))
        assertTrue(with.on("2027-01-09").both.let { it.isNotEmpty() && it.all { s -> s.to <= 8 * 60 + 30 || s.from >= 16 * 60 + 30 } })
    }

    @Test
    fun aLabelFromBeforeTheSwitchSaysWhetherItIsThePartners() {
        listOf("แฟน", "เวรแฟน", "My Partner").forEach { assertTrue(FreeTime.labelSaysPartner(it), it) }
        listOf("แม่", "เวร", "เบบี้รักยิ้ม", "").forEach { assertTrue(!FreeTime.labelSaysPartner(it), it) }
    }

    @Test
    fun anEventSplitsTheDayAndLeaveIsNotFree() {
        val with = days(input(shifts + timed(ownCal, "หมอฟัน", "2027-01-09T11:00", "2027-01-09T12:00") + allDay(ownCal, "ไปนครปฐม", "2027-01-12", 2)))
        assertEquals("08:00-10:45, 12:15-24:00", with.on("2027-01-09").text())
        assertEquals("ไปนครปฐม", with.on("2027-01-12").away)
        assertEquals("", with.on("2027-01-13").text())
        val now = assertNotNull(FreeTime.now(with.filter { it.date >= d("2027-01-12") }, LocalDateTime.parse("2027-01-12T10:00")))
        assertEquals("ไปนครปฐม", FreeTime.headline(now))
    }

    @Test
    fun aGapUnderAnHourIsNotFree() {
        val e = listOf(timed(ownCal, "ก", "2027-01-09T07:00", "2027-01-09T14:00"), timed(ownCal, "ข", "2027-01-09T15:20", "2027-01-09T23:00"))
        assertEquals("", days(input(shifts + e)).on("2027-01-09").text())
    }

    @Test
    fun anEventMarkedFreeTodayTakesNoTime() {
        val e = timed(ownCal, "ดูไลฟ์", "2026-12-22T18:00", "2026-12-22T19:00")
        val mem = DayFill.Memory(day = "2026-12-22", freeEvents = setOf(DayFill.freeKey(e)))
        assertEquals("16:45-17:45, 19:15-24:00", days(input(shifts + e)).on("2026-12-22").text())
        assertEquals("16:45-24:00", days(input(shifts + e, memory = mem)).on("2026-12-22").text())
    }

    @Test
    fun todayLeavesOutWhatIsPast() {
        val today = days().on("2026-12-26").from(15 * 60)
        assertEquals("15:00-24:00", today.text())
        assertEquals(listOf(FreeTime.Kind.PAST, FreeTime.Kind.FREE), FreeTime.bar(today).map { it.kind })
        assertEquals("", today.from(24 * 60).text())
    }
}
