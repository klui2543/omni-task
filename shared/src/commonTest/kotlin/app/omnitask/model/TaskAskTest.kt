package app.omnitask.model

import app.omnitask.data.TaskLine
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The overdue widget's row opens its own task, also when the note changed since the widget was drawn. */
class TaskAskTest {
    private fun at(line: Int, raw: String, note: String = "a") = TaskLine.parse(raw)!!.copy(fileUri = note, lineIndex = line)

    private val car = "- [ ] ต่อประกันรถ 📅 2026-12-19"
    private val air = "- [ ] โทรนัดช่างแอร์ 📅 2026-12-18"
    private val ask = at(4, car).let { TaskAsk(it.key, it.raw) }

    @Test
    fun opensTheTaskInItsPlace() = assertEquals("a#4", ask.find(listOf(at(3, air), at(4, car)))?.key)

    @Test
    fun followsTheLineWhenOthersWereAddedAboveIt() = assertEquals("a#5", ask.find(listOf(at(4, air), at(5, car)))?.key)

    @Test
    fun equalLinesOpenTheOneInItsPlaceThenTheOneInItsNote() {
        assertEquals("a#4", ask.find(listOf(at(1, car), at(4, car)))?.key)
        assertEquals("a#7", ask.find(listOf(at(4, car, "b"), at(7, car)))?.key)
    }

    @Test
    fun aLineWhoseDateChangedIsFoundByItsTitle() =
        assertEquals("a#4", ask.find(listOf(at(4, "- [ ] ต่อประกันรถ 📅 2026-12-25")))?.key)

    @Test
    fun neverTheOtherTaskThatTookItsLine() = assertNull(ask.find(listOf(at(4, air))))
}
