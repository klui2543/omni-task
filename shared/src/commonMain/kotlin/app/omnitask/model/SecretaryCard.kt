package app.omnitask.model

import app.omnitask.time.*

/**
 * The secretary's home-screen widget (owner picked ก, 2026-12-21): the guide's bubbles as buttons, and a tap answers
 * right on the widget ("Possible to responsive ask and show after tap prompt on widget"), by the same rules as the
 * chat ([SecretaryDesk]). Work in an answer is a row to tick; the rest is plain lines. What only the app can do
 * (Claude, the next page of a list) is not answered here: the widget opens the chat for it.
 */
object SecretaryCard {
    sealed interface Row {
        data class Line(val text: String) : Row
        data class Work(val task: Task, val note: String) : Row
    }

    data class Answer(val title: String, val rows: List<Row>)

    /**
     * The buttons: the guide's shown bubbles in the owner's order, and "this week" always among them (the owner asked
     * for it on the widget: "It lacks this week prompt"), added last when the guide hides it.
     */
    fun bubbles(guide: SecretaryGuide.Guide): List<SecretaryGuide.Bubble> {
        // "ต่อ" pages the chat's last list: nothing to page on the widget.
        val shown = guide.shown.distinctBy { it.label }.filter { it.action != SecretaryGuide.Action.App(SecretaryGuide.Builtin.MORE) }
        val week = SecretaryGuide.Action.App(SecretaryGuide.Builtin.WEEK)
        return if (shown.any { it.action == week }) shown
        else shown + (guide.bubbles.firstOrNull { it.action == week }?.copy(on = true) ?: SecretaryGuide.Bubble(tr("สัปดาห์นี้", "This week"), week))
    }

    /** The answer to [bubble] for the widget; null when it is for the app only. */
    fun answer(bubble: SecretaryGuide.Bubble, ctx: SecretaryDesk.Ctx, guide: SecretaryGuide.Guide): Answer? = when (val a = bubble.action) {
        is SecretaryGuide.Action.Claude -> null
        is SecretaryGuide.Action.Show -> list(bubble.label, SecretaryDesk.show(ctx, a.filter), tr("ไม่มีงานตรงเงื่อนไขนี้", "No work matches"))
        is SecretaryGuide.Action.App -> when (a.builtin) {
            SecretaryGuide.Builtin.TODAY -> day(SecretaryDesk.today(ctx), ctx, ctx.today)
            SecretaryGuide.Builtin.TOMORROW -> day(SecretaryDesk.tomorrow(ctx), ctx, ctx.today.plusDays(1))
            SecretaryGuide.Builtin.WEEK -> week(bubble.label, ctx)
            SecretaryGuide.Builtin.MONTH -> SecretaryDesk.month(ctx).lines.let { Answer(it.first(), it.drop(1).map(Row::Line)) }
            SecretaryGuide.Builtin.NEXT, SecretaryGuide.Builtin.LIGHT -> next(bubble.label, SecretaryDesk.next(ctx, light = a.builtin == SecretaryGuide.Builtin.LIGHT))
            SecretaryGuide.Builtin.LATE -> SecretaryDesk.late(ctx).let { r ->
                // The days it proposes, for the owner to apply in the app (the widget changes no dates).
                Answer(bubble.label, r.moves.map { m -> Row.Work(m.task, tr("ลง ", "to ") + m.date.dayOfMonth + "/" + m.date.monthNumber) }.ifEmpty { r.lines.map(Row::Line) })
            }
            SecretaryGuide.Builtin.SPLIT -> SecretaryDesk.split(ctx, null).let { r -> Answer(bubble.label, r.lines.map(Row::Line) + r.steps.map { Row.Line("- $it") }) }
            SecretaryGuide.Builtin.RANK_TODAY -> list(bubble.label, SecretaryDesk.rankToday(ctx), tr("วันนี้ไม่มีงานที่ต้องทำแล้ว", "Nothing needs doing today"))
            SecretaryGuide.Builtin.RANK_ALL -> list(bubble.label, SecretaryDesk.rankAll(ctx, guide.order), tr("ไม่มีงานเปิดอยู่", "No open work"))
            SecretaryGuide.Builtin.MORE -> null
        }
    }

    /** A day: its title line, its events and other lines, then its work as rows to tick (the chat lists the work as lines). */
    private fun day(r: SecretaryDesk.Reply, ctx: SecretaryDesk.Ctx, d: kotlinx.datetime.LocalDate): Answer {
        val work = SecretaryDesk.dated(ctx, d)
        val titles = work.map { tr("งาน: ", "Task: ") + it.title }.toSet()
        return Answer(r.lines.first(), r.lines.drop(1).filter { it !in titles }.map(Row::Line) + work.map { Row.Work(it, "") })
    }

    /**
     * The next seven days as in the mock: each day's events on one line, then its work as rows to tick with the day
     * beside them; days with nothing are left out.
     */
    private fun week(title: String, ctx: SecretaryDesk.Ctx): Answer {
        val rows = (0..6).flatMap { i ->
            val d = ctx.today.plusDays(i.toLong())
            val day = SecretaryDesk.dayName(d) + " " + d.dayOfMonth
            val ev = SecretaryDesk.ownEvents(ctx, d)
            listOfNotNull(ev.takeIf { it.isNotEmpty() }?.let { Row.Line(day + ": " + it.joinToString(", ") { e -> e.title }) }) +
                SecretaryDesk.dated(ctx, d).map { Row.Work(it, day) }
        }
        return Answer(title, rows.ifEmpty { listOf(Row.Line(tr("ว่างทั้งสัปดาห์", "Free all week"))) })
    }

    private fun next(title: String, r: SecretaryDesk.Reply): Answer {
        val t = r.task ?: return lines(title, r.lines)
        // The first line is the task's title; the rest say why.
        return Answer(title, listOf(Row.Work(t, r.lines.getOrNull(1).orEmpty())) + r.lines.drop(2).map(Row::Line))
    }

    private fun list(title: String, items: List<SecretaryDesk.Item>, empty: String) =
        Answer(title, items.map { Row.Work(it.task, it.note) }.ifEmpty { listOf(Row.Line(empty)) })

    private fun lines(title: String, lines: List<String>) = Answer(title, lines.map(Row::Line))
}
