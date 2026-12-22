package app.omnitask.data

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsCadenceRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import app.omnitask.model.RunLog
import app.omnitask.model.WatchRun
import app.omnitask.model.WatchSleep
import app.omnitask.model.tr
import app.omnitask.notify.Scheduler
import app.omnitask.time.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.toKotlinLocalDate
import kotlinx.datetime.toKotlinLocalDateTime
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlin.reflect.KClass

/**
 * "บันทึกการวิ่งจากนาฬิกา" (owner's pick, 2026-12-22: set up once, then never touched): reads the watch's runs, sleep and
 * resting heart rate from Health Connect and writes them into the month's run note ([RunLog]). Runs on the alarms that
 * wake the app every few hours and when the app opens. Off at first; this is the switch's one reader.
 */
object RunLogSync {
    private const val PREFS = "omni-run"
    private const val ON = "on"
    /** When the last whole read was written, epoch millis. */
    private const val DONE = "done"
    private const val TRIED = "tried"
    private const val EVERY_MS = 3 * 3_600_000L - 10 * 60_000L
    /** Health Connect gives an app the 30 days before it was allowed; one less, so the edge never throws. */
    private const val MOST_DAYS = 29L
    /** Read again this far back each time: a watch that was off its phone sends late. */
    private const val AGAIN_DAYS = 3L

    enum class Status { OFF, READING, NO_APP, UPDATE, NO_VAULT, NO_PERMISSION, OK, FAILED }

    /** Without the runs there is nothing to log; the rest only leaves its column empty. */
    private val NEEDED = HealthPermission.getReadPermission(ExerciseSessionRecord::class)
    private val READS = setOf(NEEDED) + listOf(
        DistanceRecord::class, HeartRateRecord::class, RestingHeartRateRecord::class, StepsCadenceRecord::class, SleepSessionRecord::class,
    ).map { HealthPermission.getReadPermission(it) }
    private const val BACKGROUND = HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND

    var on by mutableStateOf(false)
        private set
    var status by mutableStateOf(Status.OFF)
        private set
    var failure by mutableStateOf<String?>(null)
        private set
    /** Runs found in the last read, and how many days it went back. */
    var runs by mutableStateOf<Int?>(null)
        private set
    var days = 0
        private set
    /** What the last read looked for and did not find, by the words of the note's columns. */
    var missing by mutableStateOf<List<String>>(emptyList())
        private set
    /** Whether this phone lets the app read while closed, and was allowed to. */
    var background by mutableStateOf(true)
        private set
    private val turn = Mutex()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context) {
        on = prefs(context).getBoolean(ON, false)
        if (!on) status = Status.OFF else if (status == Status.OFF) status = Status.READING
    }

    fun setOn(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(ON, value).remove(TRIED).remove(DONE).apply()
        failure = null
        runs = null
        load(context)
    }

    /** After permissions change: the next read goes back as far as it can, for what was not allowed before. */
    fun readWhole(context: Context) = prefs(context).edit().remove(DONE).remove(TRIED).apply()

    fun doneAt(context: Context): Long? = prefs(context).getLong(DONE, 0L).takeIf { it > 0 }

    /** What to ask for: the background read too, where the phone has it. */
    fun permissions(context: Context): Set<String> = if (hasBackground(HealthConnectClient.getOrCreate(context))) READS + BACKGROUND else READS

    private fun hasBackground(client: HealthConnectClient) =
        client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) == HealthConnectFeatures.FEATURE_STATUS_AVAILABLE

    /** Reads and writes, at most every three hours unless [force]. [background]: called with the app closed. */
    suspend fun sync(context: Context, force: Boolean = false, background: Boolean = false) {
        load(context)
        if (!on) return
        turn.withLock {
            val now = System.currentTimeMillis()
            if (!force && now - prefs(context).getLong(TRIED, 0L) in 0 until EVERY_MS) {
                if (status == Status.READING) status = Status.OK
                return
            }
            try {
                val said = withContext(Dispatchers.IO) { read(context, background) }
                // Not allowed in the background: the next opening of the app must still try at once.
                if (said == null) return
                status = said
                failure = null
                if (said == Status.OK) prefs(context).edit().putLong(TRIED, now).putLong(DONE, now).apply()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Said in Settings; tried again on the next wake.
                Log.w("RunLogSync", "run note not written", e)
                status = Status.FAILED
                failure = e.message ?: e.javaClass.simpleName
            }
        }
    }

    private suspend fun read(context: Context, closed: Boolean): Status? {
        when (HealthConnectClient.getSdkStatus(context)) {
            HealthConnectClient.SDK_AVAILABLE -> Unit
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> return Status.UPDATE
            else -> return Status.NO_APP
        }
        val vault = Scheduler.prefs(context).getString("vault", null)?.let(Uri::parse) ?: return Status.NO_VAULT
        val client = HealthConnectClient.getOrCreate(context)
        val granted = client.permissionController.getGrantedPermissions()
        background = hasBackground(client) && BACKGROUND in granted
        if (closed && !background) return null
        if (NEEDED !in granted) return Status.NO_PERMISSION

        val repo = VaultRepository(context)
        val zone = ZoneId.systemDefault()
        val end = Instant.now()
        val today = LocalDate.now()
        val done = doneAt(context)?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toKotlinLocalDate() }
        // A note that is not there (new month, deleted, or a write cut short) is filled from all the phone still has.
        val whole = done == null || repo.readPath(vault, RunLog.path(RunLog.month(today))).isNullOrBlank()
        val oldest = today.minusDays(MOST_DAYS)
        val from = if (whole) oldest else maxOf(oldest, done!!.minusDays(AGAIN_DAYS))
        val start = java.time.LocalDate.of(from.year, from.monthNumber, from.dayOfMonth).atStartOfDay(zone).toInstant()
        val range = TimeRangeFilter.between(start, end)
        fun may(type: KClass<out Record>) = HealthPermission.getReadPermission(type) in granted
        fun local(at: Instant) = java.time.LocalDateTime.ofInstant(at, zone).toKotlinLocalDateTime()

        val found = all(client, ExerciseSessionRecord::class, range)
            .filter { it.exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_RUNNING || it.exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL }
            .map { s ->
                val metrics = buildSet {
                    add(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL)
                    if (may(DistanceRecord::class)) add(DistanceRecord.DISTANCE_TOTAL)
                    if (may(HeartRateRecord::class)) { add(HeartRateRecord.BPM_AVG); add(HeartRateRecord.BPM_MAX) }
                    if (may(StepsCadenceRecord::class)) add(StepsCadenceRecord.RATE_AVG)
                }
                // Only what the app that recorded the run wrote: another app's distance over the same time would add up.
                val sum = client.aggregate(AggregateRequest(metrics, TimeRangeFilter.between(s.startTime, s.endTime), setOf(s.metadata.dataOrigin)))
                WatchRun(
                    local(s.startTime), local(s.endTime),
                    (sum[ExerciseSessionRecord.EXERCISE_DURATION_TOTAL] ?: Duration.between(s.startTime, s.endTime)).seconds.toInt(),
                    if (may(DistanceRecord::class)) sum[DistanceRecord.DISTANCE_TOTAL]?.inMeters else null,
                    if (may(HeartRateRecord::class)) sum[HeartRateRecord.BPM_AVG]?.toInt() else null,
                    if (may(HeartRateRecord::class)) sum[HeartRateRecord.BPM_MAX]?.toInt() else null,
                    if (may(StepsCadenceRecord::class)) sum[StepsCadenceRecord.RATE_AVG]?.roundToInt() else null,
                )
            }
        // The first day may have lost the sleep that began before the read: its sum would be short.
        val sleep = if (!may(SleepSessionRecord::class)) emptyMap() else RunLog.sleepByDay(
            all(client, SleepSessionRecord::class, range).map { s ->
                val awake = s.stages.filter { it.stage == SleepSessionRecord.STAGE_TYPE_AWAKE || it.stage == SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED }
                    .sumOf { Duration.between(it.startTime, it.endTime).seconds } / 60
                WatchSleep(local(s.startTime), local(s.endTime), awake.toInt())
            },
        ).filterKeys { it > from }
        val resting = if (!may(RestingHeartRateRecord::class)) emptyMap() else
            all(client, RestingHeartRateRecord::class, range).sortedBy { it.time }.associate { local(it.time).date to it.beatsPerMinute.toInt() }

        val months = (found.map { it.start.date } + sleep.keys + resting.keys).map { RunLog.month(it) }.distinct().sorted()
        for (month in months) {
            repo.editPath(vault, RunLog.path(month)) { text ->
                RunLog.merge(text, month, found, sleep, resting)
                    ?: throw java.io.IOException(tr("เครื่องหมายของ Omni ในโน้ต ${RunLog.path(month)} หายไป ลบส่วนที่เหลือของ Omni ในโน้ตนั้นแล้วลองใหม่", "Omni's markers in ${RunLog.path(month)} are broken: remove what is left of Omni's part and try again"))
            }
        }
        val kept = RunLog.distinct(found)
        days = java.time.temporal.ChronoUnit.DAYS.between(start, end).toInt()
        runs = kept.size
        missing = buildList {
            if (kept.isNotEmpty()) {
                if (kept.all { it.meters == null }) add(tr("ระยะ", "distance"))
                if (kept.all { it.avgHr == null }) add(tr("ชีพจร", "heart rate"))
                if (kept.all { it.cadence == null }) add(tr("จังหวะก้าว", "cadence"))
            }
            if (sleep.isEmpty()) add(tr("การนอน", "sleep"))
            if (resting.isEmpty()) add(tr("ชีพจรขณะพัก", "resting heart rate"))
        }
        return Status.OK
    }

    private suspend fun <T : Record> all(client: HealthConnectClient, type: KClass<T>, range: TimeRangeFilter): List<T> {
        val out = ArrayList<T>()
        var page: String? = null
        do {
            val r = client.readRecords(ReadRecordsRequest(type, range, pageToken = page))
            out += r.records
            page = r.pageToken
        } while (!page.isNullOrEmpty())
        return out
    }
}
