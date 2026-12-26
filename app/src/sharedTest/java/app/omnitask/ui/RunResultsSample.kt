package app.omnitask.ui

import app.omnitask.data.RunResults
import app.omnitask.model.RunLog
import app.omnitask.model.RunStats
import app.omnitask.time.*
import kotlinx.datetime.LocalDate

/** The runs of the mock the owner picked: 16 easy runs over six weeks to 23 December 2026, getting faster. */
object RunResultsSample {
    val today = LocalDate(2026, 12, 23)
    private val first = LocalDate(2026, 11, 15)

    private class R(val day: Long, val km: Double, val pace: Int, val hr: Int, val slept: Double, val weight: Double)

    private val better = listOf(
        R(1, 5.0, 470, 131, 7.3, 75.6), R(4, 4.0, 478, 133, 5.4, 75.6), R(6, 6.0, 476, 130, 6.5, 75.5), R(8, 5.0, 468, 130, 7.5, 75.5),
        R(11, 5.0, 480, 133, 5.3, 75.4), R(13, 7.0, 474, 129, 7.1, 75.3), R(15, 5.0, 472, 130, 6.4, 75.2), R(18, 5.0, 463, 131, 7.6, 75.1),
        R(20, 8.0, 482, 130, 5.7, 75.0), R(22, 5.0, 466, 129, 7.2, 75.0), R(25, 6.0, 468, 131, 6.6, 74.9), R(27, 9.0, 466, 130, 7.0, 74.8),
        R(29, 6.0, 470, 132, 5.6, 74.7), R(32, 6.0, 458, 130, 7.4, 74.6), R(34, 10.0, 462, 129, 6.8, 74.5), R(36, 8.0, 455, 130, 7.5, 74.4),
    )

    private fun data(from: List<R>) = RunStats.Data(
        from.map { r -> RunLog.Run(first.plusDays(r.day).atTime(5, 30), (r.km * r.pace).toInt(), r.km, r.hr, (r.slept * 60).toInt()) },
        from.map { r -> RunLog.Day(first.plusDays(r.day), (r.slept * 60).toInt(), null, r.weight, 16 + (r.weight - 74.5) * 0.4) },
    )

    private val plan = mapOf(LocalDate(2026, 11, 29) to 18.0, LocalDate(2026, 12, 6) to 20.0, LocalDate(2026, 12, 13) to 22.0, LocalDate(2026, 12, 20) to 18.0)

    fun read() = RunResults.Read.Ok(data(better), plan)

    /** The last two weeks slow and short of sleep. */
    fun worse() = RunResults.Read.Ok(data(better.map { if (it.day < 25) it else R(it.day, 4.0, it.pace + 35, 133, 5.4, 75.4) }), plan)

    /** The first week of use. */
    fun new() = RunResults.Read.Ok(data(better.takeLast(3)), emptyMap())

    fun empty() = RunResults.Read.Ok(RunStats.Data(emptyList(), emptyList(), setOf("2026-12")), emptyMap(), "อ่านโน้ตของเดือน 2026-12 ไม่ได้ ผลจึงยังไม่ครบ")
}
