package app.omnitask.data

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.omnitask.drive.DriveEntry
import app.omnitask.drive.DriveFiles
import app.omnitask.drive.DriveHttpError
import app.omnitask.drive.DriveRest
import app.omnitask.drive.DriveUnavailable
import app.omnitask.drive.OmniDrive
import app.omnitask.drive.DriveChanges
import app.omnitask.drive.Versioned
import app.omnitask.drive.Written
import kotlinx.datetime.LocalDate
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * With Drive connected, the files of the Omni folder are read and written on Drive (a stand-in here) and every
 * other note stays on the picked folder. The picked folder has no provider in this test, so it reads as empty.
 */
@RunWith(AndroidJUnit4::class)
class DriveRoutingTest {

    /** Drive in memory, with a switch for no network. */
    private class MemoryDrive : DriveFiles {
        class Node(val id: String, val name: String, val folder: Boolean, val parent: String, var text: String = "", var version: Int = 1, var trashed: Boolean = false)

        val nodes = LinkedHashMap<String, Node>()
        var offline = false

        fun folder(name: String, parent: String) = add(Node("d${nodes.size}", name, true, parent))
        fun file(name: String, parent: String, text: String) = add(Node("f${nodes.size}", name, false, parent, text))
        private fun add(n: Node): String = n.id.also { nodes[it] = n }
        fun text(parent: String, name: String) = nodes.values.firstOrNull { it.parent == parent && it.name == name && !it.trashed }?.text

        private fun up() { if (offline) throw DriveUnavailable(message = "offline") }
        private fun node(id: String) = nodes[id]?.takeIf { !it.trashed } ?: throw DriveHttpError(404, "gone")
        private fun entry(n: Node) = DriveEntry(n.id, n.name, if (n.folder) DriveRest.FOLDER else "text/markdown", listOf(n.parent), n.version.toString())

        override fun findFolders(name: String) = run { up(); nodes.values.filter { it.folder && it.name == name }.map(::entry) }
        override fun childrenOfMany(parentIds: List<String>) = run { up(); nodes.values.filter { !it.trashed && it.parent in parentIds }.map(::entry) }
        override fun get(id: String) = run { up(); entry(node(id)) }
        override fun read(id: String) = run { up(); node(id).let { Versioned(it.text, it.version.toString()) } }
        override fun version(id: String) = run { up(); node(id).version.toString() }
        override fun write(id: String, text: String, mimeType: String) = run { up(); node(id).let { it.text = text; it.version++; Written(it.version.toString()) } }
        override fun create(parentId: String, name: String, mimeType: String, text: String) = run { up(); entry(nodes.getValue(file(name, parentId, text))) }
        override fun createFolder(parentId: String, name: String) = run { up(); folder(name, parentId) }
        override fun trash(id: String) { up(); node(id).trashed = true }
        // No revision history and no change log here: the store then checks nothing after a write and walks the folder on every read.
        override fun revisionBefore(id: String, revision: String): String? = null
        override fun readRevision(id: String, revision: String): String = throw DriveHttpError(404, "no history")
        override fun startPageToken() = run { up(); "0" }
        override fun changes(token: String): DriveChanges = run { up(); throw DriveHttpError(400, "no log") }
    }

    private val context: Context get() = ApplicationProvider.getApplicationContext<Application>()
    private val prefs get() = context.getSharedPreferences("omnitask", Context.MODE_PRIVATE)
    private val vault = Uri.parse("content://app.omnitask.test.documents/tree/vault")
    private val drive = MemoryDrive()
    private lateinit var omni: String
    private val today = LocalDate(2026, 10, 10)

    @Before
    fun before() {
        val root = drive.folder("Vault", "root")
        omni = drive.folder("Omni", drive.folder("หลังบ้าน", drive.folder("📁 Folder", root)))
        drive.file("Omni note.md", omni, "- [ ] a\n- [x] b ✅ 2026-10-01\n")
        prefs.edit().putBoolean(DriveLink.KEY_ON, true).commit()
        DriveLink.useForTest(OmniDrive(drive, null) {}.also { it.connect(omni) })
    }

    @After
    fun after() {
        prefs.edit().remove(DriveLink.KEY_ON).commit()
        DriveLink.useForTest(null)
    }

    @Test
    fun tasksComeFromDriveAndTicksGoBack() {
        val repo = VaultRepository(context)
        val snap = repo.load(vault)
        val a = snap.tasks.first { it.title == "a" }
        check(a.fileUri.startsWith(VaultRepository.DRIVE_URI)) { a.fileUri }
        check(a.filePath == VaultText.TASK_FILE) { a.filePath }
        check(snap.drive?.online == true)
        repo.rewriteLine(a) { TaskLine.setDone(it, true, today) }
        check(drive.text(omni, "Omni note.md") == "- [x] a ✅ 2026-10-10\n- [x] b ✅ 2026-10-01\n") { drive.text(omni, "Omni note.md")!! }
    }

    /** Ticks sent by the watch ([app.omnitask.notify.TicksFromWatch]) end up in the note, and go again when taken back. */
    @Test
    fun aTickOnTheWatchIsWrittenInTheNoteAndTakenBack() {
        val day = LocalDate.fromEpochDays(java.time.LocalDate.now().toEpochDay().toInt())
        val before = "- [ ] ส่งใบเบิก #งาน ⏫ 📅 $day\n    - รายละเอียด\n- [ ] กินยา 🔁 every day 📅 $day\n    - [x] ย่อย\n"
        val note = drive.nodes.values.first { it.name == "Omni note.md" }
        note.text = before
        note.version++
        val repo = VaultRepository(context)
        val read = { repo.load(vault).tasks }
        fun plan() = app.omnitask.notify.TicksFromWatch.kept(context).let {
            app.omnitask.model.WatchDial.Plan(0, 99999, todos = app.omnitask.model.WatchTodo.list(read(), it.written, day, LocalDate.fromEpochDays(day.toEpochDays() + 5)), heard = it.heard, refused = it.refused)
        }
        fun rows() = app.omnitask.model.WatchTodo.rows(plan(), emptyList(), day.toEpochDays())
        fun send(row: app.omnitask.model.WatchTodo.Row, done: Boolean) {
            val ticks = app.omnitask.model.WatchTodo.ticked(plan(), emptyList(), row, done, day.toEpochDays(), 1)
            app.omnitask.notify.TicksFromWatch.keep(context, app.omnitask.model.WatchTodo.render(ticks))
            app.omnitask.notify.TicksFromWatch.work(context, read)
        }
        check(rows().map { it.title } == listOf("กินยา", "ส่งใบเบิก")) { rows().toString() }
        rows().forEach { send(it, true) }
        val next = LocalDate.fromEpochDays(day.toEpochDays() + 1)
        val after = "- [x] ส่งใบเบิก #งาน ⏫ 📅 $day ✅ $day\n    - รายละเอียด\n- [ ] กินยา 🔁 every day 📅 $next\n    - [ ] ย่อย\n"
        check(drive.text(omni, "Omni note.md") == after) { drive.text(omni, "Omni note.md")!! }
        check(rows().all { it.done } && rows().size == 2) { rows().toString() }
        check(RecurHistory.all(context)["กินยา"] == listOf(day))
        check(BehaviorLog.waiting(context).size == 2)
        rows().forEach { send(it, false) }
        check(drive.text(omni, "Omni note.md") == before) { drive.text(omni, "Omni note.md")!! }
        check(rows().none { it.done || it.refused }) { rows().toString() }
        check(RecurHistory.all(context)["กินยา"].isNullOrEmpty())
        // Ticked yesterday with the phone out of reach: yesterday's round, and today's stays to do.
        val yesterday = LocalDate.fromEpochDays(day.toEpochDays() - 1)
        note.text = "- [ ] กินยา 🔁 every day 📅 $yesterday\n- [ ] ส่ง 📅 $yesterday\n"
        note.version++
        val late = app.omnitask.model.WatchTodo.list(read(), emptyList(), yesterday, day).filter { t -> t.runs.any { it.first == yesterday.toEpochDays() } }
        val at = app.omnitask.notify.TicksFromWatch.kept(context).heard
        app.omnitask.notify.TicksFromWatch.keep(context, app.omnitask.model.WatchTodo.render(late.distinctBy { it.title }.mapIndexed { i, t -> app.omnitask.model.WatchTodo.Tick(t.id, true, at + 1 + i, t.title, yesterday.toEpochDays(), 0) }))
        app.omnitask.notify.TicksFromWatch.work(context, read)
        check(drive.text(omni, "Omni note.md") == "- [ ] กินยา 🔁 every day 📅 $day\n- [x] ส่ง 📅 $yesterday ✅ $yesterday\n") { drive.text(omni, "Omni note.md")!! }
        // Notes that cannot be read: the tick waits, and nothing is redrawn to come back at once.
        val waiting = app.omnitask.notify.TicksFromWatch.kept(context).heard
        app.omnitask.notify.TicksFromWatch.keep(context, app.omnitask.model.WatchTodo.render(listOf(app.omnitask.model.WatchTodo.Tick("x", true, waiting + 9, "x", day.toEpochDays(), 0))))
        var reads = 0
        app.omnitask.notify.TicksFromWatch.work(context, { reads++; error("no notes") }) { error("redrawn") }
        check(reads == 1 && app.omnitask.notify.TicksFromWatch.kept(context).heard == waiting)
        app.omnitask.notify.TicksFromWatch.keep(context, null)
    }

    /** Answers to the deck of unfinished work ([app.omnitask.notify.NagAlarm.work]) end up in the note, each once. */
    @Test
    fun answersToTheDeckAreWrittenInTheNote() {
        val day = LocalDate.fromEpochDays(java.time.LocalDate.now().toEpochDay().toInt())
        fun ago(n: Int) = LocalDate.fromEpochDays(day.toEpochDays() - n)
        val note = drive.nodes.values.first { it.name == "Omni note.md" }
        fun put(text: String) { note.text = text; note.version++ }
        fun text() = drive.text(omni, "Omni note.md")!!
        val repo = VaultRepository(context)
        val read = { repo.load(vault).tasks }
        val store = app.omnitask.notify.NagStore
        fun deck(id: String, test: Boolean = false) = app.omnitask.model.NagDeck.build(id, 1, day, read(), emptyList(), rings = false, test = test) { false }
            .also { d -> store.change(context) { app.omnitask.model.NagKept(deck = d) } }
        fun say(title: String, answer: app.omnitask.model.NagDeck.Answer) = store.change(context) { k ->
            val card = k.deck!!.cards.first { it.title == title }
            k.say(k.deck!!.id, card.id, answer, day.toEpochDays(), System.currentTimeMillis())
        }
        val work = { app.omnitask.notify.NagAlarm.work(context, read) }

        put("- [ ] จ่ายบิล ⏫ 📅 ${ago(5)}\n    - รายละเอียด\n- [ ] อ่านบทความ ⏳ ${ago(3)}\n- [ ] รดน้ำ 🔁 every day 📅 ${ago(2)}\n- [ ] ทิ้งได้ 📅 ${ago(1)}\n- [ ] ไม่มีวัน\n")
        deck("1")
        say("จ่ายบิล", app.omnitask.model.NagDeck.Answer.TODAY)
        say("อ่านบทความ", app.omnitask.model.NagDeck.Answer.TODAY)
        say("รดน้ำ", app.omnitask.model.NagDeck.Answer.DROP)
        say("ทิ้งได้", app.omnitask.model.NagDeck.Answer.DROP)
        say("ไม่มีวัน", app.omnitask.model.NagDeck.Answer.TODAY)
        work()
        val next = LocalDate.fromEpochDays(day.toEpochDays() + 1)
        val after = "- [ ] จ่ายบิล ⏫ 📅 $day\n    - รายละเอียด\n- [ ] อ่านบทความ ⏳ $day\n- [ ] รดน้ำ 🔁 every day 📅 $next\n- [-] ทิ้งได้ 📅 ${ago(1)} ❌ $day\n- [ ] ไม่มีวัน 📅 $day\n"
        check(text() == after) { text() }
        check(store.kept(context).outbox.isEmpty())
        work()
        check(text() == after) { text() }

        // Lines moved down are still found; one ticked since the card was made stays as it is.
        put("- [ ] ก 📅 ${ago(2)}\n- [ ] ข 📅 ${ago(1)}\n")
        deck("2")
        say("ก", app.omnitask.model.NagDeck.Answer.TODAY)
        say("ข", app.omnitask.model.NagDeck.Answer.TODAY)
        put("- [ ] ใหม่\n- [x] ก 📅 ${ago(2)} ✅ $day\n- [ ] ข 📅 ${ago(1)}\n")
        work()
        check(text() == "- [ ] ใหม่\n- [x] ก 📅 ${ago(2)} ✅ $day\n- [ ] ข 📅 $day\n") { text() }

        // Notes that cannot be read: the answer waits and is written later.
        put("- [ ] ค 📅 ${ago(1)}\n")
        deck("3")
        say("ค", app.omnitask.model.NagDeck.Answer.TODAY)
        app.omnitask.notify.NagAlarm.work(context) { error("no notes") }
        check(store.kept(context).run { failed && outbox.size == 1 })
        work()
        check(text() == "- [ ] ค 📅 $day\n" && store.kept(context).run { !failed && outbox.isEmpty() }) { text() }

        // The note would not open this once: its tasks are not taken for gone.
        put("- [ ] จ 📅 ${ago(1)}\n")
        deck("3b")
        say("จ", app.omnitask.model.NagDeck.Answer.TODAY)
        app.omnitask.notify.NagAlarm.work(context) { emptyList() }
        check(store.kept(context).outbox.size == 1)
        work()
        check(text() == "- [ ] จ 📅 $day\n") { text() }

        // A try writes nothing.
        put("- [ ] ง 📅 ${ago(1)}\n")
        deck("4", test = true)
        say("ง", app.omnitask.model.NagDeck.Answer.TODAY)
        work()
        check(text() == "- [ ] ง 📅 ${ago(1)}\n") { text() }
        store.change(context) { app.omnitask.model.NagKept() }
    }

    @Test
    fun anEditedNoteReadsBackWithoutLoadingTheVault() {
        val repo = VaultRepository(context)
        val a = repo.load(vault).tasks.first { it.title == "a" }
        repo.addSubtask(a, "- [ ] a1")
        repo.setDescription(a, "why")
        // Only that note is read again, and its tasks come out as the whole load makes them (lines moved by the new ones included).
        val back = repo.loadNote(a)!!
        val whole = repo.load(vault).tasks.filter { it.fileUri == a.fileUri }
        check(back.map { it.key to it.raw } == whole.map { it.key to it.raw }) { "$back != $whole" }
        check(back.map { it.title } == listOf("a", "a1", "b")) { back.map { it.title }.toString() }
        check(back.first { it.title == "a1" }.parent == back.first { it.title == "a" }.key)
        // Offline the cached text answers, the same as a full load does.
        drive.offline = true
        check(repo.loadNote(a)!!.size == 3)
    }

    @Test
    fun addArchiveAndUndoUseDrive() {
        val repo = VaultRepository(context)
        repo.appendLine(vault, VaultRepository.TASK_FILE, "- [ ] c")
        check(drive.text(omni, "Omni note.md")!!.contains("- [ ] c"))
        val b = repo.load(vault).tasks.first { it.title == "b" }
        val cut = repo.archiveTask(vault, b, today)
        check(!drive.text(omni, "Omni note.md")!!.contains("- [x] b"))
        check(drive.text(omni, "Omni note Archive.md")!!.contains("- [x] b ✅ 2026-10-01"))
        repo.unarchive(vault, cut)
        check(drive.text(omni, "Omni note.md")!!.contains("- [x] b"))
        check(!drive.text(omni, "Omni note Archive.md")!!.contains("- [x] b"))
    }

    @Test
    fun otherOmniFilesAreOnDriveToo() {
        val repo = VaultRepository(context)
        repo.writePath(vault, SettingsSync.PATH, "{}")
        check(drive.text(omni, "omni-settings.json") == "{}")
        check(repo.readPath(vault, SettingsSync.PATH) == "{}")
        repo.writePath(vault, "${VaultText.OMNI_DIR}/Notes/idea.md", "# idea\n")
        val notes = drive.nodes.values.first { it.folder && it.name == "Notes" }
        check(drive.text(notes.id, "idea.md") == "# idea\n")
        repo.load(vault)
        check("omni-settings.json" in repo.namesIn(vault, VaultText.OMNI_DIR))
    }

    @Test
    fun offlineTicksWaitAndGoUpLater() {
        val repo = VaultRepository(context)
        val a = repo.load(vault).tasks.first { it.title == "a" }
        drive.offline = true
        repo.rewriteLine(a) { TaskLine.setDone(it, true, today) }
        val away = repo.load(vault)
        check(away.drive?.online == false)
        check(away.drive?.pending == 1)
        check(away.tasks.first { it.title == "a" }.raw.startsWith("- [x] a"))
        drive.offline = false
        val back = repo.load(vault)
        check(back.drive?.pending == 0)
        check(drive.text(omni, "Omni note.md")!!.startsWith("- [x] a ✅ 2026-10-10"))
    }

    @Test
    fun theSweepWaitsForDrive() {
        val repo = VaultRepository(context)
        repo.load(vault)
        drive.offline = true
        check(repo.sweepDone(vault, LocalDate(2026, 10, 5), today) { false }.isEmpty())
        drive.offline = false
        check(repo.sweepDone(vault, LocalDate(2026, 10, 5), today) { false } == listOf("b"))
        check(drive.text(omni, "Omni note Archive.md")!!.contains("- [x] b"))
    }

    @Test
    fun withoutDriveNothingGoesThere() {
        prefs.edit().putBoolean(DriveLink.KEY_ON, false).commit()
        val repo = VaultRepository(context)
        check(repo.load(vault).drive == null)
        check(repo.load(vault).tasks.isEmpty())
    }
}
