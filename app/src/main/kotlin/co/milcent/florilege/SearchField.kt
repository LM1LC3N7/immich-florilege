package co.milcent.florilege

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import java.text.Normalizer

/** Albums shown at once. */
internal const val ALBUMS = 15

/** Round like the buttons, on the block: a place to write, that does not weigh more than the albums under it. */
@Composable
internal fun SearchField(
    text: String,
    onText: (String) -> Unit,
) {
    val name = stringResource(R.string.selection_search)
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(colors.surface)
            .padding(start = 20.dp, end = if (text.isEmpty()) 28.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_search), null, tint = colors.onSurfaceVariant)
        TextField(
            value = text,
            onValueChange = onText,
            // The words in the empty field say it, until something is written over them.
            modifier = Modifier.weight(1f).semantics { if (text.isNotEmpty()) contentDescription = name },
            placeholder = { Text(name) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            colors =
                TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
        )
        if (text.isNotEmpty()) {
            IconButton({ onText("") }) {
                Icon(painterResource(R.drawable.ic_close), stringResource(R.string.search_clear))
            }
        }
    }
}

/** The rest of a long list, a few at a time. */
@Composable
internal fun MoreAlbums(
    left: Int,
    onMore: () -> Unit,
) {
    if (left <= 0) return
    val more = minOf(left, ALBUMS)
    OutlinedButton(onMore, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
        Text(pluralStringResource(R.plurals.selection_more, more, more))
    }
}

/** Word by word, and without the accents, which are long to type: "mamie noel" finds "Noël chez Mamie". */
internal fun String.isFoundWith(text: String): Boolean {
    val name = plain()
    return text.plain().split(' ').all { it in name }
}

/** An album made for the figures says so: "Florilège", "Stats de la famille". Whole words: a "station" is a holiday. */
internal fun String.isForFigures() = plain().split(WORDS).any { it in FIGURES }

private fun String.plain() = Normalizer.normalize(lowercase(), Normalizer.Form.NFD).replace(ACCENTS, "").trim()

private val ACCENTS = Regex("\\p{Mn}+")
private val WORDS = Regex("[^a-z]+")
private val FIGURES =
    setOf("florilege", "stat", "stats", "statistique", "statistiques", "statistics", "score", "scores")
