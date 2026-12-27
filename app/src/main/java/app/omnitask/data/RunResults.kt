package app.omnitask.data

import android.content.Context
import android.net.Uri
import android.util.Log
import app.omnitask.model.RunLog
import app.omnitask.model.RunPlan
import app.omnitask.model.RunStats
import app.omnitask.model.tr
import app.omnitask.notify.Scheduler
import app.omnitask.time.*
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime

/**
 * Reads what the running results are made from ([RunStats]): the notes [RunLogSync] writes, all of them, the owner's
 * weekly kilometres ([RunPlan]) and the shifts of the last weeks from the calendar. It only reads.
 */
object RunResults {
    private const val TAG = "RunResults"

    sealed interface Read {
        /** The switch is off: nothing is read. */
        data object Off : Read
        /** [plan]: the kilometres to reach by the Sunday a week starts on, without the weeks that have none. [problem]: what could not be read, said on the screen. */
        data class Ok(val data: RunStats.Data, val plan: Map<LocalDate, Double>, val problem: String? = null) : Read
    }

    /** Reads the vault and the calendars: not on the main thread. */
    fun load(context: Context, now: LocalDateTime): Read = when (val read = notes(context)) {
        Read.Off -> read
        // Nothing to hold against the plan.
        is Read.Ok -> if (read.data.lost || !hasVault(context)) read else read.copy(plan = plan(context, now))
    }

    private fun hasVault(context: Context) = Scheduler.prefs(context).getString("vault", null) != null

    /** What the run notes hold, those of [since]'s month and later or all of them, without the plan. */
    internal fun notes(context: Context, since: LocalDate? = null): Read {
        RunLogSync.load(context)
        if (!RunLogSync.on) return Read.Off
        // Without a vault the switch's own status says so.
        val vault = Scheduler.prefs(context).getString("vault", null)?.let(Uri::parse) ?: return Read.Ok(RunStats.Data(emptyList(), emptyList()), emptyMap())
        val repo = VaultRepository(context)
        val runs = ArrayList<RunLog.Run>()
        val days = ArrayList<RunLog.Day>()
        val unread = ArrayList<String>()
        val lost = RunStats.Data(emptyList(), emptyList(), lost = true)
        val names = runCatching { repo.namesIn(vault, RunLog.DIR) }.getOrElse {
            Log.w(TAG, "the run folder was not listed", it)
            return Read.Ok(lost, emptyMap(), tr("อ่านโฟลเดอร์ ${RunLog.DIR} ไม่ได้", "${RunLog.DIR} could not be read"))
        }
        // The folder's listing comes back empty when it is gone or not reachable; once the watch's data was written there, that is no "no runs".
        if (names.isEmpty() && RunLogSync.doneAt(context) != null) return Read.Ok(lost, emptyMap(), tr("ไม่พบโฟลเดอร์ ${RunLog.DIR} หรืออ่านไม่ได้", "${RunLog.DIR} is missing or could not be read"))
        for (month in names.mapNotNull(RunLog::monthOf).distinct().sorted().filter { since == null || it >= since.toString().take(7) }) {
            val read = runCatching { repo.readPath(vault, RunLog.path(month))?.let { RunLog.read(it, month) } }
                .onFailure { Log.w(TAG, "$month was not read", it) }.getOrNull()
            if (read == null) unread += month else { runs += read.runs; days += read.days }
        }
        val problem = if (unread.isEmpty()) null else unread.joinToString(", ").let { tr("อ่านโน้ตของเดือน $it ไม่ได้ ผลจึงยังไม่ครบ", "The notes of $it could not be read, so the results are not whole") }
        return Read.Ok(RunStats.Data(runs, days, unread.toSet()), emptyMap(), problem)
    }

    /** A plan or a calendar that cannot be read shows no target, rather than a wrong one. */
    private fun plan(context: Context, now: LocalDateTime): Map<LocalDate, Double> {
        val today = now.date
        val table = runCatching { Scheduler.readVaultFile(context, RunPlan.PATH) }.onFailure { Log.w(TAG, "the plan was not read", it) }.getOrNull()
            ?.let { RunPlan.parse(it, today) }.orEmpty()
        if (table.isEmpty()) return table
        val weeks = RunStats.weeks(today)
        val shifts = Scheduler.readPunch(context, now, 8L, weeks.first().minusDays(1), strict = true)
        val profile = if (shifts.read) FreeTimeSource.profile(context, shifts.profile) else shifts.profile
        return weeks.mapNotNull { w ->
            val nights = if (shifts.read) RunPlan.nights(shifts.events, profile, shifts.facts, w) else null
            RunPlan.km(w, table, nights)?.let { w to it }
        }.toMap()
    }
}
