package co.milcent.florilege

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.window.ComposeViewport
import co.milcent.florilege.immich.toBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import kotlin.js.Promise
import kotlin.math.roundToInt

@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    val worker = openWorker()
    val scope = MainScope()
    val model = Model(scope, origin()) { send(worker, WIRE.encodeToString(Request.serializer(), it)) }
    listen(worker) { model.on(WIRE.decodeFromString(News.serializer(), it)) }
    scope.launch { model.times.collect { showTimes(it.told()) } }
    ComposeViewport(viewportContainerId = "app") {
        val fonts = LocalFontFamilyResolver.current
        var hasSymbols by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            loadSymbols().forEach { fonts.preload(it) }
            hasSymbols = true
        }
        // Drawn earlier, the first symbol would send Compose to ask Google for a font.
        if (hasSymbols) {
            val state by model.state.collectAsState()
            TriTheme { TriApp(state, model.actions) }
        }
    }
}

/** For whoever tries the page on a phone, and has no other way to see how fast it is. */
private fun Times.told(): String {
    if (photos == 0) return "…"

    fun each(
        time: Double,
        count: Int = photos,
    ) = if (count == 0) "-" else "${(time / count).roundToInt()} ms"
    return "$photos photos in ${(total / 1000).roundToInt()} s, first scene ${first?.let {
        "${(it / 100).roundToInt() / 10.0} s"
    } ?: "-"}\n" +
        "each photo: download ${each(download)}, decode ${each(decode)}, compare ${each(measure)}\n" +
        "$faces faces, ${each(faceTime, faces)} each"
}

/** The few signs that the font of Compose does not have. One lost on the way stops nothing: the words say the same. */
private suspend fun loadSymbols(): List<FontFamily> =
    // A family each: of two fonts of the same weight in one family, Compose only looks at the first.
    listOf("symbols", "emoji").mapNotNull {
        try {
            FontFamily(Font(it, get("$it.ttf").await<JsAny>().toBytes()))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

private fun get(file: String): Promise<JsAny> =
    js(
        "fetch(file).then((it) => it.ok ? it.arrayBuffer() : Promise.reject(it.status)).then((it) => new Uint8Array(it))",
    )

private fun origin(): String = js("location.origin")

private fun openWorker(): JsAny = js("new Worker('worker.mjs', { type: 'module' })")

private fun send(
    worker: JsAny,
    text: String,
): Unit = js("{ worker.postMessage(text); }")

private fun listen(
    worker: JsAny,
    onText: (String) -> Unit,
): Unit = js("{ worker.onmessage = (it) => onText(it.data); }")

/** Does nothing unless the page was opened with ?times. */
private fun showTimes(text: String): Unit =
    js(
        "{ const box = document.getElementById('times'); if (box) { box.hidden = !location.search.includes('times'); box.textContent = text; } }",
    )
