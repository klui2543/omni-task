package app.omnitask.data

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsCadenceRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import app.omnitask.model.RunLog
import app.omnitask.model.SleepSession
import app.omnitask.widget.FreeTimeWidget
import kotlinx.datetime.LocalDateTime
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
import java.time.ZoneOffset
import kotlin.math.roundToInt
import kotlin.reflect.KClass

/**
 * "บันทึกการวิ่งจากนาฬิกา" (owner's pick, 2026-12-22: set up once, then never touched): reads the watch's runs, sleep,
 * resting heart rate, weight and body fat from Health Connect and writes them into the month's run note ([RunLog]). Runs on the alarms that
 * wake the app every few hours and when the app opens. Off at first; this is the switch's one reader.
 */
object RunLogSync {
    private const val PREFS = "omni-run"
    private const val ON = "on"
    /** When the last whole read was written, epoch millis. */
    private const val DONE = "done"
    private const val TRIED = "tried"
    private const val SLEEPS = "sleeps"
    /** Sleeps kept on the phone for the free time view, which only asks about the last few mornings. */
    private const val KEPT_DAYS = 4L
    /** At most this often with the app closed, and on opening it. */
    private const val EVERY_MS = 3 * 3_600_000L - 10 * 60_000L
    private const val OPEN_MS = 30 * 60_000L
    /** Health Connect gives an app the 30 days before it was allowed; one less, so the edge never throws. */
    private const val MOST_DAYS = 29L
    /** With the app closed there are only seconds to read in; opening the app reads all of [MOST_DAYS], for what the watch sent late. */
    private const val CLOSED_DAYS = 7L

    enum class Status { OFF, READING, NO_APP, UPDATE, NO_VAULT, NO_PERMISSION, OK, FAILED }

    /** Without the runs there is nothing to log; the rest only leaves its column empty. */
    private val NEEDED = HealthPermission.getReadPermission(ExerciseSessionRecord::class)
    private val READS = setOf(NEEDED) + listOf(
        DistanceRecord::class, HeartRateRecord::class, RestingHeartRateRecord::class, StepsCadenceRecord::class, SleepSessionRecord::class,
        WeightRecord::class, BodyFatRecord::class,
    ).map { HealthPermission.getReadPermission(it) }

    private fun named(type: KClass<out Record>) = when (type) {
        DistanceRecord::class -> tr("ระยะ", "distance")
        HeartRateRecord::class -> tr("ชีพจร", "heart rate")
        RestingHeartRateRecord::class -> tr("ชีพจรขณะพัก", "resting heart rate")
        StepsCadenceRecord::class -> tr("จังหวะก้าว", "cadence")
        WeightRecord::class -> tr("น้ำหนัก", "weight")
        BodyFatRecord::class -> tr("ไขมัน", "body fat")
        else -> tr("การนอน", "sleep")
    }
    private val AWAKE = setOf(SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED)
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
    /** What the owner did not allow, by the same words: not looked for, so not "missing". */
    var denied by mutableStateOf<List<String>>(emptyList())
        private set
    /** Whether this phone lets the app read while closed, and was allowed to. */
    var background by mutableStateOf(true)
        private set
    /** Goes up each time a read ended, written or not, so an open screen reads the notes again. */
    var ended by mutableIntStateOf(0)
        private set
    private val turn = Mutex()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context) {
        on = prefs(context).getBoolean(ON, false)
        if (!on) status = Status.OFF else if (status == Status.OFF) status = Status.READING
    }

    fun setOn(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(ON, value).remove(TRIED).remove(DONE).remove(SLEEPS).apply()
        sleepsKept++
        failure = null
        runs = null
        load(context)
    }

    /** The watch's sleeps as last read, for the free time view; none while the switch is off or nothing was read. */
    fun sleeps(context: Context): List<SleepSession> = watchSleeps(context).map { SleepSession(it.start, it.end) }

    /** The same with the minutes awake in them; none in a line kept before those were. */
    fun watchSleeps(context: Context): List<WatchSleep> {
        val p = prefs(context)
        if (!p.getBoolean(ON, false)) return emptyList()
        return p.getString(SLEEPS, null).orEmpty().lines().mapNotNull { line ->
            runCatching { line.split(' ').let { WatchSleep(LocalDateTime.parse(it[0]), LocalDateTime.parse(it[1]), it.getOrNull(2)?.toInt() ?: 0) } }.getOrNull()
        }
    }

    /** Goes up each time what is kept changes, so an open screen reads it again. */
    var sleepsKept by mutableIntStateOf(0)
        private set

    /** True when what is kept has changed. */
    private fun keep(context: Context, sleeps: List<WatchSleep>): Boolean {
        val since = LocalDate.now().minusDays(KEPT_DAYS)
        val text = sleeps.filter { it.end.date >= since }.sortedBy { it.start }.joinToString("\n") { "${it.start} ${it.end} ${it.awake}" }
        if (text == prefs(context).getString(SLEEPS, "")) return false
        prefs(context).edit().putString(SLEEPS, text).apply()
        sleepsKept++
        return true
    }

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
            // Turned off while this waited its turn.
            if (!on) return
            val now = System.currentTimeMillis()
            if (!force && now - prefs(context).getLong(TRIED, 0L) in 0 until (if (background) EVERY_MS else OPEN_MS)) {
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
                // Too slow for the seconds a closed app gets: not again on every wake.
                if (background) prefs(context).edit().putLong(TRIED, now).apply()
                throw e
            } catch (e: Exception) {
                // Said in Settings; tried again on the next wake.
                Log.w("RunLogSync", "run note not written", e)
                status = Status.FAILED
                failure = e.message ?: e.javaClass.simpleName
            }
            ended++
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
        val from = LocalDate.now().minusDays(if (closed) CLOSED_DAYS else MOST_DAYS)
        val start = java.time.LocalDate.of(from.year, from.monthNumber, from.dayOfMonth).atStartOfDay(zone).toInstant()
        val range = TimeRangeFilter.between(start, end)
        fun may(type: KClass<out Record>) = HealthPermission.getReadPermission(type) in granted
        // The clock where it began, for its end too, so a trip abroad does not move a run to another row.
        fun local(at: Instant, offset: ZoneOffset?) = java.time.LocalDateTime.ofInstant(at, offset ?: zone).toKotlinLocalDateTime()

        val sessions = if (!may(SleepSessionRecord::class)) emptyList() else
            all(client, SleepSessionRecord::class, range).map { s ->
                val awake = s.stages.filter { it.stage in AWAKE }
                    .sumOf { Duration.between(it.startTime, it.endTime).seconds } / 60
                WatchSleep(local(s.startTime, s.startZoneOffset), local(s.endTime, s.startZoneOffset), awake.toInt())
            }
        if (keep(context, sessions)) FreeTimeWidget.refresh(context)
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
                    local(s.startTime, s.startZoneOffset), local(s.endTime, s.startZoneOffset),
                    (sum[ExerciseSessionRecord.EXERCISE_DURATION_TOTAL] ?: Duration.between(s.startTime, s.endTime)).seconds.toInt(),
                    if (may(DistanceRecord::class)) sum[DistanceRecord.DISTANCE_TOTAL]?.inMeters else null,
                    if (may(HeartRateRecord::class)) sum[HeartRateRecord.BPM_AVG]?.toInt() else null,
                    if (may(HeartRateRecord::class)) sum[HeartRateRecord.BPM_MAX]?.toInt() else null,
                    if (may(StepsCadenceRecord::class)) sum[StepsCadenceRecord.RATE_AVG]?.roundToInt() else null,
                    // The day before it must have been read whole, and the night into that day.
                    if (local(s.startTime, s.startZoneOffset).date >= from.plusDays(2)) RunLog.sleepBefore(sessions, local(s.startTime, s.startZoneOffset)) else null,
                )
            }
        // The first day may have lost the sleep that began before the read: its sum would be short.
        val sleep = RunLog.sleepByDay(sessions).filterKeys { it > from }
        val resting = if (!may(RestingHeartRateRecord::class)) emptyMap() else
            all(client, RestingHeartRateRecord::class, range).sortedBy { it.time }.associate { local(it.time, it.zoneOffset).date to it.beatsPerMinute.toInt() }

        // Several weighings of a day are one, their average, as the owner keeps them by hand (2026-11-28).
        val weight = if (!may(WeightRecord::class)) emptyMap() else
            all(client, WeightRecord::class, range).groupBy({ local(it.time, it.zoneOffset).date }, { it.weight.inKilograms }).mapValues { it.value.average() }
        val fat = if (!may(BodyFatRecord::class)) emptyMap() else
            all(client, BodyFatRecord::class, range).groupBy({ local(it.time, it.zoneOffset).date }, { it.percentage.value }).mapValues { it.value.average() }

        val months = (found.map { it.start.date } + sleep.keys + resting.keys + weight.keys + fat.keys).map { RunLog.month(it) }.distinct().sorted()
        // A month whose note cannot be written is said at the end, after the others are in.
        var broken: String? = null
        for (month in months) {
            if (!on) return Status.OFF
            val path = RunLog.path(month)
            try {
                repo.editPath(vault, path) { text ->
                    // An unreadable note comes back as empty or not there, and a folder that cannot be listed as empty.
                    // Writing a new note then would lose the owner's words.
                    val names = if (text == null) repo.namesIn(vault, RunLog.DIR) else emptyList()
                    val made = when {
                        text == null && names.isEmpty() -> { broken = tr("ไม่พบโฟลเดอร์ ${RunLog.DIR} หรืออ่านไม่ได้", "${RunLog.DIR} is missing or unreadable"); null }
                        text?.isBlank() ?: (path.substringAfterLast('/') in names) -> {
                            broken = tr("โน้ต $path ว่างหรืออ่านไม่ได้ ถ้าว่างจริงให้ลบโน้ตนั้น แล้ว Omni จะสร้างใหม่", "$path is empty or unreadable: if it is empty, delete it and Omni makes a new one")
                            null
                        }
                        else -> RunLog.merge(text, month, found, sleep, resting, weight, fat) ?: run {
                            broken = tr("เครื่องหมายของ Omni ในโน้ต $path ไม่ครบ ลบส่วนที่เหลือของ Omni ในโน้ตนั้น แล้ว Omni จะเขียนใหม่ (ย้อนหลังได้ไม่เกิน 29 วัน)", "Omni's markers in $path are broken: remove what is left of Omni's part and Omni writes it again (29 days back at most)")
                            null
                        }
                    }
                    made
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("RunLogSync", "month not written", e)
                broken = "$path: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        broken?.let { throw java.io.IOException(it) }
        val kept = RunLog.distinct(found)
        days = java.time.temporal.ChronoUnit.DAYS.between(start, end).toInt()
        runs = kept.size
        val asked = listOf(DistanceRecord::class, HeartRateRecord::class, StepsCadenceRecord::class, SleepSessionRecord::class, RestingHeartRateRecord::class, WeightRecord::class, BodyFatRecord::class)
        denied = asked.filterNot { may(it) }.map { named(it) }
        missing = asked.filter { type ->
            may(type) && when (type) {
                DistanceRecord::class -> kept.isNotEmpty() && kept.all { it.meters == null }
                HeartRateRecord::class -> kept.isNotEmpty() && kept.all { it.avgHr == null }
                StepsCadenceRecord::class -> kept.isNotEmpty() && kept.all { it.cadence == null }
                SleepSessionRecord::class -> sleep.isEmpty()
                WeightRecord::class -> weight.isEmpty()
                BodyFatRecord::class -> fat.isEmpty()
                else -> resting.isEmpty()
            }
        }.map { named(it) }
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
