package app.omnitask.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import app.omnitask.data.CalendarReader
import app.omnitask.model.FreeTime
import app.omnitask.model.Profile
import app.omnitask.model.RealDay
import app.omnitask.model.tr
import app.omnitask.notify.DialToWatch
import app.omnitask.widget.OmniWidgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/**
 * Whose calendar an event is from, at a glance: each of the phone's calendars can have one of a few quiet colours and a
 * short label (such as "แฟน"), set in the calendar choice. Kept on this phone only, like which calendars are shown,
 * since calendar ids differ from phone to phone. Compose state, so every screen follows a change at once.
 */
object CalendarStyles {
    /**
     * [partner]: the owner's switch "ปฏิทินของแฟน" (2026-12-23): its timed entries are when the partner is not free.
     * [watch]: whether it is on the watch face, null until the owner touched that switch: then [isMine] says (2026-12-26).
     */
    data class Style(val color: Int?, val label: String, val partner: Boolean = false, val watch: Boolean? = null)

    /** Stands for the Omni tasks that have a time, which are on the watch face too but in no calendar. No calendar has this id. */
    const val TASKS = Long.MIN_VALUE

    /** The colour and label as kept on the phone, under the calendar's id: "colour|label", as before the switch. */
    internal fun encode(s: Style): String = "${s.color ?: ""}|${s.label}"

    /**
     * What is kept for one calendar. [partner] is the switch, under a key of its own ([PARTNER]) so an older build still
     * reads the colour and label as they are; null when it was never touched: then the label says whose it is, as before.
     */
    internal fun decode(text: String?, partner: Boolean?, watch: Boolean? = null): Style {
        val label = text?.substringAfter('|', "").orEmpty()
        return Style(text?.substringBefore('|')?.toIntOrNull(), label, partner ?: FreeTime.labelSaysPartner(label), watch)
    }

    /** Quiet colours that sit with the app's themes; the index is what is stored. */
    val PALETTE = listOf(
        Color(0xFF9DB4D3), Color(0xFFD49AAE), Color(0xFF7FAE93), Color(0xFFC4A56A),
        Color(0xFFB3A6D9), Color(0xFFD9906C), Color(0xFF7FB8BF), Color(0xFF8E8E96),
    )

    private const val PREFS = "omni-calendar-style"
    private const val PARTNER = "partner:"
    private const val WATCH = "watch:"
    private val styles = mutableStateMapOf<Long, Style>()
    private var loaded = false

    @Synchronized
    fun load(context: Context) {
        if (loaded) return
        loaded = true
        styles.putAll(kept(context))
    }

    /** Every calendar with something kept on the phone. */
    internal fun kept(context: Context): Map<Long, Style> {
        val all = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all
        return all.keys.mapNotNull { it.removePrefix(PARTNER).removePrefix(WATCH).toLongOrNull() }.distinct()
            .associateWith { decode(all[it.toString()] as? String, all[PARTNER + it] as? Boolean, all[WATCH + it] as? Boolean) }
    }

    fun of(calendarId: Long): Style? = styles[calendarId]

    /** The colour set for [calendarId], or null for the app's usual event colour. */
    fun color(calendarId: Long): Color? = styles[calendarId]?.color?.let { PALETTE.getOrNull(it) }

    fun label(calendarId: Long): String? = styles[calendarId]?.label?.takeIf { it.isNotBlank() }

    fun isPartner(calendarId: Long): Boolean = styles[calendarId]?.partner == true

    /** Whose calendar it is when not the owner's own: its label, or the partner's with none; null for the owner's. */
    fun whose(calendarId: Long): String? = label(calendarId) ?: if (isPartner(calendarId)) tr("แฟน", "Partner") else null

    /** Every calendar that is not the owner's own. */
    fun others(): Set<Long> = styles.keys.toList().filter { whose(it) != null }.toSet()

    /** The calendars switched on as the partner's. */
    fun partners(): Set<Long> = styles.toMap().filterValues { it.partner }.keys

    /**
     * Which of [calendars] the watch face shows: as the owner switched each, else the owner's own ([isMine]). Only those
     * shown in Omni can be on it ([hidden]: switched off there). [kept] as from [CalendarStyles.kept].
     */
    internal fun onWatch(calendars: List<CalendarReader.Calendar>, hidden: Set<Long>, kept: Map<Long, Style>, profile: Profile = Profile()): Set<Long> =
        calendars.filter { it.visible && !CalendarReader.isHidden(it.id, hidden) && (kept[it.id]?.watch ?: isMine(it, kept[it.id], profile)) }.map { it.id }.toSet()

    /**
     * Whether calendar [c] is the owner's (owner, 2026-12-26: "you should know what calendar is not mine"): not the
     * partner's, not one with a label, as in [whose], and not one shared to see only, which needs no setting up.
     * A shift calendar and the holidays are.
     */
    internal fun isMine(c: CalendarReader.Calendar, style: Style?, profile: Profile = Profile()): Boolean = when {
        style?.partner == true -> false
        c.holiday || RealDay.isShiftCalendar(c.name, profile) -> true
        else -> !c.shared && style?.label.isNullOrBlank()
    }

    /** Whether the Omni tasks with a time are on the watch face: yes until switched off. */
    internal fun tasksOnWatch(kept: Map<Long, Style>): Boolean = kept[TASKS]?.watch != false

    /** Every calendar with something set, as the screens see it now. */
    fun all(): Map<Long, Style> = styles.toMap()

    fun set(context: Context, calendarId: Long, style: Style?) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (style == null || (style.color == null && style.label.isBlank() && !style.partner && style.watch == null)) {
            styles.remove(calendarId)
            prefs.remove(calendarId.toString()).remove(PARTNER + calendarId).remove(WATCH + calendarId)
        } else {
            styles[calendarId] = style
            if (style.color == null && style.label.isBlank()) prefs.remove(calendarId.toString()) else prefs.putString(calendarId.toString(), encode(style))
            prefs.putBoolean(PARTNER + calendarId, style.partner)
            if (style.watch == null) prefs.remove(WATCH + calendarId) else prefs.putBoolean(WATCH + calendarId, style.watch)
        }
        prefs.apply()
        // The watch face follows the colours and whose calendar it is.
        DialToWatch.soon(context)
    }
}

/**
 * What the planner knows beyond the events (owner, 2026-10-29): the day job Monday to Friday 08:30 to 16:30, the
 * [daysOff] it is off, the calendars whose every event is a shift ("SiRxShift"), the holiday calendars, and the
 * calendars labelled as someone else's or switched on as the partner's, whose events take none of the owner's time (as in the secretary's free days).
 * One place for the today page and the punch clock reminders, so both count the same day. [CalendarStyles.load] first.
 */
fun realDayFacts(calendars: List<CalendarReader.Calendar>, profile: Profile, daysOff: Map<LocalDate, String>): RealDay.Facts = RealDay.Facts(
    job = RealDay.Job.WEEKDAYS,
    daysOff = daysOff,
    shiftCalendars = calendars.filter { RealDay.isShiftCalendar(it.name, profile) }.map { it.id }.toSet(),
    holidayCalendars = calendars.filter { it.holiday }.map { it.id }.toSet(),
    othersCalendars = calendars.filter { CalendarStyles.whose(it.id) != null }.map { it.id }.toSet(),
    calendarNames = calendars.associate { it.id to it.name },
)

/** A calendar's colour dot, tappable to open [CalendarStyleEditor]; [usual] is its colour while none is picked, when known. */
@Composable
fun CalendarDot(calendarId: Long, usual: Color? = null, onClick: () -> Unit) {
    val c = CalendarStyles.color(calendarId) ?: usual
    Box(
        Modifier.size(32.dp).clip(CircleShape).background(c ?: C.raised).border(1.dp, if (c == null) C.control else c, CircleShape)
            .clickable(onClickLabel = tr("ตั้งสีและป้ายชื่อ", "Set colour and label"), onClick = onClick),
    )
}

/** The colours a calendar can have, the picked one ringed; a tap on it takes it off again. */
@Composable
internal fun ColourPicker(context: Context, calendarId: Long) {
    val now = CalendarStyles.of(calendarId)
    Text(tr("สี", "Colour"), color = C.muted, fontSize = TS.caption)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        CalendarStyles.PALETTE.forEachIndexed { i, color ->
            val on = now?.color == i
            Box(
                Modifier.size(30.dp).clip(CircleShape).background(color).border(2.dp, if (on) C.text else Color.Transparent, CircleShape)
                    .clickable { CalendarStyles.set(context, calendarId, (now ?: CalendarStyles.Style(null, "")).copy(color = if (on) null else i)) },
            )
        }
    }
}

/** The label and colour of one calendar, under its row in the calendar choice. */
@Composable
fun CalendarStyleEditor(context: Context, calendarId: Long) {
    val now = CalendarStyles.of(calendarId)
    Column(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(12.dp)).background(C.bg).border(1.dp, C.cardBorder, RoundedCornerShape(12.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(tr("ป้ายชื่อ (แสดงข้างนัด)", "Label (shown beside events)"), color = C.muted, fontSize = TS.caption)
        BasicTextField(
            now?.label.orEmpty(),
            { CalendarStyles.set(context, calendarId, (now ?: CalendarStyles.Style(null, "")).copy(label = it.take(12))) },
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.card).border(1.dp, C.cardBorder, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            textStyle = TextStyle(color = C.text, fontSize = TS.body, fontFamily = AppFont), cursorBrush = SolidColor(C.accent), singleLine = true,
            decorationBox = { inner ->
                Box {
                    if (now?.label.isNullOrEmpty()) Text(tr("เช่น แฟน, เวร, วันหยุด", "e.g. Partner, Shifts, Holidays"), color = C.faint, fontSize = TS.body)
                    inner()
                }
            },
        )
        ColourPicker(context, calendarId)
        if (now != null && (now.color != null || now.label.isNotBlank())) Text(
            tr("ใช้สีเดิมของแอป", "Use the app's usual colour"),
            Modifier.clip(RoundedCornerShape(8.dp)).clickable { CalendarStyles.set(context, calendarId, now.copy(color = null, label = "")) }.padding(vertical = 4.dp),
            color = C.accentText, fontSize = TS.caption,
        )
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.cardBorder))
        // Whose it is comes from this switch, not from a word in the label (owner's pick, 2026-12-23).
        val partner = now?.partner == true
        val scope = rememberCoroutineScope()
        val app = context.applicationContext
        Row(
            Modifier.fillMaxWidth().toggleable(partner, role = Role.Switch) {
                CalendarStyles.set(context, calendarId, (now ?: CalendarStyles.Style(null, "")).copy(partner = it))
                // The panel follows by itself; the widgets are drawn again here.
                scope.launch(NonCancellable + Dispatchers.IO) { OmniWidgets.refresh(app) }
            }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(tr("ปฏิทินของแฟน", "My partner's calendar"), color = C.text, fontSize = TS.body)
                Text(tr("นัดที่มีเวลา นับว่าแฟนไม่ว่าง", "Their timed events count as not free"), color = C.muted, fontSize = TS.caption)
            }
            Box(Modifier.width(12.dp))
            OnOff(partner)
        }
    }
}
