package app.omnitask.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Two rows of one list with the same key close the app the moment both are on screen (owner 30 Nov: the today page
 * had "ahead" twice, the Monday card and the new look's week, and the app closed on opening every Monday). Compose
 * only finds it when it draws both, so this looks for the same written key twice in one file instead.
 */
class LazyKeysTest {

    private fun screens(): List<File> {
        val root = File("src/main/java").takeIf { it.isDirectory }?.let { File("..") } ?: File(".")
        return File(root, "app/src/main/java/app/omnitask/ui").walk().filter { it.extension == "kt" }.toList()
    }

    @Test
    fun noListUsesTheSameWrittenKeyTwice() {
        val files = screens()
        assertTrue("no screen files found", files.isNotEmpty())
        val key = Regex("""\bitems?\(\s*key\s*=\s*"([^"]+)"""")
        val twice = files.flatMap { f ->
            key.findAll(f.readText()).map { it.groupValues[1] }.groupingBy { it }.eachCount().filter { it.value > 1 }.keys.map { "${f.name}: $it" }
        }
        assertEquals(emptyList<String>(), twice)
    }
}
