package co.milcent.florilege

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

/**
 * Old hands tap twice: the second tap must not count for a button that came under the finger meanwhile. It is ignored
 * less than [LOOK] after the first one, at the same place, when what is on screen has changed in between. Anywhere else,
 * and where nothing has changed, a tap counts at once. A screen reader does not come through here: it names what it taps.
 */
internal class Taps {
    private class Tap(
        val place: Offset,
        val time: Long,
        val changes: Int,
    )

    private var last: Tap? = null
    private var changes = 0

    /** Something else is on screen now. */
    fun changed() {
        changes++
    }

    /** An ignored tap is not remembered: a hand that goes on tapping gets its answer within a second. */
    fun accepts(
        place: Offset,
        time: Long,
        near: Float,
    ): Boolean {
        val before = last
        val isAgain =
            before != null && before.changes != changes && time - before.time < LOOK &&
                (place - before.place).getDistance() < near
        if (!isAgain) last = Tap(place, time, changes)
        return !isAgain
    }
}

internal val LocalTaps = staticCompositionLocalOf { Taps() }

/** Around everything that can be tapped: the app, and each dialog, which is a window of its own. */
@Composable
internal fun Modifier.oneTapAtATime(): Modifier {
    val taps = LocalTaps.current
    val window = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return onGloballyPositioned { window[0] = it }.pointerInput(taps) {
        awaitPointerEventScope {
            while (true) {
                // Before the buttons see it. Only the start is taken away: a slide goes on.
                val event = awaitPointerEvent(PointerEventPass.Initial)
                for (change in event.changes.filter { it.changedToDown() }) {
                    val place = window[0]?.takeIf { it.isAttached }?.localToScreen(change.position) ?: change.position
                    if (!taps.accepts(place, change.uptimeMillis, NEAR.toPx())) change.consume()
                }
            }
        }
    }
}

/** In each screen, and in what replaces a part of it: the finger is now on something else. */
@Composable
internal fun NewPlace(key: Any? = Unit) {
    val taps = LocalTaps.current
    DisposableEffect(key) {
        taps.changed()
        onDispose { taps.changed() }
    }
}

/** Left by its buttons, or by the way back of the phone: a second tap beside it would close it unread. */
@Composable
internal fun Question(
    text: @Composable () -> Unit,
    confirm: Int,
    onConfirm: () -> Unit,
    title: Int? = null,
    hasCancel: Boolean = true,
    onDismiss: () -> Unit,
) {
    NewPlace()
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { Button(onConfirm) { Text(stringResource(confirm)) } },
        modifier = Modifier.oneTapAtATime(),
        dismissButton =
            if (hasCancel) {
                { OutlinedButton(onDismiss) { Text(stringResource(R.string.cancel)) } }
            } else {
                null
            },
        title = title?.let { { Text(stringResource(it)) } },
        text = text,
        properties = DialogProperties(dismissOnClickOutside = false),
    )
}

@Composable
internal fun QuestionText(text: String) = Text(text, style = MaterialTheme.typography.bodyLarge)

/** The width of a finger, and a little more. */
private val NEAR = 48.dp
