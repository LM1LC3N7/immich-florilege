package androidx.compose.ui.res

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import co.milcent.florilege.COLORS
import co.milcent.florilege.Dictionary
import co.milcent.florilege.icon

@Composable
fun stringResource(
    id: Int,
    vararg values: Any,
): String = Dictionary.of(LocalContext.current.language).text(id, values)

@Composable
fun pluralStringResource(
    id: Int,
    count: Int,
    vararg values: Any,
): String = Dictionary.of(LocalContext.current.language).plural(id, count, values)

@Composable
fun stringArrayResource(id: Int): Array<String> = Dictionary.of(LocalContext.current.language).list(id)

@Composable
fun painterResource(id: Int): Painter = rememberVectorPainter(remember(id) { checkNotNull(icon(id)) })

@Composable
fun colorResource(id: Int) = Color(COLORS.getValue(id))
