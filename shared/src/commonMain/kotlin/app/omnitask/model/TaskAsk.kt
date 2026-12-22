package app.omnitask.model

import app.omnitask.data.TaskLine

/**
 * A task something outside the screens (the overdue widget) asks the app to open: its [key] (note and line) and its
 * [raw] line as they were when the widget was drawn. [shown] is the key already opened from the app's kept copy of the
 * tasks, while the notes are still being read.
 */
data class TaskAsk(val key: String, val raw: String, val shown: String? = null) {

    /**
     * The asked task among [tasks]. The line itself comes first, since a line added or removed above it moves every
     * [key] below; of equal lines the one still in its place wins. A line changed since (a tag, a date) is found in
     * its place by its title. Null when it is gone, never the other task that now stands on its line.
     */
    fun find(tasks: List<Task>): Task? {
        val same = tasks.filter { it.raw == raw }
        same.firstOrNull { it.key == key }?.let { return it }
        same.firstOrNull { it.key.substringBeforeLast('#') == key.substringBeforeLast('#') }?.let { return it }
        same.firstOrNull()?.let { return it }
        val title = TaskLine.parse(raw)?.title ?: return null
        return tasks.firstOrNull { it.key == key && it.title == title }
    }
}
