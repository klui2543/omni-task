package app.omnitask.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import app.omnitask.drive.DriveUnavailable
import app.omnitask.drive.LostEdit
import app.omnitask.drive.OmniDrive
import app.omnitask.drive.sameName
import app.omnitask.model.OmniList
import app.omnitask.model.Recurrence
import app.omnitask.model.SecretaryBook
import app.omnitask.model.Task
import kotlinx.datetime.LocalDate
import app.omnitask.model.tr
import app.omnitask.time.*

/**
 * Reads and writes task lines in the vault folder the user picked through the system folder picker. Once the owner
 * connects Google Drive ([DriveLink]), the files of the Omni folder are read and written on Drive instead, and their
 * tasks carry a `omni-drive:` file URI.
 */
class VaultRepository(private val context: Context) {

    /** A local note; [stamp] is its time and size as the phone gives them ("time:size"), null when it gives none. */
    private class MdFile(val uri: Uri, val path: String, val stamp: String? = null)

    class ConflictException : Exception()

    /**
     * Tasks only, without the items of list notes (reminders, widgets and the views never want those). With
     * [maxAgeMs], a read of Drive made less than that long ago is used again (see [OmniDrive.refresh]).
     */
    fun loadTasks(treeUri: Uri, maxAgeMs: Long = 0): List<Task> = load(treeUri, maxAgeMs).tasks.filter { it.list == null }

    /** Tasks plus the path of every note in the vault (for linking notes to tasks). */
    class Snapshot(
        val tasks: List<Task>,
        val notePaths: List<String>,
        val lists: List<OmniList> = emptyList(),
        /** Copies a sync app left after a clash, which are not read (see [VaultText.isConflictCopy]). */
        val conflicts: List<String> = emptyList(),
        /** With Drive connected: how the Omni folder was read this time; null when Drive is not in use. */
        val drive: DriveStatus? = null,
    )

    /** How the last read of the Omni folder on Drive went. */
    class DriveStatus(
        val online: Boolean,
        /** Google wants the owner to sign in again before Drive can be reached. */
        val signIn: Boolean,
        /** Files with edits made while Drive was out of reach, not sent yet. */
        val pending: Int,
        /** Lines that clashed with a change made elsewhere since the last load (Drive's version was kept), to tell once. */
        val lost: List<String>,
        /** When Drive was last read (epoch milliseconds), 0 before the first time. */
        val lastSync: Long,
        /** Every clash still kept, newest first, for Settings to put back or let go. */
        val kept: List<LostEdit> = emptyList(),
    )

    /**
     * [load] with [keep]: the notes that hold tasks or a list are also written to a copy in the app's own storage,
     * which [cached] reads at the next start so the tasks show at once while the vault is read again (owner,
     * 2026-12-21: "the app load data very slow").
     */
    fun load(treeUri: Uri, maxAgeMs: Long = 0, keep: Boolean = false): Snapshot {
        val drive = DriveLink.isOn(context)
        // With Drive connected, the phone's own copy of the Omni folder is left alone: Drive has the live one.
        val all = listMarkdown(treeUri).let { files -> if (drive) files.filter { omniPath(it.path) == null } else files }
        val local = all.map { f -> Note(f.uri.toString(), f.path, f.stamp) { textOf(f) } }
        var status: DriveStatus? = null
        val remote = if (!drive) emptyList() else DriveLink.use(context) { store ->
            val listing = store.refresh(maxAgeMs)
            val lost = store.takeLost().flatMap { it.lines }
            status = DriveStatus(listing.online, (listing.problem as? DriveUnavailable)?.signIn == true, store.pendingPaths.size, lost, store.state.lastSync, store.lost)
            listing.texts.filterKeys { it.endsWith(".md", ignoreCase = true) }.map { (path, text) -> Note(DRIVE_URI + path, "${VaultText.OMNI_DIR}/$path", null) { text } }
        }
        val (conflicts, files) = (local + remote).partition { VaultText.isConflictCopy(it.path) }
        val snap = read(files, conflicts.map { it.path }, status)
        if (keep) runCatching { writeCache(files, snap) }.onFailure { android.util.Log.w("VaultRepository", "tasks copy not written", it) }
        return snap
    }

    /**
     * A local note's text, read again only when the phone says it changed (its time and size): the vault has well
     * over a thousand notes and tasks sit in a handful, and reading every note at every return to the app took
     * seconds on the owner's phone. A note with no task and no list keeps only "", which reads the same.
     */
    private fun textOf(f: MdFile): String {
        val key = f.uri.toString()
        if (f.stamp != null) synchronized(known) { known[key] }?.let { (stamp, text) -> if (stamp == f.stamp) return text }
        // A note the phone would not open reads as "" this time only: it is not kept, so the next load tries again.
        val text = context.contentResolver.openInputStream(f.uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: return ""
        if (f.stamp != null) synchronized(known) { known[key] = f.stamp to slim(key, f.path, text) }
        return text
    }

    /** [text], or "" when it holds no task and is not a list note. */
    private fun slim(uri: String, path: String, text: String) =
        if (OmniList.parse(path, text) == null && VaultText.parseFile(uri, path, text).isEmpty()) "" else text

    /**
     * The tasks of the last [load] with keep, read from the app's own copy without the vault, or null when there is
     * none. It also tells [textOf] which notes it need not read again.
     */
    fun cached(): Snapshot? = runCatching {
        val file = android.util.AtomicFile(cacheFile())
        // The copy's first version (before AtomicFile) could leave this behind.
        java.io.File(context.filesDir, "vault-cache.json.tmp").delete()
        val bytes = synchronized(cacheLock) { if (file.baseFile.exists()) file.readFully() else null } ?: return null
        val json = org.json.JSONObject(String(bytes, Charsets.UTF_8))
        val notes = json.getJSONArray("notes").let { a ->
            (0 until a.length()).map { i -> a.getJSONObject(i).let { o -> Note(o.getString("uri"), o.getString("path"), o.optString("stamp").ifEmpty { null }) { o.getString("text") } } }
        }
        val paths = json.getJSONArray("paths").let { a -> (0 until a.length()).map { a.getString(it) } }
        // Copies before version 2 could list notes as empty that were skipped or would not open: not trusted.
        val empty = json.optJSONObject("empty")?.takeIf { json.optInt("v") >= 2 }
        synchronized(known) {
            empty?.keys()?.forEach { uri -> if (uri !in known) known[uri] = empty.getString(uri) to "" }
            notes.forEach { n -> if (n.stamp != null && n.uri !in known) known[n.uri] = n.stamp to n.text }
        }
        read(notes, emptyList(), null).let { Snapshot(it.tasks, paths, it.lists, emptyList(), null) }
    }.onFailure { android.util.Log.w("VaultRepository", "cached tasks unreadable", it) }.getOrNull()

    private fun cacheFile() = java.io.File(context.filesDir, "vault-cache.json")

    /**
     * Writes the notes [snap] found tasks or a list in, with every note's path, for [cached]; the local notes with
     * nothing in them go by their time and size only. One writer at a time.
     */
    private fun writeCache(files: List<Note>, snap: Snapshot) = synchronized(cacheLock) {
        val used = (snap.tasks.map { it.filePath } + snap.lists.map { it.path }).toSet()
        val notes = org.json.JSONArray()
        val empty = org.json.JSONObject()
        files.forEach { n ->
            if (n.path in used) notes.put(org.json.JSONObject().put("uri", n.uri).put("path", n.path).put("stamp", n.stamp ?: "").put("text", n.text))
            // Only a note actually read at this time and size (not skipped, not unopenable) goes down as empty.
            else if (n.stamp != null && synchronized(known) { known[n.uri] } == n.stamp to "") empty.put(n.uri, n.stamp)
        }
        val json = org.json.JSONObject().put("notes", notes).put("paths", org.json.JSONArray(snap.notePaths)).put("empty", empty).put("v", 2)
        val file = android.util.AtomicFile(cacheFile())
        val out = file.startWrite()
        try {
            out.write(json.toString().toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }

    /** The tasks and lists in [files], as [load] gives them. */
    private fun read(files: List<Note>, conflicts: List<String>, status: DriveStatus?): Snapshot {
        val lists = ArrayList<OmniList>()
        val tasks = files.flatMap { file ->
            // The archive keeps finished work for Obsidian; the app leaves it unread so Done stays short.
            if (Archive.isArchive(file.path)) return@flatMap emptyList<Task>()
            // A file kept after it was handed to Claude repeats the tasks of Claude log; it is not a source of tasks.
            if (SecretaryBook.isSentCopy(file.path)) return@flatMap emptyList<Task>()
            val text = file.text
            // Lines in a list note (Bucket list, Watch list...) are marked with the list's name.
            val list = OmniList.parse(file.path, text)?.also { lists += it }
            VaultText.parseFile(file.uri, file.path, text).let { found -> if (list == null) found else found.map { it.copy(list = list.name) } }
        }
        // A repeating task left open past its date also shows today's round (see Recurrence.todayCopy).
        return Snapshot(
            Recurrence.withTodayCopies(tasks, LocalDate.now()), files.map { it.path }, lists.sortedBy { it.name.lowercase() },
            conflicts, status,
        )
    }

    /**
     * The tasks of the one note [task] sits in, as [load] would make them, or null when the note cannot be read. Used
     * after an edit, which changed that note only, so the screen does not wait for every note in the vault to be read.
     */
    fun loadNote(task: Task): List<Task>? {
        val rel = drivePath(task.fileUri)
        val text = (if (rel != null) DriveLink.use(context) { it.read(rel) } else context.contentResolver.openInputStream(Uri.parse(task.fileUri))?.use { it.readBytes().toString(Charsets.UTF_8) }) ?: return null
        val found = VaultText.parseFile(task.fileUri, task.filePath, text)
        return Recurrence.withTodayCopies(task.list?.let { name -> found.map { it.copy(list = name) } } ?: found, LocalDate.now())
    }

    /** A note to read: where it is and how to get its text. */
    private class Note(val uri: String, val path: String, val stamp: String?, read: () -> String) {
        /** Read once: [load] parses it, and the copy for [cached] writes the same text. */
        val text: String by lazy(read)
    }

    /**
     * The path inside the Omni folder of a vault path, when Drive is connected and the path is in that folder; null
     * otherwise. Names are compared loosely, since an emoji like 📁 can be stored in more than one way.
     */
    private fun omniPath(path: String): String? {
        if (!DriveLink.isOn(context)) return null
        val dir = VaultText.OMNI_DIR.split('/')
        val parts = path.split('/')
        if (parts.size <= dir.size || dir.indices.any { !sameName(parts[it], dir[it]) }) return null
        return parts.drop(dir.size).joinToString("/")
    }

    /** [omniPath] for a folder: "" for the Omni folder itself. */
    private fun omniDir(dir: String): String? = omniPath("$dir/.")?.removeSuffix(".")?.removeSuffix("/")

    /** The path inside the Omni folder of a task file on Drive, from its `omni-drive:` URI. */
    private fun drivePath(fileUri: String): String? = fileUri.takeIf { it.startsWith(DRIVE_URI) }?.removePrefix(DRIVE_URI)

    /**
     * Reads a file, lets [change] make its new text (null leaves it), and writes it: on Drive with the version
     * checked before writing, or in the picked folder.
     */
    private fun update(treeUri: Uri, path: String, change: (String?) -> String?) {
        val rel = omniPath(path)
        if (rel != null) {
            DriveLink.use(context) { it.edit(rel, change) }
            return
        }
        val text = readPath(treeUri, path)
        val out = change(text) ?: return
        if (out != text) writePath(treeUri, path, out)
    }

    /** Changes a vault file by its path as [update] does: [change] gets the text (null when missing) and returns the new one, or null to leave it. */
    fun editPath(treeUri: Uri, path: String, change: (String?) -> String?) = update(treeUri, path, change)

    /** Adds the phone's lines of a kept clash to the end of their note; false when it is gone or not a note. */
    fun putBackClash(id: String): Boolean = DriveLink.use(context) { it.putBackLost(id) }

    /** Lets a kept clash go. */
    fun dismissClash(id: String) = DriveLink.use(context) { it.dismissLost(id) }

    /** The vault's folder name, which is also its name in Obsidian. */
    fun vaultName(treeUri: Uri): String? =
        queryName(DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri)))

    /**
     * Rewrites one line of the task's file. The file is read again right before writing, so a change
     * made by Obsidian or the sync app since the last load is never overwritten: if the line is no
     * longer there, nothing is written and [ConflictException] is thrown.
     */
    fun rewriteLine(task: Task, transform: (String) -> String) = editLines(task) { lines, index ->
        lines[index] = transform(task.raw)
    }

    /**
     * Completes a repeating task by moving the same line on to its next occurrence (no copy is added),
     * and notes the completion in the app's history. Returns false (and writes nothing) when the rule cannot be read.
     * Ticking today's round of a task left open ([Task.todayCopy]) moves the line past today.
     */
    fun completeRecurring(task: Task, today: LocalDate, changed: ((BlockChange) -> Unit)? = null): Boolean {
        if (TaskLine.advanceRecurring(task.raw, today, task.todayCopy) == null) return false
        // Its subtasks are unticked in the same write, so the next round starts with the checklist open.
        val change = editLinesRecorded(task) { lines, index -> VaultText.advanceRecurring(lines, index, today, task.todayCopy) }
        RecurHistory.add(context, task.title, today)
        changed?.invoke(change)
        return true
    }

    /** Leaves out this round of a repeating task: its line moves to the first round after today, its subtasks open again, and nothing counts as done. */
    fun skipRound(task: Task, today: LocalDate) = editLines(task) { lines, index ->
        if (!VaultText.advanceRecurring(lines, index, today, pastToday = true)) throw ConflictException()
    }

    /** [rewriteLine], returning the task's block before and after, for undo. */
    fun rewriteLineRecorded(task: Task, transform: (String) -> String): BlockChange = editLinesRecorded(task) { lines, index ->
        lines[index] = transform(task.raw)
    }

    /**
     * Undoes ([undo] true) or does again a change made by [rewriteLineRecorded] or [completeRecurring]: the block is
     * swapped back only where it still stands as that change left it, so an edit made in Obsidian since is never
     * overwritten ([ConflictException]).
     */
    fun swapBlock(change: BlockChange, undo: Boolean) {
        val (expect, put) = if (undo) change.after to change.before else change.before to change.after
        editText(change.fileUri, change.filePath) { text -> VaultText.swapBlock(text, change.index, expect, put) ?: throw ConflictException() }
    }

    /** Adds a subtask as the last line of the parent's block, one level deeper. */
    fun addSubtask(parent: Task, taskLine: String) = editLines(parent) { lines, index -> VaultText.insertSubtask(lines, index, taskLine) }

    /** Puts the parent's direct subtasks in the order of [rawsInOrder]; see [orderSubtasks]. */
    fun reorderSubtasks(parent: Task, rawsInOrder: List<String>) = editLines(parent) { lines, index ->
        if (!VaultText.orderSubtasks(lines, index, rawsInOrder)) throw ConflictException()
    }

    /** Replaces the task's description; see [describe]. */
    fun setDescription(task: Task, text: String) = editLines(task) { lines, index -> VaultText.describe(lines, index, text) }

    /** Appends `line` as the last indented line under the task (after its existing notes). */
    fun addSubLine(task: Task, line: String) = editLines(task) { lines, index -> VaultText.addSubLine(lines, index, line) }

    /** Removes the first indented line under the task that contains `text`. */
    fun removeSubLine(task: Task, text: String) = editLines(task) { lines, index -> VaultText.removeSubLine(lines, index, text) }

    /** Replaces the indented line under the task that starts with `prefix` (adds it if missing, removes it when `line` is null). */
    fun setSubLine(task: Task, prefix: String, line: String?) = editLines(task) { lines, index -> VaultText.setSubLine(lines, index, prefix, line) }

    /**
     * Applies [edit] to the task's block (its line and everything indented under it) and returns the block as it
     * was and the task's line as written, so [restoreBlock] can undo it.
     */
    fun editBlock(task: Task, edit: (MutableList<String>, Int) -> Unit): Pair<List<String>, String> {
        var before = emptyList<String>()
        var line = task.raw
        editLines(task) { lines, index ->
            before = lines.subList(index, VaultText.blockEnd(lines, index)).toList()
            edit(lines, index)
            line = lines[index]
        }
        return before to line
    }

    /** Puts [block] back in place of the block of [task] (found by its line as written now). */
    fun restoreBlock(task: Task, block: List<String>) = editLines(task) { lines, index ->
        val end = VaultText.blockEnd(lines, index)
        repeat(end - index) { lines.removeAt(index) }
        lines.addAll(index, block)
    }

    /** Lines taken out of a file, and where they were, so they can be put back. */
    class Cut(val fileUri: String, val index: Int, val lines: List<String>)

    /** Removes the task's line and everything indented under it (description, links, subtasks). */
    fun deleteTask(task: Task): Cut {
        var cut: Cut? = null
        editLines(task) { lines, index -> cut = Cut(task.fileUri, index, VaultText.cutBlock(lines, index)) }
        return cut!!
    }

    /** Puts lines removed by [deleteTask] back where they were (or at the end when the file got shorter). */
    fun restore(cut: Cut) {
        drivePath(cut.fileUri)?.let { rel ->
            DriveLink.use(context) { store -> store.edit(rel) { VaultText.restore(it.orEmpty(), cut.index, cut.lines) } }
            return
        }
        val uri = Uri.parse(cut.fileUri)
        writeText(uri, VaultText.restore(readText(uri), cut.index, cut.lines)) ?: throw java.io.IOException("Cannot write")
    }

    /**
     * A task block moved from one note to the end of another by Ygdrasil: [cut] is where it was and what it was,
     * [toPath] the note it went to and [lines] the block as written there.
     */
    class Moved(val cut: Cut, val fromPath: String, val toPath: String, val lines: List<String>)

    /**
     * Moves the task with its whole block to the end of the note [toPath], its line changed by [transform] and the
     * lines under it by [rest] (a list item dragged to a project goes into the task note). If [toPath] cannot be
     * written, the task is put back.
     */
    fun moveToNote(treeUri: Uri, task: Task, toPath: String, transform: (String) -> String, rest: (String) -> String = { it }): Moved {
        val cut = deleteTask(task)
        val lines = listOf(transform(cut.lines.first())) + cut.lines.drop(1).map(rest)
        try {
            update(treeUri, toPath) { text -> VaultText.appendBlock(text ?: throw java.io.IOException(tr("ไม่พบ $toPath", "Not found: $toPath")), lines) }
        } catch (e: Exception) {
            restore(cut)
            throw e
        }
        return Moved(cut, task.filePath, toPath, lines)
    }

    /**
     * Undoes ([undo] true) or does again a [moveToNote]. The block is taken out only where it still stands as the move
     * left it, so an edit made in Obsidian since is never lost ([ConflictException]).
     */
    fun swapMoved(treeUri: Uri, m: Moved, undo: Boolean) {
        if (undo) {
            // Put back first, then take out: a failure in between never leaves the task in neither note.
            restore(m.cut)
            try {
                update(treeUri, m.toPath) { text -> VaultText.swapBlock(text ?: throw ConflictException(), -1, m.lines, emptyList()) ?: throw ConflictException() }
            } catch (e: Exception) {
                val back = runCatching { editText(m.cut.fileUri, m.fromPath) { text -> VaultText.swapBlock(text, m.cut.index, m.cut.lines, emptyList()) ?: throw ConflictException() } }
                // Taken back out too: nothing changed. Not taken out: the task is in both notes, and the owner is told.
                back.exceptionOrNull()?.let { throw java.io.IOException(tr("งานอยู่ทั้งใน ${m.fromPath} และ ${m.toPath} ลบอันที่เกินออกเอง", "The task is now in both ${m.fromPath} and ${m.toPath}; remove the extra one"), e) }
                throw e
            }
        } else {
            editText(m.cut.fileUri, m.fromPath) { text -> VaultText.swapBlock(text, m.cut.index, m.cut.lines, emptyList()) ?: throw ConflictException() }
            try {
                update(treeUri, m.toPath) { text -> VaultText.appendBlock(text ?: throw ConflictException(), m.lines) }
            } catch (e: Exception) {
                restore(m.cut)
                throw e
            }
        }
    }

    /**
     * Moves the task with its whole block to the end of the archive note and returns what was cut, for undo.
     * If the archive cannot be written, the task is put back.
     */
    fun archiveTask(treeUri: Uri, task: Task, today: LocalDate): Cut {
        val cut = deleteTask(task)
        try {
            update(treeUri, Archive.FILE) { Archive.append(it, listOf(cut.lines), today) }
        } catch (e: Exception) {
            restore(cut)
            throw e
        }
        return cut
    }

    /** Puts an archived task back where it was and takes it out of the archive note. */
    fun unarchive(treeUri: Uri, cut: Cut) {
        restore(cut)
        update(treeUri, Archive.FILE) { text -> text?.let { Archive.remove(it, cut.lines) } }
    }

    /**
     * Moves finished tasks closed on or before [cutoff] from the live TaskForge note to the archive; see
     * [Archive.sweep]. The archive is written first and the live note is read again before it is replaced,
     * so an edit made meanwhile is never lost (the archive is put back and nothing moves). Returns the titles moved.
     */
    fun sweepDone(treeUri: Uri, cutoff: LocalDate, today: LocalDate, keep: (Task) -> Boolean): List<String> {
        // On Drive the sweep waits for a connection: a move between two notes is not something to queue.
        if (omniPath(TASK_FILE) != null && !DriveLink.use(context) { it.reachable() }) return emptyList()
        val text = readPath(treeUri, TASK_FILE) ?: return emptyList()
        val sweep = Archive.sweep(text, cutoff, keep) ?: return emptyList()
        val before = readPath(treeUri, Archive.FILE)
        writePath(treeUri, Archive.FILE, Archive.append(before, sweep.blocks, today))
        var moved = false
        update(treeUri, TASK_FILE) { now -> if (now != text) null else sweep.text.also { moved = true } }
        if (!moved) {
            writePath(treeUri, Archive.FILE, before ?: "")
            return emptyList()
        }
        return sweep.titles
    }

    /**
     * Whether a sync app left a conflict copy beside the task note, in its new place or its old one (the archive sits beside it).
     * Until the owner sorts it out, writes the owner did not ask for are better left undone.
     */
    fun hasTaskConflict(treeUri: Uri): Boolean =
        listOf(TASK_FILE, VaultText.LEGACY_TASK_FILE).any { file -> namesIn(treeUri, file.substringBeforeLast('/')).any { VaultText.isConflictCopy(it) } }

    /**
     * Renames a project in every task line of the given files: `#old` and `#old/branch` become `#new...`.
     * Each file is read and written once. Returns how many lines changed.
     */
    fun renameProject(fileUris: List<String>, old: String, new: String): Int {
        var changed = 0
        fileUris.distinct().forEach { u ->
            drivePath(u)?.let { rel ->
                DriveLink.use(context) { store ->
                    store.edit(rel) { text ->
                        val (out, n) = VaultText.renameProject(text ?: return@edit null, old, new)
                        changed += n
                        out
                    }
                }
                return@forEach
            }
            val uri = Uri.parse(u)
            val text = readText(uri)
            val (out, n) = VaultText.renameProject(text, old, new)
            if (out != text) writeText(uri, out)
            changed += n
        }
        return changed
    }

    private fun editLines(task: Task, edit: (MutableList<String>, Int) -> Unit) =
        editText(task.fileUri, task.filePath) { text -> VaultText.edit(text, task, edit) ?: throw ConflictException() }

    /** A task's block before and after one edit, and where it stood: what undo puts back and redo puts again. */
    class BlockChange(val fileUri: String, val filePath: String, val index: Int, val before: List<String>, val after: List<String>)

    private fun editLinesRecorded(task: Task, edit: (MutableList<String>, Int) -> Unit): BlockChange {
        var change: BlockChange? = null
        editLines(task) { lines, index ->
            val before = VaultText.blockAt(lines, index)
            edit(lines, index)
            change = BlockChange(task.fileUri, task.filePath, index, before, VaultText.blockAt(lines, index))
        }
        return change ?: throw ConflictException()
    }

    /** Reads a note's text, changes it and writes it back; a missing note is a [ConflictException]. */
    private fun editText(fileUri: String, filePath: String, change: (String) -> String) {
        drivePath(fileUri)?.let { rel ->
            DriveLink.use(context) { store -> store.edit(rel) { text -> change(text ?: throw ConflictException()) } }
            return
        }
        val uri = Uri.parse(fileUri)
        val out = change(readText(uri))
        writeText(uri, out) ?: throw java.io.IOException("Cannot open $filePath for writing")
    }

    /** Every note on the phone with its time and size, to count what Obsidian brought in; notes the phone gives no time for are left out. */
    fun noteStamps(treeUri: Uri): Map<String, String> = listMarkdown(treeUri).mapNotNull { f -> f.stamp?.let { f.path to it } }.toMap()

    /**
     * When Obsidian last wrote one of its own files (the window's layout, in `.obsidian`), which it does while it is
     * open; null when the folder is not there or the phone gives no times.
     */
    fun obsidianTouched(treeUri: Uri): Long? {
        val dir = findDirId(treeUri, ".obsidian") ?: return null
        val columns = arrayOf(Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED)
        var newest = 0L
        context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dir), columns, null, null, null)?.use { c ->
            while (c.moveToNext()) if (c.getString(0) != Document.MIME_TYPE_DIR && !c.isNull(1)) newest = maxOf(newest, c.getLong(1))
        }
        return newest.takeIf { it > 0 }
    }

    /** The text of a vault file by its path, or null when it does not exist. */
    fun readPath(treeUri: Uri, path: String): String? {
        omniPath(path)?.let { rel -> return DriveLink.use(context) { it.read(rel) } }
        val dirId = if ('/' in path) findDirId(treeUri, path.substringBeforeLast('/')) ?: return null else DocumentsContract.getTreeDocumentId(treeUri)
        val file = childOf(treeUri, dirId, path.substringAfterLast('/'))?.first ?: return null
        return readText(file)
    }

    /**
     * [readPath] for a widget that reads several files in a row: with Drive connected, one read of the Omni folder made
     * less than [maxAgeMs] ago answers for all of them, as it does for the tasks (see [loadTasks]).
     */
    fun reader(treeUri: Uri, maxAgeMs: Long): (String) -> String? {
        val texts by lazy { DriveLink.use(context) { it.refresh(maxAgeMs).texts } }
        return { path -> omniPath(path)?.let { rel -> texts.entries.firstOrNull { sameName(it.key, rel) }?.value } ?: if (omniPath(path) != null) null else readPath(treeUri, path) }
    }

    /** Replaces (or creates, with its folders) a vault file. */
    fun writePath(treeUri: Uri, path: String, text: String) {
        omniPath(path)?.let { rel ->
            DriveLink.use(context) { it.edit(rel) { text } }
            return
        }
        val dir = if ('/' in path) findOrCreateDir(treeUri, path.substringBeforeLast('/')) else
            DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
        val name = path.substringAfterLast('/')
        val existing = childOf(treeUri, DocumentsContract.getDocumentId(dir), name)?.first
        // The type must match the name's extension, or the provider adds its own: a .json made as text/markdown
        // came out as "x.json.md", was never found again, and every save made one more copy.
        val mime = if (name.endsWith(".json", ignoreCase = true)) "application/json" else "text/markdown"
        val file = existing ?: DocumentsContract.createDocument(context.contentResolver, dir, mime, name)
            ?: throw java.io.IOException("Cannot create $path")
        context.contentResolver.openOutputStream(file, "wt")?.use { it.write(text.toByteArray()) }
            ?: throw java.io.IOException("Cannot write $path")
    }

    /** Names of the files directly in a vault folder; empty when the folder is missing. */
    fun namesIn(treeUri: Uri, dir: String): List<String> {
        omniDir(dir)?.let { rel -> return DriveLink.use(context) { it.namesIn(rel) } }
        val dirId = findDirId(treeUri, dir) ?: return emptyList()
        val out = ArrayList<String>()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirId)
        context.contentResolver.query(children, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            while (c.moveToNext()) c.getString(0)?.let { out += it }
        }
        return out
    }

    fun deletePath(treeUri: Uri, path: String) {
        omniPath(path)?.let { rel ->
            DriveLink.use(context) { it.delete(rel) }
            return
        }
        val dirId = findDirId(treeUri, path.substringBeforeLast('/')) ?: return
        childOf(treeUri, dirId, path.substringAfterLast('/'))?.let { DocumentsContract.deleteDocument(context.contentResolver, it.first) }
    }

    /** Adds a task line at the end of a file, keeping its line endings. */
    fun appendLine(treeUri: Uri, path: String, line: String) {
        update(treeUri, path) { text -> VaultText.appendLine(text ?: throw java.io.IOException(tr("ไม่พบ $path", "Not found: $path")), line) }
    }

    /** Writes an image into the vault's attachment folder (made if missing) and returns its file name. */
    fun saveAttachment(treeUri: Uri, name: String, mime: String, bytes: ByteArray): String {
        val dir = findOrCreateDir(treeUri, ATTACHMENT_DIR)
        val file = DocumentsContract.createDocument(context.contentResolver, dir, mime, name)
            ?: throw java.io.IOException("Cannot create $name")
        context.contentResolver.openOutputStream(file, "w")?.use { it.write(bytes) }
            ?: throw java.io.IOException("Cannot write $name")
        // The provider may rename on clash (e.g. "x (1).webp"), so report the name it actually used.
        return queryName(file) ?: name
    }

    fun readAttachment(treeUri: Uri, name: String): ByteArray? {
        val uri = findAttachment(treeUri, name) ?: return null
        return context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    }

    fun deleteAttachment(treeUri: Uri, name: String) {
        findAttachment(treeUri, name)?.let { DocumentsContract.deleteDocument(context.contentResolver, it) }
    }

    private fun findAttachment(treeUri: Uri, name: String): Uri? {
        val dirId = findDirId(treeUri, ATTACHMENT_DIR) ?: return null
        return childOf(treeUri, dirId, name)?.first
    }

    private fun findOrCreateDir(treeUri: Uri, path: String): Uri {
        var parentId = DocumentsContract.getTreeDocumentId(treeUri)
        for (segment in path.split('/')) {
            val existing = childOf(treeUri, parentId, segment)
            parentId = if (existing != null) {
                existing.second
            } else {
                val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId)
                val made = DocumentsContract.createDocument(context.contentResolver, parent, Document.MIME_TYPE_DIR, segment)
                    ?: throw java.io.IOException("Cannot create folder $segment")
                DocumentsContract.getDocumentId(made)
            }
        }
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, parentId)
    }

    private fun findDirId(treeUri: Uri, path: String): String? {
        var parentId = DocumentsContract.getTreeDocumentId(treeUri)
        for (segment in path.split('/')) parentId = childOf(treeUri, parentId, segment)?.second ?: return null
        return parentId
    }

    /** The child with this display name: its document URI and id. */
    private fun childOf(treeUri: Uri, parentId: String, name: String): Pair<Uri, String>? {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME)
        context.contentResolver.query(children, columns, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(1) == name) {
                    val id = c.getString(0)
                    return DocumentsContract.buildDocumentUriUsingTree(treeUri, id) to id
                }
            }
        }
        return null
    }

    private fun queryName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    private fun writeText(uri: Uri, text: String): Unit? =
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) }

    private fun readText(uri: Uri): String =
        context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""

    private fun listMarkdown(treeUri: Uri): List<MdFile> {
        val out = ArrayList<MdFile>()
        walk(treeUri, DocumentsContract.getTreeDocumentId(treeUri), "", out)
        return out
    }

    private fun walk(treeUri: Uri, parentId: String, prefix: String, out: MutableList<MdFile>) {
        val folders = ArrayList<Pair<String, String>>()
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_SIZE)
        context.contentResolver.query(children, columns, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0)
                val name = c.getString(1) ?: continue
                // .obsidian, .trash and other hidden folders hold no live tasks.
                if (name.startsWith(".")) continue
                if (c.getString(2) == Document.MIME_TYPE_DIR) {
                    folders += id to "$prefix$name/"
                } else if (name.endsWith(".md", ignoreCase = true)) {
                    val stamp = if (c.isNull(3) || c.isNull(4) || c.getLong(3) <= 0) null else "${c.getLong(3)}:${c.getLong(4)}"
                    out += MdFile(DocumentsContract.buildDocumentUriUsingTree(treeUri, id), prefix + name, stamp)
                }
            }
        }
        folders.forEach { (id, path) -> walk(treeUri, id, path, out) }
    }

    companion object {
        const val ATTACHMENT_DIR = VaultText.ATTACHMENT_DIR
        const val TASK_FILE = VaultText.TASK_FILE

        /** Each local note's last read text by its URI, with the time and size it was read at (see textOf). */
        private val known = HashMap<String, Pair<String, String>>()

        /** One writer of the tasks copy at a time (the app reloads on every return, and a fold returns again). */
        private val cacheLock = Any()

        /** The file URI of a note in the Omni folder on Drive: this prefix and its path inside the folder. */
        const val DRIVE_URI = "omni-drive:"
    }
}
