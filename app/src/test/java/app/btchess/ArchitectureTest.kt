package app.btchess

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** The dependency rules of ARCHITECTURE.md, checked on every build. */
class ArchitectureTest {
    private val allowed = mapOf(
        "engine" to emptySet(),
        "data" to setOf("engine"),
        "bt" to setOf("R"),
        "audio" to setOf("game", "R"),
        "net" to setOf("bt"),
        "game" to setOf("engine", "net", "data"),
        "match" to setOf("engine", "game", "net", "data", "bt", "R"),
        "review" to setOf("engine", "game"),
        "ui" to setOf("engine", "game", "review", "data", "bt", "R"),
    )

    @Test
    fun layersOnlyImportWhatTheyMay() {
        val root = File("src/main/java/app/btchess")
        val broken = allowed.flatMap { (layer, may) ->
            val files = File(root, layer).listFiles().orEmpty()
            check(files.isNotEmpty()) { "no sources found for $layer" }
            files.flatMap { f ->
                f.readLines().mapNotNull { line ->
                    val target = Regex("^import app\\.btchess\\.(\\w+)").find(line)?.groupValues?.get(1)
                    if (target == null || target == layer || target in may) null else "$layer/${f.name}: $line"
                }
            }
        }
        assertEquals(emptyList<String>(), broken)
    }

    /** These run in plain JVM tests, so they must not touch the Android framework. */
    @Test
    fun logicLayersStayFreeOfAndroid() {
        val broken = listOf("engine", "game", "net", "match").flatMap { layer ->
            File("src/main/java/app/btchess/$layer").listFiles().orEmpty().flatMap { f ->
                f.readLines().filter { it.startsWith("import android.") }.map { "$layer/${f.name}: $it" }
            }
        }
        assertEquals(emptyList<String>(), broken)
    }
}
