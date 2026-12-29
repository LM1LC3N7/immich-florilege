import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Turns the words and the icons of the Android app into Kotlin: a page has no resources of its own. */
@CacheableTask
abstract class TakeResources : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val resources: DirectoryProperty

    @get:Input
    abstract val version: Property<String>

    @get:OutputDirectory
    abstract val into: DirectoryProperty

    private val ids = LinkedHashMap<String, LinkedHashMap<String, Int>>()

    @TaskAction
    fun take() {
        val res = resources.get().asFile
        val out = into.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        val english = words(res.resolve("values/strings.xml"))
        val french = words(res.resolve("values-fr/strings.xml"))
        out.resolve("Words.kt").writeText(
            "package co.milcent.florilege\n\n" + table("ENGLISH", english) + table("FRENCH", english + french),
        )
        val icons =
            res
                .resolve("drawable")
                .listFiles()
                .orEmpty()
                .filter { it.extension == "xml" }
                .sorted()
        out.resolve("Icons.kt").writeText(icons(icons))
        val color = root(res.resolve("values/colors.xml")).children().single()
        val background = id("color", color.getAttribute("name"))
        out.resolve("R.kt").writeText(
            buildString {
                appendLine("package co.milcent.florilege\n")
                appendLine("object BuildConfig {\n    const val VERSION_NAME = ${quote(version.get())}\n}\n")
                appendLine("internal val COLORS = mapOf($background to ${argb(color.textContent)})\n")
                appendLine(
                    "@Suppress(\"ClassName\", \"ktlint:standard:class-naming\", \"ConstPropertyName\")\nobject R {",
                )
                for ((kind, names) in ids) {
                    appendLine("    object $kind {")
                    names.forEach { (name, id) -> appendLine("        const val $name = $id") }
                    appendLine("    }")
                }
                appendLine("}")
            },
        )
    }

    /** One number for each name, whatever its kind. */
    private fun id(
        kind: String,
        name: String,
    ): Int {
        val names = ids.getOrPut(kind) { LinkedHashMap() }
        return names[name] ?: (ids.values.sumOf { it.size } + 1).also { names[name] = it }
    }

    /** The forms of each: one for a text, several for a plural (by their name) or a list (in their order). */
    private fun words(file: File): Map<Int, List<Pair<String, String>>> =
        root(file).children().associate { word ->
            val name = word.getAttribute("name")
            when (word.tagName) {
                "string" -> id("string", name) to listOf("" to text(word))
                "plurals" -> id("plurals", name) to word.children().map { it.getAttribute("quantity") to text(it) }
                "string-array" -> id("array", name) to word.children().map { "" to text(it) }
                else -> throw GradleException("${word.tagName} in ${file.name}")
            }
        }

    /** As Android reads it: spaces count for one, and a few signs are written after a backslash. */
    private fun text(element: Element): String {
        val plain = element.textContent.trim().replace(Regex("\\s+"), " ")
        val inside =
            if (plain.length > 1 && plain.startsWith('"') &&
                plain.endsWith('"')
            ) {
                plain.drop(1).dropLast(1)
            } else {
                plain
            }
        return inside
            .replace(Regex("\\\\u([0-9A-Fa-f]{4})")) {
                it.groupValues[1]
                    .toInt(16)
                    .toChar()
                    .toString()
            }.replace(Regex("\\\\(.)")) { if (it.groupValues[1] == "n") "\n" else it.groupValues[1] }
    }

    private fun table(
        name: String,
        words: Map<Int, List<Pair<String, String>>>,
    ) = buildString {
        appendLine("internal val $name: Map<Int, List<Pair<String, String>>> =\n    buildMap {")
        for ((id, forms) in words) {
            appendLine(
                "        put($id, listOf(${forms.joinToString { (form, text) ->
                    "${quote(form)} to ${quote(text)}"
                }}))",
            )
        }
        appendLine("    }\n")
    }

    private fun icons(files: List<File>) =
        buildString {
            for (name in listOf(
                "PathFillType",
                "SolidColor",
                "StrokeCap",
                "StrokeJoin",
                "vector.ImageVector",
                "vector.addPathNodes",
                "vector.group",
                "Color",
            )) {
                if (isEmpty()) appendLine("package co.milcent.florilege\n")
                appendLine("import androidx.compose.ui.graphics.$name")
            }
            appendLine("import androidx.compose.ui.unit.dp\n")
            appendLine("internal fun icon(id: Int): ImageVector? =\n    when (id) {")
            files.forEach {
                appendLine(
                    "        ${id("drawable", it.nameWithoutExtension)} -> ${it.nameWithoutExtension}()",
                )
            }
            appendLine("        else -> null\n    }")
            for (file in files) {
                val icon = root(file)

                fun side(name: String) = icon.android(name)!!.removeSuffix("dp")
                appendLine("\nprivate fun ${file.nameWithoutExtension}() =\n    ImageVector.Builder(")
                appendLine("        defaultWidth = ${side("width")}.dp, defaultHeight = ${side("height")}.dp,")
                appendLine(
                    "        viewportWidth = ${side("viewportWidth")}f, viewportHeight = ${side("viewportHeight")}f,",
                )
                appendLine("        autoMirror = ${icon.android("autoMirrored") == "true"},")
                appendLine("    ).apply {")
                icon.children().forEach { part(it) }
                appendLine("    }.build()")
            }
        }

    private fun StringBuilder.part(part: Element) {
        if (part.tagName == "group") {
            val names =
                listOf(
                    "rotation" to "rotate",
                    "pivotX" to "pivotX",
                    "pivotY" to "pivotY",
                    "scaleX" to "scaleX",
                    "scaleY" to "scaleY",
                    "translateX" to "translationX",
                    "translateY" to "translationY",
                )
            appendLine(
                "group(${names.mapNotNull { (from, to) ->
                    part.android(from)?.let { "$to = ${it}f" }
                }.joinToString()}) {",
            )
            part.children().forEach { part(it) }
            appendLine("}")
            return
        }
        if (part.tagName != "path") throw GradleException(part.tagName)
        val arguments =
            listOfNotNull(
                "addPathNodes(${quote(part.android("pathData")!!)})",
                part.android("fillColor")?.let { "fill = SolidColor(Color(${argb(it)}))" },
                part.android("fillType")?.let { "pathFillType = PathFillType.${it.replaceFirstChar(Char::uppercase)}" },
                part.android("strokeColor")?.let { "stroke = SolidColor(Color(${argb(it)}))" },
                part.android("strokeWidth")?.let { "strokeLineWidth = ${it}f" },
                part
                    .android(
                        "strokeLineCap",
                    )?.let { "strokeLineCap = StrokeCap.${it.replaceFirstChar(Char::uppercase)}" },
                part
                    .android(
                        "strokeLineJoin",
                    )?.let { "strokeLineJoin = StrokeJoin.${it.replaceFirstChar(Char::uppercase)}" },
            )
        appendLine("addPath(${arguments.joinToString()})")
    }

    private fun argb(color: String): String {
        val digits = color.trim().removePrefix("#")
        return "0x${if (digits.length == 6) "FF$digits" else digits}"
    }

    private fun quote(text: String) =
        "\"" +
            text
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("$", "\\$")
                .replace("\n", "\\n") + "\""

    private fun root(file: File): Element {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        return factory.newDocumentBuilder().parse(file).documentElement
    }

    private fun Element.children(): List<Element> =
        (0 until childNodes.length)
            .map(
                childNodes::item,
            ).filter { it.nodeType == Node.ELEMENT_NODE }
            .map { it as Element }

    private fun Element.android(name: String): String? =
        getAttributeNS("http://schemas.android.com/apk/res/android", name).ifEmpty { null }
}
