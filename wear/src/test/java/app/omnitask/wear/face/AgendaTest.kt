package app.omnitask.wear.face

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.wear.protolayout.LayoutElementBuilders.Layout
import androidx.wear.protolayout.ResourceBuilders.Resources
import androidx.wear.tiles.renderer.TileRenderer
import app.omnitask.model.WatchAgenda
import app.omnitask.model.WatchDial
import app.omnitask.model.WatchFree
import app.omnitask.model.WatchTodo
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The list, the details, the week and the widget, touched like the owner does. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "th-w227dp-h227dp-round-watch-xhdpi")
class AgendaTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val today = LocalDate.now().toEpochDay().toInt()

    private fun zip(text: String) = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(text.encodeToByteArray()) } }.toByteArray()

    private fun line(text: String, label: String = "") = WatchAgenda.Line(label, text)
    private fun event(id: String, title: String, day: Int, color: Long, vararg lines: WatchAgenda.Line) = WatchAgenda.Item(id, title, first = day, last = day, color = color.toInt(), lines = lines.toList())

    /** Whole days only, so that the hour the test runs at changes nothing. */
    private fun agenda(day: Int = today) = WatchAgenda.Agenda(
        day - 7, day + 92,
        listOf(
            WatchAgenda.Item(
                "t0", "ส่งใบเบิกค่าอบรม", task = true, due = day - 2,
                lines = listOf(line("ใช้ใบเสร็จตัวจริง 2 ใบ\nส่งที่ห้องธุรการ ชั้น 3 ก่อนเที่ยง"), line("ถ่ายสำเนาใบเสร็จ", "ก้าวถัดไป"), line("○ เช็กยอด\n✓ ขอใบเสร็จ", "งานย่อย"), line("สูง", "ความสำคัญ")),
            ),
            WatchAgenda.Item("t1", "ต่อประกันรถ", task = true, due = day - 1),
            WatchAgenda.Item("t2", "จองตั๋วรถไฟ", task = true, due = day, lines = listOf(line("ขบวนเช้า 2 ที่นั่ง ริมหน้าต่าง"))),
            WatchAgenda.Item("t3", "ส่งบทความ", task = true, due = day + 20), WatchAgenda.Item("t4", "จัดตู้เอกสาร", task = true),
            event("e0", "เที่ยวหัวหิน", day, 0xFFB15CD6, line("ที่พักริมหาด", "สถานที่")), event("e1", "หมอฟัน", day + 1, 0xFF34A853), event("e2", "เวรบ่าย", day + 1, 0xFF1E90FF), event("e3", "ตรวจสุขภาพ", day + 32, 0xFF34A853),
        ),
    )

    private fun view() = DialStore.agenda(context)!!
    private fun done() = view().rows.filter { it.done }.map { it.item.id }

    private val opened = ArrayList<ActivityController<*>>()

    private fun <T : Activity> ActivityController<T>.kept() = also { opened += it }

    /**
     * Closed also after a test that failed, and what Compose still has to do on closing is let run: left waiting, it is
     * thrown away with the test, and Compose then draws nothing new for all the tests after it.
     */
    @After fun close() {
        opened.forEach { it.pause().stop().destroy() }
        later(100)
    }

    private fun later(ms: Long) {
        // What a test changed from outside is told to the screen here, as Compose's own test rule does it.
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(ms, TimeUnit.MILLISECONDS)
    }

    // Compose counts a held finger on the real clock, not on the test's.
    private fun rest(ms: Long) { val end = System.nanoTime() + ms * 1_000_000; while (System.nanoTime() < end) { Thread.sleep(10); later(10) } }

    private fun send(view: View, action: Int, x: Float, y: Float) = SystemClock.uptimeMillis().let { t ->
        MotionEvent.obtain(t, t, action, x, y, 0).let { view.dispatchTouchEvent(it); it.recycle() }
    }

    private fun tap(view: View, x: Float, y: Float) { send(view, MotionEvent.ACTION_DOWN, x, y); later(30); send(view, MotionEvent.ACTION_UP, x, y); later(300) }
    private fun hold(view: View, x: Float, y: Float, ms: Long = 1_300) { send(view, MotionEvent.ACTION_DOWN, x, y); rest(ms); send(view, MotionEvent.ACTION_UP, x, y); rest(200) }
    private fun move(view: View, x: Float, y: Float, dx: Float, dy: Float) {
        send(view, MotionEvent.ACTION_DOWN, x, y)
        for (i in 1..8) { later(16); send(view, MotionEvent.ACTION_MOVE, x + dx * i / 8, y + dy * i / 8) }
    }

    private fun turn(view: View, clicks: Int) = repeat(Math.abs(clicks)) {
        val pointer = MotionEvent.PointerProperties().apply { id = 0 }
        val at = MotionEvent.PointerCoords().apply { setAxisValue(MotionEvent.AXIS_SCROLL, if (clicks > 0) -1f else 1f) }
        val t = SystemClock.uptimeMillis()
        view.dispatchGenericMotionEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_SCROLL, 1, arrayOf(pointer), arrayOf(at), 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_ROTARY_ENCODER, 0))
        later(20)
    }

    /** With the widget pictures of the phone's tests, which the build keeps to look at. */
    private fun picture(view: View, name: String) {
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap).apply { drawColor(android.graphics.Color.BLACK) })
        File("../app/build/widget-shots").apply { mkdirs() }.resolve("watch-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun content(activity: Activity) = (activity.findViewById<View>(android.R.id.content) as ViewGroup).getChildAt(0)

    /** Every word that shows on the screen, with its place there. */
    private fun words(view: View): List<Pair<String, android.graphics.Rect>> {
        val out = ArrayList<Pair<String, android.graphics.Rect>>()
        fun walk(node: SemanticsNode) {
            val at = node.boundsInWindow
            val said = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } + node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            if (at.width > 0 && at.height > 0) said.forEach { out += it to android.graphics.Rect(at.left.toInt(), at.top.toInt(), at.right.toInt(), at.bottom.toInt()) }
            node.children.forEach(::walk)
        }
        walk(((view as ViewGroup).getChildAt(0) as RootForTest).semanticsOwner.unmergedRootSemanticsNode)
        return out
    }

    @Test fun aTickNeedsAHeldFingerAndSoDoesTakingItBack() {
        DialStore.keepAgenda(context, zip(agenda().render()))
        val activity = Robolectric.buildActivity(TodoActivity::class.java).kept().setup()
        val screen = content(activity.get())
        later(200)
        picture(screen, "list")
        val x = screen.width * .6f
        // The first row, under the title and the head.
        val y = words(screen).first { it.first == "ส่งใบเบิกค่าอบรม" }.second.exactCenterY()
        fun opened() = shadowOf(activity.get()).nextStartedActivity
        hold(screen, x, y, 300)
        assertEquals("a short press opens", "t0", opened()?.getStringExtra(ItemActivity.ID))
        assertEquals(emptyList<String>(), done())
        // A scroll or a slow swipe back is neither a tick nor a tap.
        move(screen, x, y, 0f, -60f); rest(1200); send(screen, MotionEvent.ACTION_UP, x, y - 60); later(300)
        move(screen, x, y - 60, 0f, 200f); send(screen, MotionEvent.ACTION_UP, x, y + 140); later(1500)
        move(screen, x, y, 60f, 0f); rest(1200); send(screen, MotionEvent.ACTION_UP, x + 60, y); later(300)
        assertEquals(emptyList<String>(), done())
        assertNull(opened())
        hold(screen, x, y)
        assertEquals(listOf("t0"), done())
        assertNull("the finger that ticked opens nothing", opened())
        picture(screen, "list-done")
        tap(screen, x, y)
        assertEquals("a tap does not take it back", listOf("t0"), done())
        assertEquals("t0", opened()?.getStringExtra(ItemActivity.ID))
        hold(screen, x, y)
        assertEquals(emptyList<String>(), done())
    }

    @Test fun theDetailsSayAllAndTickOnlyWhenHeld() {
        DialStore.keepAgenda(context, zip(agenda().render()))
        val activity = Robolectric.buildActivity(ItemActivity::class.java, ItemActivity.of(context, "t0")).kept().setup()
        val screen = content(activity.get())
        later(200)
        picture(screen, "details")
        // Read on the way to the end, as the details are longer than the screen.
        val said = words(screen).mapTo(HashSet()) { it.first }
        repeat(6) { move(screen, 225f, 350f, 0f, -150f); send(screen, MotionEvent.ACTION_UP, 225f, 200f); later(1000); words(screen).mapTo(said) { it.first } }
        listOf("ส่งใบเบิกค่าอบรม", "ใช้ใบเสร็จตัวจริง 2 ใบ\nส่งที่ห้องธุรการ ชั้น 3 ก่อนเที่ยง", "ก้าวถัดไป", "ถ่ายสำเนาใบเสร็จ", "○ เช็กยอด\n✓ ขอใบเสร็จ").forEach { assertTrue("$it in $said", it in said) }
        // Another one from the widget while this was left open.
        activity.newIntent(ItemActivity.of(context, "t2")); later(200)
        picture(screen, "details-other")
        val other = words(screen).map { it.first }
        assertTrue("$other", "จองตั๋วรถไฟ" in other && "ส่งใบเบิกค่าอบรม" !in other)
        activity.newIntent(ItemActivity.of(context, "t0")); later(200)
        // To the end, where the button is.
        repeat(6) { move(screen, 225f, 350f, 0f, -250f); send(screen, MotionEvent.ACTION_UP, 225f, 100f); later(1000) }
        picture(screen, "details-end")
        val button = words(screen).first { it.first == "กดค้างเพื่อเสร็จ" }.second
        tap(screen, button.exactCenterX(), button.exactCenterY())
        assertEquals(emptyList<String>(), done())
        hold(screen, button.exactCenterX(), button.exactCenterY())
        assertEquals(listOf("t0"), done())
        // Changed on the phone meanwhile: what was read stays, and it says so.
        DialStore.keepAgenda(context, zip(agenda().let { a -> a.copy(items = a.items.drop(1), heard = Long.MAX_VALUE - 9) }.render()))
        later(300)
        val now = words(screen).map { it.first }
        assertTrue("$now", "เปลี่ยนไปแล้วบนมือถือ" in now && "สูง" in now && "กดค้างเพื่อเสร็จ" !in now && "รอส่งถึงมือถือ" !in now)
        picture(screen, "details-gone")
    }

    @Test fun theWeekGoesByDayAndByWeek() {
        DialStore.keepAgenda(context, zip(agenda().render()))
        val activity = Robolectric.buildActivity(WeekActivity::class.java).kept().setup()
        val screen = content(activity.get())
        later(300)
        picture(screen, "week")
        fun has(title: String) = words(screen).any { it.first == title }
        assertTrue(has("จองตั๋วรถไฟ"))
        assertFalse(has("หมอฟัน"))
        turn(screen, 1); later(800)
        assertTrue(has("หมอฟัน"))
        assertFalse(has("จองตั๋วรถไฟ"))
        picture(screen, "week-next")
        turn(screen, -1); later(800)
        assertTrue(has("จองตั๋วรถไฟ"))
        // A month on, over several weeks.
        turn(screen, 32); later(1500)
        assertTrue(has("ตรวจสุขภาพ"))
        turn(screen, -32); later(1500)
        assertTrue(has("จองตั๋วรถไฟ"))
        // A swipe along the days is a week on, and never past the last day known.
        move(screen, 400f, 85f, -330f, 0f); send(screen, MotionEvent.ACTION_UP, 70f, 85f); later(1500)
        turn(screen, 13); later(1500)
        assertTrue("20 days on", has("ส่งบทความ"))
        // So is a slow one that is let go standing still, past the middle.
        turn(screen, -13); later(1500)
        move(screen, 400f, 85f, -300f, 0f); later(500); send(screen, MotionEvent.ACTION_UP, 100f, 85f); later(1500)
        turn(screen, 6); later(1500)
        assertTrue("20 days on, slowly", has("ส่งบทความ"))
        turn(screen, 200); later(2000)
        assertTrue(has("ว่าง ไม่มีงานหรือนัด"))
    }

    @Test fun aWeekStartsOnSunday() {
        val saturday = LocalDate.of(2026, 12, 26).toEpochDay().toInt()
        assertEquals(LocalDate.of(2026, 12, 20).toEpochDay().toInt(), sunday(saturday))
        assertEquals(saturday + 1, sunday(saturday + 1))
    }

    @Test fun aTickStaysUntilBothOfThePhonesMessagesKnowOfIt() {
        val day = today
        val plan = WatchDial.Plan(day - 7, day + 31, todos = listOf(WatchTodo.Todo("t0", "ส่งใบเบิกค่าอบรม", listOf(WatchTodo.Run(day, day + 9, 2)))))
        DialStore.keep(context, zip(plan.render()))
        DialStore.keepAgenda(context, zip(agenda().render()))
        DialStore.tick(context, view().rows.first().todo, true)
        assertEquals(listOf("t0"), done())
        // The face's message is first, and the list still has the task open.
        DialStore.keep(context, zip(plan.copy(todos = emptyList(), heard = Long.MAX_VALUE - 9).render()))
        assertEquals(listOf("t0"), done())
        DialStore.keepAgenda(context, zip(agenda().let { a -> a.copy(items = a.items.map { if (it.id == "t0") it.copy(doneOn = day) else it }, heard = Long.MAX_VALUE - 9) }.render()))
        assertEquals(listOf("t0"), done())
        assertFalse(view().waiting)
        // The phone could not write it: the row is open again and says so, and the next tick counts.
        DialStore.keepAgenda(context, zip(agenda().copy(heard = Long.MAX_VALUE - 8, refused = listOf("t0")).render()))
        assertEquals(emptyList<String>(), done())
        assertTrue(view().rows.first { it.item.id == "t0" }.refused)
        DialStore.tick(context, view().rows.first { it.item.id == "t0" }.todo, true)
        assertEquals(listOf("t0"), done())
    }

    @Test fun whatWasTappedOnTheDialHasItsCountdownAndBelowItTheDetails() {
        val noon = LocalDate.now().atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val meeting = WatchAgenda.Item("m", "ประชุม", start = noon, end = noon + 3_600_000, lines = listOf(line("ห้อง 2", "สถานที่"), line("เอาแฟ้มสีฟ้าไปด้วย", "รายละเอียด")))
        DialStore.keepAgenda(context, zip(agenda().let { a -> a.copy(items = a.items + meeting + meeting.copy(id = "n", title = "ว่างเปล่า", lines = emptyList())) }.render()))
        val event = Event("ประชุม", today * DialBook.DAY + 720, today * DialBook.DAY + 780, 0xFF9A3FC0.toInt(), place = "ห้อง 2")
        val activity = Robolectric.buildActivity(EventActivity::class.java, EventActivity.of(context, event)).kept().setup()
        val screen = content(activity.get())
        later(200)
        picture(screen, "event")
        assertTrue("${words(screen)}", words(screen).any { it.first.startsWith("ประชุม, 12:00 - 13:00, ห้อง 2, ") })
        repeat(3) { move(screen, 225f, 350f, 0f, -250f); send(screen, MotionEvent.ACTION_UP, 225f, 100f); later(1000) }
        picture(screen, "event-details")
        val said = words(screen).map { it.first }
        assertTrue("$said", "เอาแฟ้มสีฟ้าไปด้วย" in said && "กดค้างเพื่อเสร็จ" !in said)
        // Another one, with nothing written on it, tapped while this one was left open.
        activity.newIntent(EventActivity.of(context, event.copy(title = "ว่างเปล่า", place = ""))); later(200)
        picture(screen, "event-bare")
        assertTrue("${words(screen)}", words(screen).single().first.startsWith("ว่างเปล่า, 12:00 - 13:00, "))
        tap(screen, 225f, 225f)
        assertTrue("a tap goes back to the dial", activity.get().isFinishing)
    }

    @Test fun thePartnersDayAsksAndTellsAndAnAnswerIsATap() {
        val noon = LocalDate.now().atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val entries = listOf(WatchFree.Entry("อบรมออนไลน์", ask = true), WatchFree.Entry("ทำงานร้านยา", noon, noon + 5_400_000, "สาขาท่าพระ"))
        DialStore.keep(context, zip(WatchDial.Plan(today - 7, today + 31, open = listOf(WatchFree.Day(today, entries = entries))).render()))
        val activity = Robolectric.buildActivity(PartnerActivity::class.java, PartnerActivity.of(context, today.toLong())).kept().setup()
        val screen = content(activity.get())
        later(200)
        picture(screen, "partner")
        fun at(text: String) = words(screen).firstOrNull { it.first == text }?.second
        assertNotNull(at("แฟน วันนี้"))
        val yes = at("ใช่ ไม่ว่าง")!!
        tap(screen, yes.exactCenterX(), yes.exactCenterY())
        picture(screen, "partner-answered")
        val said = words(screen).map { it.first }
        assertTrue("$said", "ใช่ ไม่ว่าง" !in said && "ทั้งวัน ไม่ว่าง" in said && "12:00 ถึง 13:30" in said && "สาขาท่าพระ" in said)
        // A day the phone told nothing of.
        activity.newIntent(PartnerActivity.of(context, today + 1L)); later(200)
        assertNotNull(at("รอข้อมูลจากมือถือ"))
    }

    private fun texts(view: View): List<TextView> = if (view is ViewGroup) (0 until view.childCount).flatMap { texts(view.getChildAt(it)) } else listOfNotNull(view as? TextView)

    private fun tile(name: String, shown: WatchAgenda.View?): Pair<Activity, FrameLayout> {
        val activity = Robolectric.buildActivity(Activity::class.java).kept().setup().get()
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val done = TileRenderer(activity, { it.run() }, {}).inflateAsync(Layout.fromLayoutElement(AgendaTile.layout(context.packageName, shown)), Resources.Builder().setVersion("0").build(), parent)
        val end = System.nanoTime() + 5_000_000_000
        while (!done.isDone && System.nanoTime() < end) { Thread.sleep(10); later(10) }
        done.get(1, TimeUnit.SECONDS)
        parent.measure(View.MeasureSpec.makeMeasureSpec(454, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(454, View.MeasureSpec.EXACTLY))
        parent.layout(0, 0, 454, 454)
        picture(parent, name)
        return activity to parent
    }

    @Test fun theWidgetHasTwoRowsAndOnlyOpens() {
        DialStore.keepAgenda(context, zip(agenda().render()))
        val (activity, tile) = tile("tile", view())
        assertEquals(listOf("ต่อไป", "จองตั๋วรถไฟ", "วันนี้", "ส่งใบเบิกค่าอบรม", "เลย 2 วัน", "ทั้งหมด 8"), texts(tile).map { it.text.toString() })
        fun press(text: String): android.content.Intent? {
            var at: View? = texts(tile).first { it.text.toString() == text }
            while (at != null && !at.hasOnClickListeners()) at = at.parent as? View
            assertNotNull("$text can be tapped", at)
            assertFalse("nothing in it takes a held finger", at!!.isLongClickable)
            at.performClick()
            later(100)
            return shadowOf(activity).nextStartedActivity ?: shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        }
        assertEquals("t2", press("จองตั๋วรถไฟ")?.getStringExtra(ItemActivity.ID))
        assertEquals("t0", press("เลย 2 วัน")?.getStringExtra(ItemActivity.ID))
        assertEquals(TodoActivity::class.java.name, press("ทั้งหมด 8")?.component?.className)
        assertEquals(emptyList<String>(), done())
    }

    @Test fun theWidgetSaysWhenThereIsNothing() {
        assertTrue(texts(tile("tile-none", null).second).any { "อัปเดต Omni บนมือถือ" in it.text })
        DialStore.keepAgenda(context, zip(WatchAgenda.Agenda(today - 7, today + 92).render()))
        assertTrue(texts(tile("tile-done", view()).second).any { it.text.toString() == "เสร็จหมดแล้ว" })
    }
}
