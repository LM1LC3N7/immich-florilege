@file:Suppress("ktlint:standard:package-name")

package androidx.activity.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

/** The back gesture of the browser, or its button: the last one on screen answers. */
@Composable
fun BackHandler(
    enabled: Boolean = true,
    onBack: () -> Unit,
) {
    val latest by rememberUpdatedState(onBack)
    DisposableEffect(enabled) {
        val handler = { latest() }
        if (enabled) Back.handlers += handler
        Back.follow()
        onDispose {
            Back.handlers -= handler
            Back.follow()
        }
    }
}

/** One page in the history of the browser for « somewhere inside »: leaving it is going back. */
private object Back {
    val handlers = ArrayList<() -> Unit>()
    private var isInside = false

    init {
        listen {
            isInside = false
            handlers.lastOrNull()?.invoke()
            follow()
        }
        // By the history too: it then stays as the browser knows it. From the first screen, nothing to go back to.
        listenKey { if (handlers.isNotEmpty()) goBack() }
    }

    /** From the first screen, back leaves the page: nothing is put in the way. */
    fun follow() {
        if (handlers.isEmpty() || isInside) return
        isInside = true
        enter()
    }
}

private fun listen(onBack: () -> Unit): Unit = js("{ addEventListener('popstate', () => onBack()); }")

/** On a computer, the key does what the arrow of the screen does. Not while typing. */
private fun listenKey(onEscape: () -> Unit): Unit =
    js(
        """{
            addEventListener("keydown", (it) => {
                if (it.key !== "Escape" || it.repeat || it.isComposing) return;
                let field = document.activeElement;
                while (field && field.shadowRoot && field.shadowRoot.activeElement) field = field.shadowRoot.activeElement;
                if (field && /^(INPUT|TEXTAREA)$/.test(field.tagName)) return;
                onEscape();
            });
        }""",
    )

private fun goBack(): Unit = js("{ history.back(); }")

private fun enter(): Unit = js("{ history.pushState(null, ''); }")
