package co.milcent.florilege

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The person is told why, then Android asks: see [Ask]. */
internal class Asking(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<UiState>,
    private val gallery: Gallery,
    private val access: Access,
    private val library: Library,
) {
    /** Goes on once Android has answered. */
    private var after: (() -> Unit)? = null

    /** The person is told why first; [then] comes once Android agreed. */
    fun ask(
        what: Ask,
        then: (() -> Unit)? = null,
    ) {
        after = then
        state.update { it.copy(asking = what, isRefused = false) }
    }

    /** Not now: nothing else changes. */
    fun forget() {
        after = null
        state.update { it.copy(asking = null, isRefused = false) }
    }

    /** Android has answered, or the person is back from its settings. */
    fun asked(isAnswer: Boolean) {
        val what = state.value.asking ?: return
        scope.launch {
            val address = state.value.address ?: library.link?.origin
            val isAllowed =
                when (what) {
                    Ask.PHOTOS -> gallery.canRead

                    Ask.MANAGE -> gallery.canManage

                    Ask.INSTALL -> access.canInstall

                    Ask.NOTIFY -> access.canTell

                    // Allowed long ago for something else, that is no answer to this.
                    Ask.CHARGE -> access.canTell && (isAnswer || state.value.isRefused)

                    Ask.NETWORK -> withContext(Dispatchers.IO) { address == null || access.canReach(address) }
                }
            if (state.value.asking != what) return@launch
            if (isAllowed) {
                val then = after
                forget()
                state.update { it.copy(phone = library.phoneState(), canTell = access.canTell) }
                then?.invoke()
            } else if (isAnswer) {
                state.update { it.copy(isRefused = true) }
            }
        }
    }
}
