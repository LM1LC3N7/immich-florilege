package co.milcent.florilege

import androidx.compose.ui.Modifier
import java.util.Locale
import kotlin.math.roundToLong

/** For the shared code, which names the one of Java. */
internal object Math {
    fun floorDiv(
        a: Long,
        b: Long,
    ) = a.floorDiv(b)

    fun floorMod(
        a: Int,
        b: Int,
    ) = a.mod(b)

    fun round(value: Double) = value.roundToLong()
}

/** The browser draws its own back gesture. */
internal fun Modifier.followsBack() = this

internal fun Char.titlecase(
    @Suppress("unused") locale: Locale,
) = titlecase()
