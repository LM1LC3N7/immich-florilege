package co.milcent.florilege

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Duel
import co.milcent.florilege.engine.Photo
import kotlinx.coroutines.delay

/** Two photos at a time, the one that is touched stays. Nothing changes before the last answer: leaving forgets it all. */
@Composable
internal fun DuelScreen(
    advice: Advice,
    toTrash: Boolean,
    picture: suspend (String, Boolean) -> Bitmap?,
    onDone: (Set<String>) -> Unit,
    onLeave: () -> Unit,
) {
    var answers by rememberSaveable { mutableStateOf(listOf<Duel.Answer>()) }
    var enlarged by rememberSaveable { mutableStateOf<Int?>(null) }
    val duel = remember(advice, answers) { Duel(advice, answers) }
    val haptics = LocalHapticFeedback.current
    // The next photo comes where the other was: a hand that taps twice must not choose unseen.
    var seen by remember(answers.size) { mutableStateOf(false) }
    LaunchedEffect(answers.size) {
        delay(LOOK)
        seen = true
    }
    val choose = { answer: Duel.Answer ->
        if (seen) {
            haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            enlarged = null
            val next = Duel(advice, answers + answer)
            if (next.isOver) onDone(next.kept) else answers = next.answers
        }
    }
    val pair = listOf(duel.left, duel.right)
    enlarged?.let { first ->
        PhotoViewer(
            listOf(remember(pair) { asScene(pair) }),
            0 to first,
            { emptySet() },
            toTrash,
            picture,
            onToggle = { _, id -> choose(if (id == duel.left.id) Duel.Answer.LEFT else Duel.Answer.RIGHT) },
            words = { R.string.duel_this },
        ) { enlarged = null }
        return
    }
    BackHandler(onBack = onLeave)
    NewPlace(answers.size)
    val wide = isWide()
    Framed(content = { modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Header(R.string.duel_title, R.string.back, onLeave)
            if (duel.rounds > 1) {
                Text(
                    stringResource(R.string.duel_round, answers.size + 1, duel.rounds),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            val one: @Composable (Modifier) -> Unit = {
                Rival(duel.left, 1, picture, it, { enlarged = 0 }) { choose(Duel.Answer.LEFT) }
            }
            val other: @Composable (Modifier) -> Unit = {
                Rival(duel.right, 2, picture, it, { enlarged = 1 }) { choose(Duel.Answer.RIGHT) }
            }
            // As large as they can be: one above the other when they are lying down.
            if (wide || pair.any { it.isTall }) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    one(Modifier.weight(1f).fillMaxHeight())
                    other(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    one(Modifier.weight(1f).fillMaxWidth())
                    other(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }) {
        SecondButton(R.string.duel_both) { choose(Duel.Answer.BOTH) }
        if (answers.isNotEmpty()) {
            SmallButton(
                R.drawable.ic_undo,
                R.string.duel_back,
                Modifier.fillMaxWidth(),
            ) { answers = answers.dropLast(1) }
        }
    }
}

@Composable
private fun Rival(
    photo: Photo,
    number: Int,
    picture: suspend (String, Boolean) -> Bitmap?,
    modifier: Modifier,
    onEnlarge: () -> Unit,
    onChoose: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val name = stringResource(R.string.photo_name, number)
    val choose = stringResource(R.string.duel_this)
    Box(
        modifier
            .clip(RoundedCornerShape(28.dp))
            .background(colors.surfaceContainerHigh)
            .clickable(onClickLabel = choose, role = Role.Button, onClick = onChoose)
            .semantics { contentDescription = "$choose, $name" },
    ) {
        AnimatedContent(
            photo.id,
            Modifier.fillMaxSize(),
            transitionSpec = {
                (fadeIn() + scaleIn(initialScale = 0.85f)) togetherWith (fadeOut() + scaleOut(targetScale = 0.6f))
            },
            label = "rival",
        ) { Photo(it, true, picture, ContentScale.Fit) }
        Text(
            choose,
            Modifier
                .align(Alignment.BottomCenter)
                .padding(12.dp)
                .background(colors.primary, RoundedCornerShape(24.dp))
                .padding(horizontal = 20.dp, vertical = 10.dp)
                // The photo says it already.
                .clearAndSetSemantics {},
            color = colors.onPrimary,
            fontWeight = FontWeight.SemiBold,
        )
        FilledTonalIconButton(
            onEnlarge,
            Modifier.align(Alignment.TopEnd).padding(4.dp).size(48.dp),
        ) { Icon(painterResource(R.drawable.ic_enlarge), stringResource(R.string.photo_zoom) + ", " + name) }
    }
}
