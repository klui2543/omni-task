package app.omnitask.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

class WatchTodoTest {
    private val today = LocalDate(2026, 12, 26)
    private val day = today.toEpochDays()
    private val until = LocalDate(2027, 1, 5)
    private var line = 0

    private fun task(title: String, due: Int? = null, planned: Int? = null, time: LocalTime? = null, status: Status = Status.TODO, raw: String = "- [ ] $title") =
        Task(raw, title, status, due = due?.let { LocalDate(2026, 12, it) }, scheduled = planned?.let { LocalDate(2026, 12, it) }, reminderTime = time, reminderOn = time?.let { ReminderOn.DUE }, filePath = "n.md", fileUri = "n", lineIndex = line++)

    private fun plan(tasks: List<Task>, written: List<WatchTodo.Written> = emptyList(), heard: Long = 0) =
        WatchDial.Plan(day, until.toEpochDays(), todos = WatchTodo.list(tasks, written, today, until), heard = heard)

    private fun rows(p: WatchDial.Plan, d: Int = day, ticks: List<WatchTodo.Tick> = emptyList()) = WatchTodo.rows(p, ticks, d).map { it.title to it.late }

    @Test fun todaysWithoutATimeAndTheOverdueOnTop() {
        val p = plan(
            listOf(
                task("วันนี้", 26), task("มีเวลา", 26, time = LocalTime(9, 0)), task("พรุ่งนี้", 27), task("เลย", 24), task("เลยมีเวลา", 25, time = LocalTime(9, 0)),
                task("ไม่มีวัน"), task("เสร็จ", 26, status = Status.DONE), task("ทำอยู่", 20, status = Status.IN_PROGRESS), task("ตั้งไว้", due = 30, planned = 25),
            ),
        )
        assertEquals(listOf("เลย" to 2, "ตั้งไว้" to 1, "เลยมีเวลา" to 1, "วันนี้" to 0), rows(p))
    }

    @Test fun eachLaterDayIsAsThePhoneWouldCountIt() {
        val tasks = listOf(task("ก", 26), task("ข", 27, time = LocalTime(9, 0)), task("ค", due = 30, planned = 27), task("ง", 28, status = Status.IN_PROGRESS))
        val p = plan(tasks)
        for (n in 0 until 10) {
            val d = LocalDate.fromEpochDays(day + n)
            val phone = DayPlan.leftToday(DayPlan.build(tasks, emptyList(), d), d).filter { it.time == null }.map { it.task.title to it.days }
            assertEquals(phone.sortedWith(compareBy({ -it.second }, { it.first })), rows(p, day + n), "$d")
        }
    }

    @Test fun aTickShowsUntilThePhoneHeardOfItAndMovesNothing() {
        val p = plan(listOf(task("ก", 26), task("ข", 26)))
        val first = WatchTodo.rows(p, emptyList(), day).first()
        val ticks = WatchTodo.ticked(p, emptyList(), first, true, day, now = 100)
        assertEquals(listOf(true, false), WatchTodo.rows(p, ticks, day).map { it.done })
        // Taken back within the same moment: later than the tick, and the only word on it.
        val back = WatchTodo.ticked(p, ticks, first, false, day, now = 50)
        assertEquals(listOf(101L to false), back.map { it.at to it.done })
        assertEquals(back, WatchTodo.parse(WatchTodo.render(back)))
        // The phone heard it but still has the task open: that is what the note says.
        assertEquals(listOf(false, false), WatchTodo.rows(p.copy(heard = 100), ticks, day).map { it.done })
        // The task went from the note meanwhile, but the owner's own tick still shows.
        assertEquals(listOf(true to "ก", false to "ข"), WatchTodo.rows(plan(listOf(task("ข", 26))), ticks, day).map { it.done to it.title })
    }

    /** A note in memory, written as the phone does. */
    private inner class Note(vararg titles: String) {
        val lines = titles.map { "- [ ] $it" }.toMutableList()
        var fails = false
        var writes = 0
        var kept = WatchTodo.Kept()
        fun tasks() = lines.mapIndexed { i, l -> Task(l, l.drop(6), if (l.startsWith("- [x]")) Status.DONE else Status.TODO, due = today, filePath = "n.md", fileUri = "n", lineIndex = i) }
        fun plan() = plan(tasks(), kept.written, kept.heard).copy(refused = kept.refused)
        fun hear(ticks: List<WatchTodo.Tick>) {
            WatchTodo.hear(
                kept, ticks, day, ::tasks,
                write = { t, tick ->
                    if (fails) null else {
                        writes++
                        val next = t.raw.replace("- [ ]", "- [x]")
                        lines[t.lineIndex] = next
                        WatchTodo.Written(tick.id, t.title, day, tick.late, "n", "n.md", t.lineIndex, listOf(t.raw), listOf(next))
                    }
                },
                takeBack = { w -> val i = lines.indexOf(w.after.single()); if (!fails && i >= 0) lines[i] = w.before.single(); !fails && i >= 0 },
                keep = { kept = WatchTodo.parseKept(it.render()) },
            )
        }
    }

    private fun row(n: Note, title: String, done: Boolean) = WatchTodo.rows(n.plan(), emptyList(), day).first { it.title == title && it.done == done }

    @Test fun aTickIsWrittenOnceAndCanBeTakenBack() {
        val n = Note("ก", "ข")
        val ticks = WatchTodo.ticked(n.plan(), emptyList(), row(n, "ก", false), true, day, 100)
        n.hear(ticks)
        n.hear(ticks)
        assertEquals(1, n.writes)
        assertEquals(listOf("- [x] ก", "- [ ] ข"), n.lines)
        assertEquals(listOf(true, false), WatchTodo.rows(n.plan(), ticks, day).map { it.done })
        n.hear(WatchTodo.ticked(n.plan(), emptyList(), row(n, "ก", true), false, day, 200))
        assertEquals(listOf("- [ ] ก", "- [ ] ข"), n.lines)
        assertEquals(emptyList(), n.kept.written)
    }

    @Test fun theSameLineTwiceIsTwoTasks() {
        val n = Note("ก", "ก")
        val first = WatchTodo.rows(n.plan(), emptyList(), day)
        assertNotEquals(first[0].id, first[1].id)
        n.hear(WatchTodo.ticked(n.plan(), emptyList(), first[0], true, day, 100))
        assertEquals(1, WatchTodo.rows(n.plan(), emptyList(), day).count { it.done })
        n.hear(WatchTodo.ticked(n.plan(), emptyList(), row(n, "ก", false), true, day, 200))
        assertTrue(n.lines.all { it == "- [x] ก" })
        assertEquals(2, WatchTodo.rows(n.plan(), emptyList(), day).count { it.done })
    }

    @Test fun whatCannotBeWrittenIsSaidAndCanBeTriedAgain() {
        val n = Note("ก")
        n.fails = true
        n.hear(WatchTodo.ticked(n.plan(), emptyList(), row(n, "ก", false), true, day, 100))
        val back = WatchTodo.rows(n.plan(), emptyList(), day).single()
        assertTrue(back.refused && !back.done)
        n.fails = false
        n.hear(WatchTodo.ticked(n.plan(), emptyList(), back, true, day, 200))
        assertEquals(listOf("- [x] ก"), n.lines)
        assertEquals(emptyList(), n.kept.refused)
    }

    @Test fun aLineChangedOnThePhoneIsNotTicked() {
        val n = Note("ก")
        val ticks = WatchTodo.ticked(n.plan(), emptyList(), row(n, "ก", false), true, day, 100)
        n.lines[0] = "- [ ] ก แก้แล้ว"
        n.hear(ticks)
        assertEquals(listOf("- [ ] ก แก้แล้ว"), n.lines)
        assertEquals(1, n.kept.refused.size)
    }

    @Test fun aTickNeverGoesToATwin() {
        val n = Note("ก", "ข", "ก")
        val ticks = WatchTodo.ticked(n.plan(), emptyList(), WatchTodo.rows(n.plan(), emptyList(), day).first { "@0." in it.id }, true, day, 100)
        // The same one, ticked on the phone before that.
        n.lines[0] = "- [x] ก"
        n.hear(ticks)
        assertEquals(listOf("- [x] ก", "- [ ] ข", "- [ ] ก"), n.lines)
        assertEquals(1, n.kept.refused.size)
    }

    @Test fun twinsThatMovedAreNotMixedUp() {
        val n = Note("ก", "ข", "ก")
        val ticks = WatchTodo.ticked(n.plan(), emptyList(), WatchTodo.rows(n.plan(), emptyList(), day).first { "@2." in it.id }, true, day, 100)
        n.lines.addAll(0, listOf("- [ ] ค", "- [ ] ง"))
        n.hear(ticks)
        // Where the second was is the first now.
        assertTrue(n.lines.all { it.startsWith("- [ ]") })
        assertEquals(1, n.kept.refused.size)
    }

    @Test fun aTwinMovedToWhereATickedOneWasCanStillBeTicked() {
        val n = Note("ก", "ข", "ก")
        n.hear(WatchTodo.ticked(n.plan(), emptyList(), WatchTodo.rows(n.plan(), emptyList(), day).first { "@2." in it.id }, true, day, 100))
        n.lines.addAll(0, listOf("- [ ] ค", "- [ ] ง"))
        val rows = WatchTodo.rows(n.plan(), emptyList(), day)
        assertEquals(rows.size, rows.distinctBy { it.id }.size)
        n.hear(WatchTodo.ticked(n.plan(), emptyList(), rows.first { it.title == "ก" && !it.done }, true, day, 200))
        assertEquals(2, n.lines.count { it == "- [x] ก" })
        assertEquals(emptyList(), n.kept.refused)
    }

    @Test fun twoTwinsTickedAwayFromThePhoneAreBothWritten() {
        val n = Note("ก", "ก")
        val p = n.plan()
        val ticks = WatchTodo.rows(p, emptyList(), day).fold(emptyList<WatchTodo.Tick>()) { all, r -> WatchTodo.ticked(p, all, r, true, day, 100) }
        n.hear(ticks)
        assertTrue(n.lines.all { it == "- [x] ก" })
    }

    @Test fun aTakeBackThatCannotBeIsSaidOnThatDayOnly() {
        val n = Note("ก")
        n.hear(WatchTodo.ticked(n.plan(), emptyList(), row(n, "ก", false), true, day, 100))
        val back = WatchTodo.ticked(n.plan(), emptyList(), row(n, "ก", true), false, day, 200)
        n.lines[0] = "- [x] ก แก้แล้ว"
        n.hear(back)
        assertEquals(1, n.kept.since(day).refused.size)
        assertEquals(emptyList(), n.kept.since(day + 1).refused)
    }

    @Test fun oneOpenedAgainOnThePhoneIsOpenOnTheWatch() {
        val n = Note("ก")
        n.hear(WatchTodo.ticked(n.plan(), emptyList(), row(n, "ก", false), true, day, 100))
        n.lines[0] = "- [ ] ก"
        assertEquals(listOf(false), WatchTodo.rows(n.plan(), emptyList(), day).map { it.done })
        n.hear(WatchTodo.ticked(n.plan(), emptyList(), row(n, "ก", false), true, day, 200))
        assertEquals(listOf("- [x] ก"), n.lines)
    }

    @Test fun notesThatCannotBeReadLeaveTheTickWaiting() {
        val n = Note("ก")
        val ticks = WatchTodo.ticked(n.plan(), emptyList(), row(n, "ก", false), true, day, 100)
        assertFailsWith<IllegalStateException> { WatchTodo.hear(n.kept, ticks, day, { error("no notes") }, { _, _ -> null }, { false }) { n.kept = it } }
        assertEquals(0L, n.kept.heard)
    }

    @Test fun anOlderPlanStillReads() {
        val old = WatchDial.parse("""{"from":1,"until":3}""")!!
        assertEquals(emptyList(), WatchTodo.rows(old, emptyList(), 1))
        val p = plan(listOf(task("ก", 26), task("ไกล", 30)))
        assertEquals(p, WatchDial.parse(p.render()))
        assertEquals(listOf("ก"), p.upTo(day + 2, 0).todos.map { it.title })
    }
}
