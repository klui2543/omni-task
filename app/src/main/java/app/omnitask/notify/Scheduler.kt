package app.omnitask.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Build
import android.util.Log
import app.omnitask.MainActivity
import app.omnitask.data.CalendarReader
import app.omnitask.data.VaultRepository
import app.omnitask.model.Bookmarks
import app.omnitask.model.CustomKind
import app.omnitask.model.NagPlan
import app.omnitask.model.OmniList
import app.omnitask.model.Profile
import app.omnitask.model.ProjectNames
import app.omnitask.model.Projects
import app.omnitask.model.PunchClock
import app.omnitask.model.RealDay
import app.omnitask.model.Task
import app.omnitask.ui.CalendarStyles
import app.omnitask.ui.realDayFacts
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import java.time.ZoneId
import app.omnitask.time.*

/** Sets and cancels the alarms [AlarmPlan] asks for, and stores the notification settings. */
object Scheduler {

    private const val PREFS = "omnitask"
    const val KEY_CUSTOM_KINDS = "customKinds"
    const val KEY_PROJECT_TAGS = "projectTags"
    private const val KEY_VAULT = "vault"
    private const val KEY_ALARM_IDS = "alarmIds"
    private const val KEY_SETTINGS = "notify."
    private const val TAG = "Scheduler"

    const val EXTRA_KIND = "kind"
    const val EXTRA_ID = "id"
    const val EXTRA_TITLE = "title"
    const val EXTRA_TEXT = "text"
    const val EXTRA_RAW = "raw"
    const val EXTRA_FILE = "file"
    /** When the alarm was set to come (epoch millis), for [PunchLog] to tell how late it came. */
    const val EXTRA_AT = "at"

    fun prefs(context: Context): SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The owner's own kinds of task, as the app's screens keep them. */
    fun customKinds(context: Context): List<CustomKind> = CustomKind.parse(prefs(context).getStringSet(KEY_CUSTOM_KINDS, emptySet()).orEmpty())

    fun loadSettings(context: Context): NotifySettings {
        val p = prefs(context)
        val d = NotifySettings()
        return NotifySettings(
            taskReminders = p.getBoolean(KEY_SETTINGS + "task", d.taskReminders),
            digestTimes = p.getString(KEY_SETTINGS + "digestTimes", null)
                ?.split(',')?.filter { it.isNotBlank() }?.mapNotNull { runCatching { LocalTime.parse(it) }.getOrNull() }
                ?: d.digestTimes,
            digestDueToday = p.getBoolean(KEY_SETTINGS + "dueToday", d.digestDueToday),
            digestOverdue = p.getBoolean(KEY_SETTINGS + "overdue", d.digestOverdue),
            digestWaiting = p.getBoolean(KEY_SETTINGS + "waiting", d.digestWaiting),
            weeklyReview = p.getBoolean(KEY_SETTINGS + "weekly", d.weeklyReview),
            calendarEvents = p.getBoolean(KEY_SETTINGS + "calendar", d.calendarEvents),
            calendarLeads = loadLeads(p, d.calendarLeads),
            // Kept apart from these preferences, which go to the vault ([PunchStore]).
            punchOn = PunchStore.isOn(context),
            punchLeadMinutes = PunchStore.leadMinutes(context),
            punchOutDelayMinutes = PunchStore.outDelayMinutes(context),
        ).let { NagStore.with(context, PunchStore.withNight(context, it)) }
    }

    /** The leads picked, as "30,1440"; before several could be picked there was one number under "lead", kept as it was. */
    private fun loadLeads(p: SharedPreferences, default: List<Int>): List<Int> {
        p.getString(KEY_SETTINGS + "leads", null)?.let { s -> return s.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it > 0 }.distinct().sorted() }
        if (p.contains(KEY_SETTINGS + "lead")) return listOf(p.getInt(KEY_SETTINGS + "lead", default.firstOrNull() ?: 10))
        return default
    }

    fun saveSettings(context: Context, s: NotifySettings) {
        prefs(context).edit()
            .putBoolean(KEY_SETTINGS + "task", s.taskReminders)
            .putString(KEY_SETTINGS + "digestTimes", s.digestTimes.sorted().joinToString(","))
            .putBoolean(KEY_SETTINGS + "dueToday", s.digestDueToday)
            .putBoolean(KEY_SETTINGS + "overdue", s.digestOverdue)
            .putBoolean(KEY_SETTINGS + "waiting", s.digestWaiting)
            .putBoolean(KEY_SETTINGS + "weekly", s.weeklyReview)
            .putBoolean(KEY_SETTINGS + "calendar", s.calendarEvents)
            .putString(KEY_SETTINGS + "leads", s.calendarLeads.distinct().sorted().joinToString(","))
            .remove(KEY_SETTINGS + "lead")
            .apply()
        PunchStore.saveNight(context, s)
        NagStore.save(context, s)
        PunchStore.saveSwitch(context, s.punchOn, s.punchLeadMinutes, s.punchOutDelayMinutes)
    }

    /**
     * How old a read of Drive may be for widgets and reminders, which load several times in a row (a tick from the
     * widget loads, writes, loads again and redraws). Edits always read Drive fresh; opening the app always asks.
     */
    const val BACKGROUND_FRESH_MS = 2 * 60_000L

    /** Reads the vault the app was pointed at; empty when no vault is set or it cannot be read. */
    fun loadVaultTasks(context: Context): List<Task> = runCatching { vaultTasks(context) {} }.getOrDefault(emptyList())

    /**
     * The same, but fails when the vault cannot be read, for the watch, which then keeps what it has. Not for the reminders:
     * with the phone's own folder not answering, the tasks from Drive must still ring.
     */
    fun readVaultTasks(context: Context): List<Task> = vaultTasks(context) { all ->
        // Not one note of the phone's own (the Omni folder may come from Drive): the folder did not answer, rather than being empty.
        val drive = app.omnitask.data.DriveLink.isOn(context)
        check(all.notePaths.any { !drive || !it.startsWith(app.omnitask.data.VaultText.OMNI_DIR + "/") }) { "no notes in the vault" }
    }

    /** Tells the project logic which tags are lists and kinds of task, and so no projects. */
    fun ignoreTags(lists: List<OmniList>, kinds: List<CustomKind>) {
        Projects.ignoredTags = (lists.flatMap { l -> listOf(l.tag) + l.categories } + kinds.map { it.tag }).toSet()
        Projects.listRoots = lists.map { it.tag }.toSet()
    }

    /** The folder the app was pointed at, or null when none is. */
    fun vault(context: Context): Uri? = prefs(context).getString(KEY_VAULT, null)?.let(Uri::parse)

    private fun vaultTasks(context: Context, look: (VaultRepository.Snapshot) -> Unit): List<Task> {
        val vault = prefs(context).getString(KEY_VAULT, null)?.let(Uri::parse) ?: return emptyList()
        // Tasks in parked project branches stay quiet: no alarms, not in the widgets.
        val parked = app.omnitask.model.Branches.parse(prefs(context).getStringSet("branchStates", emptySet()).orEmpty())
        val repo = VaultRepository(context)
        // As the app's screens do, which may not have run: the project names first, as the lines are read with them. They
        // say what a task belongs to, on the watch and for the parked branches here.
        runCatching { repo.readPath(vault, ProjectNames.PATH) }.getOrNull()?.let { ProjectNames.current = ProjectNames.parse(it) }
        Projects.chosen = prefs(context).getStringSet(KEY_PROJECT_TAGS, null)?.toSet()
        val all = repo.load(vault, BACKGROUND_FRESH_MS).also(look)
        // No list at all is a folder that did not answer rather than lists that are gone, once some were known.
        if (all.lists.isNotEmpty() || Projects.listRoots.isEmpty()) ignoreTags(all.lists, customKinds(context))
        return all.tasks
            .filterNot { it.list != null || app.omnitask.model.Branches.isParked(it, parked) }
    }

    /** One vault file's text by its path, for the lock card's Monday look ahead; null when there is no vault or no such file. */
    fun readVaultFile(context: Context, path: String): String? {
        val vault = prefs(context).getString(KEY_VAULT, null)?.let(Uri::parse) ?: return null
        return VaultRepository(context).readPath(vault, path)
    }

    /** The saved links read last, for a widget drawn while the vault cannot be read. */
    @Volatile
    private var lastLinks: List<Bookmarks.Link> = emptyList()

    /** Every saved link, for the widgets; when the vault cannot be read, those of the last read, so a dated link does not vanish. */
    fun loadVaultLinks(context: Context): List<Bookmarks.Link> {
        val vault = prefs(context).getString(KEY_VAULT, null)?.let(Uri::parse) ?: return emptyList()
        return runCatching { Bookmarks.allOrNull(VaultRepository(context).reader(vault, BACKGROUND_FRESH_MS)) }
            .onSuccess { read -> read?.let { lastLinks = it } }
            .onFailure { Log.w("Scheduler", "bookmarks unreadable, the last ones stay", it) }
            .let { lastLinks }
    }

    /** Ticks the saved link on the line [raw] of [file] as seen, or takes the tick off; false when that line is no longer there. */
    fun toggleVaultLink(context: Context, file: String, raw: String): Boolean {
        val vault = prefs(context).getString(KEY_VAULT, null)?.let(Uri::parse) ?: return false
        val link = Bookmarks.parse(raw, file, -1) ?: return false
        val to = Bookmarks.marked(link, seen = if (link.isSeen) null else LocalDate.now())
        var found = false
        VaultRepository(context).editPath(vault, file) { text -> Bookmarks.edit(text, link, to).also { found = it != null } }
        return found
    }

    /** Replaces every planned alarm with a fresh plan. Safe to call often. */
    fun reschedule(context: Context, tasks: List<Task>) {
        val now = LocalDateTime.now()
        val settings = loadSettings(context)
        val events = if (settings.calendarEvents) readCalendar(context, now, settings) else emptyList()
        // Read once for both, and only when one of them is on. Further than the alarms need: the card's second line looks past a long weekend.
        val work by lazy { readPunch(context, now, CARD_READ_DAYS) }
        val plan = AlarmPlan.plan(tasks, events, settings, now) + punchAlarms(context, now, settings) { work } + nagAlarms(context, now, settings) { work }

        val am = context.getSystemService(AlarmManager::class.java)
        val previous = prefs(context).getStringSet(KEY_ALARM_IDS, emptySet()).orEmpty()
        val next = plan.map { it.id }.toSet()
        (previous - next).forEach { id -> am.cancel(pendingIntent(context, PlannedAlarm(AlarmKind.RESCAN, now, id))) }
        plan.forEach { set(context, am, it) }
        prefs(context).edit().putStringSet(KEY_ALARM_IDS, next).apply()
        runCatching { scheduleWidgetTick(context, am, now) }
    }

    /**
     * The Today widget draws the now line through the running event and greys it once it ends, so while an event runs it
     * is redrawn every 10 minutes and again when the event ends; with none running, when the next one starts. Every
     * alarm ends in a reschedule and a widget refresh, so each tick sets up the next. Kept out of the plan, which a
     * rescan replaces, and not tied to the notification settings.
     */
    private fun scheduleWidgetTick(context: Context, am: AlarmManager, now: LocalDateTime) {
        val events = CalendarReader.events(context, now.date.atStartOfDay(), now.date.plusDays(1).atStartOfDay()).filter { !it.allDay }
        val running = events.filter { it.begin <= now && it.end > now }
        val byEvents = if (running.isNotEmpty()) minOf(now.plusMinutes(10), running.minOf { it.end }) else events.filter { it.begin > now }.minOfOrNull { it.begin }
        // The lock card says what is on now from the today page's plan (owner's pick ก, 2026-11-01): it is redrawn
        // when a block of that plan starts or ends, and every 10 minutes while one runs.
        val byPlan = app.omnitask.widget.LockPlanStore.load(context)
            ?.takeIf { it.day == now.date && app.omnitask.widget.LockCardMode.isOn(context) }
            ?.let { app.omnitask.model.LockPlan.nextChange(it, now.hour * 60 + now.minute) }
            ?.let { now.date.atStartOfDay().plusMinutes(it.toLong()) }
        // The free time widget says "ว่างถึง 24:00": it is redrawn when that stops being true.
        val byFree = app.omnitask.widget.FreeTimeWidget.nextChange(context)?.takeIf { it > now }
        val at = listOfNotNull(byEvents, byPlan, byFree).minOrNull()
        val tick = PlannedAlarm(AlarmKind.RESCAN, at ?: now, "widget-tick")
        if (at == null) am.cancel(pendingIntent(context, tick)) else set(context, am, tick)
    }

    /** Sets the redraw tick again, after the today page kept a new plan for the lock card. */
    fun widgetTick(context: Context) {
        scheduleWidgetTick(context, context.getSystemService(AlarmManager::class.java), LocalDateTime.now())
    }

    /** One-off alarms (snooze, test) live outside the plan so a rescan never cancels them. */
    fun scheduleOneOff(context: Context, alarm: PlannedAlarm) {
        set(context, context.getSystemService(AlarmManager::class.java), alarm)
    }

    fun canScheduleExact(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun set(context: Context, am: AlarmManager, alarm: PlannedAlarm) {
        val millis = alarm.at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = pendingIntent(context, alarm)
        if ((alarm.kind == AlarmKind.PUNCH || alarm.kind == AlarmKind.NAG) && canScheduleExact(context)) {
            // As the Clock app's alarms are set (owner's pick, 2026-12-24): on the owner's OPPO with the screen locked
            // the exact kind below did not come at all, and this one came on the second. Punch reminders and the deck of unfinished work only: the phone
            // may show its alarm icon for these, and tapping it opens the app.
            am.setAlarmClock(AlarmManager.AlarmClockInfo(millis, openApp(context)), pi)
        } else if (alarm.kind == AlarmKind.RESCAN) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        } else if (canScheduleExact(context)) {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, millis, pi)
        }
    }

    private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun pendingIntent(context: Context, alarm: PlannedAlarm): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_ALARM
            // The data URI makes each alarm's intent distinct, so they never overwrite one another.
            data = Uri.fromParts("omnitask", alarm.id, null)
            putExtra(EXTRA_KIND, alarm.kind.name)
            putExtra(EXTRA_ID, alarm.id)
            putExtra(EXTRA_TITLE, alarm.title)
            putExtra(EXTRA_TEXT, alarm.text)
            putExtra(EXTRA_RAW, alarm.taskRaw)
            putExtra(EXTRA_FILE, alarm.fileUri)
            putExtra(EXTRA_AT, alarm.at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
        }
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    fun hasCalendarPermission(context: Context) = CalendarReader.hasPermission(context)

    /**
     * The punch clock reminders ([PunchClock]), read from the calendars by [readPunch] even when event reminders are off,
     * with the same facts the today page plans with ([realDayFacts]). When the calendars cannot be read, or the phone has
     * no holiday calendar, the day job still rings (holidays included, as they are unknown) and the settings say so
     * ([PunchStore.warning]) until both are fine again. Every plan skips what was due when the switch was turned on,
     * but only one that read the calendars keeps that skip, clears the switch-on time and drops what no plan needs any
     * more by the rounds it sees ([PunchClock.planning]). Every plan, the switch off included, quiets a vibration left
     * on for a reminder that is over or no longer on the screen; one that could not read the calendars does not take a
     * reminder missing from its plan for over.
     */
    private fun punchAlarms(context: Context, now: LocalDateTime, settings: NotifySettings, readWork: () -> PunchInput): List<PlannedAlarm> {
        if (!settings.punchOn) {
            PunchAlarm.quietOrphans(context, emptySet())
            PunchToWatch.plan(context, emptyList(), read = true, now)
            PunchCountdown.update(context, null, now)
            return emptyList()
        }
        val input = readWork()
        val (profile, events, facts, read) = input
        PunchStore.setWarning(context, input.warning)
        val onAt = PunchStore.switchedOnAt(context)
        lateinit var planning: PunchClock.Planning
        PunchStore.update(context) { s -> PunchClock.planning(settings, events, profile, facts, s, now, onAt, read).also { planning = it }.keep }
        if (planning.settled) PunchStore.clearSwitchedOn(context)
        val alarms = PunchClock.plan(settings, events, profile, facts, planning.ringBy, now, PunchStore.snoozeMinutes(context))
        // Without the calendars the plan has the day job only, so a shift reminder ringing is not taken for over.
        PunchAlarm.quietOrphans(context, if (read) alarms.map { it.id }.toSet() else null)
        PunchToWatch.plan(context, alarms, read, now) {
            // Unread, there may be a shift nobody knows of, as in [punchWork].
            if (read) PunchClock.work(it, events, profile, facts, planning.ringBy.ends) else emptyList()
        }
        val next = PunchClock.next(settings, events, profile, facts, planning.ringBy, now)
        val after = next?.let { PunchClock.after(it, settings, events, profile, facts, planning.ringBy, now, CARD_READ_DAYS - 1) }
        PunchCountdown.update(context, next, now, after)
        return alarms.map { a -> PlannedAlarm(AlarmKind.PUNCH, a.at, a.id, PunchClock.title(a.kind), a.block.encode()) }
    }

    /** The rounds of work [NagPlan] goes by, from the day before today (a night shift ends today) to [days] after it. */
    private fun rounds(context: Context, now: LocalDateTime, input: PunchInput, days: Long): List<PunchClock.Block> =
        PunchClock.blocks(now.date.minusDays(1), now.date.plusDays(days), input.events, input.profile, input.facts, PunchStore.state(context).ends)

    /**
     * The next time the deck of unfinished work comes up; one alarm, and every plan sets the next. When the calendars cannot
     * be read only the day job is known, as for the punch clock.
     */
    private fun nagAlarms(context: Context, now: LocalDateTime, settings: NotifySettings, readWork: () -> PunchInput): List<PlannedAlarm> {
        if (!settings.nagOn) return emptyList()
        val ring = nagNext(context, now, settings, readWork()) ?: return emptyList()
        // One that is a little late rings at once.
        return listOf(PlannedAlarm(AlarmKind.NAG, maxOf(ring.at, now.plusSeconds(1)), NagAlarm.ID, text = ring.at.toString()))
    }

    private fun nagNext(context: Context, now: LocalDateTime, settings: NotifySettings, input: PunchInput): NagPlan.Ring? {
        val kept = NagStore.kept(context)
        val last = kept.last?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        return NagPlan.next(now, rounds(context, now, input, NAG_DAYS + 1), settings.nagCounts, last, kept.answered?.let { LocalDate.fromEpochDays(it) }, NAG_DAYS.toInt())
    }

    private const val NAG_DAYS = 6L

    /** When the deck comes up next and the work it follows ("I-11 รอบกลางวัน"), and whether the calendars were [read], for the settings. */
    data class NagPreview(val ring: NagPlan.Ring?, val work: String?, val read: Boolean)

    /** Reads the calendars: not on the main thread. */
    fun nagPreview(context: Context, settings: NotifySettings): NagPreview {
        val now = LocalDateTime.now()
        val input = readPunch(context, now, CARD_READ_DAYS)
        val ring = nagNext(context, now, settings, input) ?: return NagPreview(null, null, input.read)
        val block = ring.after?.let { end -> rounds(context, now, input, NAG_DAYS + 1).firstOrNull { it.end == end } }
        val name = block?.let { PunchClock.work(it, input.events, input.profile, input.facts, PunchStore.state(context).ends).maxByOrNull { s -> s.end } }?.let(PunchClock::workName)
        return NagPreview(ring, name, input.read)
    }

    /** Whether a day of the coming week has no work, for the deck to put things off to. */
    fun daysOff(context: Context, now: LocalDateTime): (LocalDate) -> Boolean {
        val rounds = rounds(context, now, readPunch(context, now, CARD_READ_DAYS), NAG_DAYS + 1)
        return { NagPlan.kindOf(it, rounds) == NagPlan.DayKind.OFF }
    }

    /** "ลองเตือนตอนนี้": the deck comes up [NagAlarm.TEST_SECONDS] from now, and answering it writes nothing. */
    fun nagTest(context: Context) =
        scheduleOneOff(context, PlannedAlarm(AlarmKind.NAG, LocalDateTime.now().plusSeconds(NagAlarm.TEST_SECONDS), NagAlarm.ID_TEST))

    /** How many days after today the plan reads the calendars: past its [PunchClock.HORIZON_HOURS] and the longest lead. */
    private const val PUNCH_READ_DAYS = 4L
    private const val CARD_READ_DAYS = 10L

    /** What the punch clock plans from: the profile's shift words, the events and facts read, whether the calendars were [read], and the [warning] the settings show for it. */
    data class PunchInput(val profile: Profile, val events: List<CalendarEvent>, val facts: RealDay.Facts, val read: Boolean, val warning: PunchStore.Warning?)

    /**
     * Reads the calendars for the punch clock, the plan's and the settings' look ahead's one way: from
     * [PunchClock.READ_BACK_DAYS] before today to [aheadDays] after it, with the same facts the today page plans with
     * ([realDayFacts]). Shift calendars are read even when switched off in Omni's calendar list. When the calendars
     * cannot be read only the day job is known ([PunchInput.read] false), and [PunchInput.warning] says so, as it does when the phone has no holiday calendar;
     * only the plan ([punchAlarms]) keeps it ([PunchStore.setWarning]). The free time view reads this way too, from an
     * earlier day ([from]: the start of its month), and [strict]: a failed read of the events counts as not read, rather
     * than as a calendar with nothing in it.
     */
    fun readPunch(context: Context, now: LocalDateTime, aheadDays: Long, from: LocalDate = now.date.minusDays(PunchClock.READ_BACK_DAYS), strict: Boolean = false): PunchInput {
        val profile = PunchStore.shiftWords(context)?.let { Profile(shiftWords = it) } ?: Profile()
        val off = PunchStore.state(context).offDays()
        val jobOnly = PunchInput(profile, emptyList(), RealDay.Facts(job = RealDay.Job.WEEKDAYS).withOff(off), read = false, warning = PunchStore.Warning.NO_CALENDAR)
        if (!CalendarReader.hasPermission(context)) {
            Log.w(TAG, "punch clock: no calendar permission, planning the day job only")
            return jobOnly
        }
        return try {
            // [from] is far enough back for a round of many days to keep its first start ([PunchClock.blocks]).
            val to = now.date.plusDays(aheadDays)
            val calendars = CalendarReader.calendars(context)
            // The phone's own list (Google-only calendars are added after it even when the phone's query failed).
            if (calendars.none { !it.direct }) {
                // The list itself could not be read (CalendarReader gives an empty list then): shifts are unknown.
                Log.w(TAG, "punch clock: the calendar list came back empty, planning the day job only")
                jobOnly
            } else {
                CalendarStyles.load(context)
                val facts = realDayFacts(calendars, profile, CalendarReader.daysOff(context, from, to)).withOff(off)
                // Shift calendars are read even when switched off in Omni's calendar list: a shift must still ring.
                val shifts = if (facts.shiftCalendars.isEmpty()) emptyList()
                else CalendarReader.events(context, from.atStartOfDay(), to.atStartOfDay(), calendars = facts.shiftCalendars, strict = strict)
                val events = CalendarEvent.distinct(CalendarReader.events(context, from.atStartOfDay(), to.atStartOfDay(), strict = strict) + shifts)
                PunchInput(profile, events, facts, read = true, warning = if (facts.holidayCalendars.isEmpty()) PunchStore.Warning.NO_HOLIDAYS else null)
            }
        } catch (e: Exception) {
            Log.w(TAG, "punch clock: could not read the calendars, planning the day job only", e)
            jobOnly
        }
    }

    /**
     * The settings' look ahead ([PunchClock.preview]), read as the plan reads ([readPunch]) with the kept state; null
     * when the calendars cannot be read (the warning says so). Reads the calendars: not on the main thread.
     */
    fun punchPreview(context: Context, settings: NotifySettings): PunchClock.Preview? {
        val now = LocalDateTime.now()
        val input = readPunch(context, now, PunchClock.PREVIEW_READ_DAYS)
        if (!input.read) return null
        return PunchClock.preview(settings, input.events, input.profile, input.facts, PunchStore.state(context), now)
    }

    /**
     * The pieces of work [block] is made of, for the box on the full-screen reminder ([PunchClock.work]), read the plan's
     * way ([readPunch]) up to the day the round ends, with the ends kept and the ones [picked] on the screen. Empty when the calendars cannot be read: the job alone would
     * be wrong for a round with a shift. Reads the calendars: not on the main thread.
     */
    fun punchWork(context: Context, block: PunchClock.Block, picked: Map<LocalDate, LocalTime> = emptyMap()): List<PunchClock.Source> {
        val now = LocalDateTime.now()
        val ahead = maxOf(PUNCH_READ_DAYS, block.end.date.toEpochDays() - now.date.toEpochDays() + 1L)
        val input = readPunch(context, now, ahead)
        if (!input.read) return emptyList()
        val work = PunchClock.work(block, input.events, input.profile, input.facts, PunchStore.state(context).ends + picked)
        if (work.isEmpty()) Log.w(TAG, "punch clock: no round starts at ${block.start} in the calendars now")
        return work
    }

    /**
     * "ลองเตือนตอนนี้": the next real reminder ([PunchClock.sample]) rings as a test [PunchAlarm.TEST_SECONDS] from now,
     * as an exact one-off of its own ([PunchAlarm.testId]) that no plan replaces and that writes nothing kept
     * ([PunchAlarm.isTest]). A try waiting of the other kind is cancelled, so one comes at a time. Reads the
     * calendars: not on the main thread.
     */
    fun punchTest(context: Context, settings: NotifySettings) {
        PunchLog.add(context, "punch-test", PunchLog.Step.TRY_PRESSED)
        try {
            punchTestOrThrow(context, settings)
        } catch (e: Exception) {
            // Shown in the settings ([PunchLog]), so a try that could not be set does not look like one that never came.
            Log.e(TAG, "punch clock: the try could not be set", e)
            PunchLog.add(context, "punch-test", PunchLog.Step.TRY_FAILED, "${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun punchTestOrThrow(context: Context, settings: NotifySettings) {
        val now = LocalDateTime.now()
        val (profile, events, facts, read) = readPunch(context, now, PUNCH_READ_DAYS)
        val sample = PunchClock.sample(settings, events, profile, facts, PunchStore.state(context), now, PunchStore.snoozeMinutes(context))
        val id = PunchAlarm.testId(sample.kind)
        val am = context.getSystemService(AlarmManager::class.java)
        PunchAlarm.TEST_IDS.filter { it != id }.forEach { am.cancel(pendingIntent(context, PlannedAlarm(AlarmKind.PUNCH, now, it))) }
        val at = now.plusSeconds(PunchAlarm.TEST_SECONDS)
        scheduleOneOff(context, PlannedAlarm(AlarmKind.PUNCH, at, id, PunchClock.title(sample.kind), sample.block.encode()))
        PunchToWatch.tryAt(context, id, at, sample, if (read) PunchClock.work(sample.block, events, profile, facts, PunchStore.state(context).ends) else emptyList())
        PunchLog.add(context, id, PunchLog.Step.TRY_SET, at.toString())
        PunchProbe.start(context, id)
    }

    /**
     * The events Omni may ring a reminder for. The calendars read from Google directly (the phone does not show them, see
     * GoogleOnlyCalendars) are left out: the Google Calendar app already rings theirs. Internal for its test.
     */
    internal fun readCalendar(context: Context, now: LocalDateTime, settings: NotifySettings): List<CalendarEvent> =
        app.omnitask.model.GoogleOnly.forReminders(
            CalendarReader.events(context, now, now.plusHours(AlarmPlan.eventReadHours(settings))),
            app.omnitask.data.GoogleOnlyCalendars.ids(context),
        )
}
