import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.Serializable

/** A change to the text of a file; when it finds nothing to change, the Android side moved and somebody must look. */
data class Change(
    val from: String,
    val to: String,
    val isRegex: Boolean = false,
) : Serializable {
    fun apply(
        text: String,
        file: String,
    ): String {
        val changed = if (isRegex) text.replace(Regex(from, RegexOption.MULTILINE), to) else text.replace(from, to)
        if (changed == text) throw GradleException("$file has changed: nothing there is like « $from »")
        return changed
    }
}

/** One file of the Android side, and what has to change in it for a browser. */
class SharedFile(
    val path: String,
) : Serializable {
    val changes = ArrayList<Change>()

    /** What to keep, from the first text up to the second one, not included; all of it without. */
    val parts = ArrayList<Pair<String, String>>()
    var top = ""

    fun replace(
        from: String,
        to: String,
    ) = changes.add(Change(from, to))

    fun regex(
        from: String,
        to: String,
    ) = changes.add(Change(from, to, isRegex = true))

    fun part(
        from: String,
        until: String = "",
    ) = parts.add(from to until)

    /** The browser waits for nobody: what blocks a thread on the phone gives way here. */
    fun suspending() = regex("^    ((?:private |internal |override )?)fun ", "    $1suspend fun ")

    fun apply(source: String): String {
        val body =
            if (parts.isEmpty()) {
                source
            } else {
                val header = source.lines().filter { it.startsWith("package ") || it.startsWith("import ") }
                (header + parts.map { (from, until) -> cut(source, from, until) }).joinToString("\n")
            }
        return changes
            .fold(
                body,
            ) { text, change -> change.apply(text, path) }
            .replaceFirst("\nimport ", "\n$top\nimport ")
    }

    private fun cut(
        source: String,
        from: String,
        until: String,
    ): String {
        val start = source.indexOf(from)
        val end = if (until.isEmpty()) source.length else source.indexOf(until, start + from.length)
        if (start < 0 || end < 0) throw GradleException("$path has changed: « $from » or « $until » is gone")
        return source.substring(start, end)
    }
}

/**
 * Takes the code of the Android app, which stays the only one to be written: a rule for each thing that a browser does
 * otherwise. The build stops when a rule no longer applies.
 */
@CacheableTask
abstract class TakeShared : DefaultTask() {
    @get:Internal
    abstract val root: DirectoryProperty

    @get:Input
    abstract val files: ListProperty<SharedFile>

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    val sources get() = files.get().map { root.file(it.path) }

    @get:OutputDirectory
    abstract val into: DirectoryProperty

    fun file(
        path: String,
        rules: SharedFile.() -> Unit = {},
    ) = files.add(SharedFile(path).apply(rules))

    @TaskAction
    fun take() {
        val target = into.get().asFile
        target.deleteRecursively()
        for (file in files.get()) {
            val source = root.file(file.path).get().asFile
            val out = target.resolve(file.path.substringAfter("/kotlin/"))
            out.parentFile.mkdirs()
            out.writeText(file.apply(source.readText()))
        }
    }
}
