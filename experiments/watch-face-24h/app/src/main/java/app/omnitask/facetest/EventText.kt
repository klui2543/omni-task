package app.omnitask.facetest

import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.CountDownTimeReference
import androidx.wear.watchface.complications.data.LongTextComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceComplicationText
import androidx.wear.watchface.complications.data.TimeDifferenceStyle
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingTimelineComplicationDataSourceService
import java.time.LocalDate

/** The running event and the time left, or the next event and the time until it. The watch counts down itself. */
class EventText : SuspendingTimelineComplicationDataSourceService() {
    private fun at(day: LocalDate, minute: Int): ComplicationData {
        val running = SampleDay.running(minute)
        val next = SampleDay.events.firstOrNull { it.startMinute > minute }
        val (title, until, form) = when {
            running != null -> Triple(running.title, SampleDay.at(day, running.endMinute), "เหลือ ^1")
            next != null -> Triple(next.title, SampleDay.at(day, next.startMinute), "อีก ^1")
            else -> SampleDay.events.first().let { Triple(it.title, SampleDay.at(day.plusDays(1), it.startMinute), "อีก ^1") }
        }
        val left = TimeDifferenceComplicationText.Builder(TimeDifferenceStyle.SHORT_DUAL_UNIT, CountDownTimeReference(until))
            .setText(form)
            .build()
        return LongTextComplicationData.Builder(left, PlainComplicationText.Builder(title).build())
            .setTitle(PlainComplicationText.Builder(title).build())
            .build()
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? = LongTextComplicationData.Builder(
        PlainComplicationText.Builder("เหลือ 1h").build(),
        PlainComplicationText.Builder("เวรบ่าย").build(),
    ).setTitle(PlainComplicationText.Builder("เวรบ่าย").build()).build()

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationDataTimeline = dayTimeline(::at)
}
