package co.milcent.florilege

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventHistory
import androidx.navigationevent.NavigationEventTransitionState.InProgress
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine

/**
 * The screen draws back a little under the back gesture of the phone. Then it comes back to its place, or the one before it
 * does. It only watches: what the way back does stays with the `BackHandler` of each screen, and there is never more than
 * one screen, so nothing is loaded, touched or read out twice. Android tells this app of the gesture since its version 16
 * only, and not for who chose three buttons: there a screen gives way at once, as it does for the buttons of the app.
 */
@Composable
internal fun Modifier.followsBack(): Modifier {
    val dispatcher = LocalNavigationEventDispatcherOwner.current?.navigationEventDispatcher ?: return this
    val drawn = remember { Animatable(0f) }
    LaunchedEffect(dispatcher) {
        // Who was to answer when the gesture began.
        var first: NavigationEventHistory? = null
        combine(dispatcher.transitionState, dispatcher.history) { gesture, now -> gesture to now }
            .collectLatest { (gesture, now) ->
                val event = (gesture as? InProgress)?.latestEvent
                first = if (event == null) null else first ?: now
                // Another screen came by itself meanwhile: nobody will tell how this gesture ends.
                if (event != null && first == now && ValueAnimator.areAnimatorsEnabled()) {
                    drawn.snapTo(SLOWER.transform(event.progress))
                } else if (drawn.value > 0f) {
                    drawn.animateTo(0f, tween(SETTLE))
                }
            }
    }
    return graphicsLayer {
        val part = drawn.value
        scaleX = 1 - SMALLER * part
        scaleY = scaleX
        alpha = 1 - PALER * part
        clip = part > 0f
        shape = RoundedCornerShape(CORNER * part)
    }
}

/** Clear from the start of the gesture, then less and less, as Android advises. */
private val SLOWER = CubicBezierEasing(0f, 0f, 0f, 1f)

/** Of its size, at the end of the gesture. */
private const val SMALLER = 0.1f

/** Enough to soften the change of screen, and still easy to read. */
private const val PALER = 0.3f
private val CORNER = 28.dp

/** Back to its place, in milliseconds. */
private const val SETTLE = 200
