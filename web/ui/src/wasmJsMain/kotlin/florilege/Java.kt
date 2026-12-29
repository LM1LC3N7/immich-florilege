package co.milcent.florilege

import kotlin.math.roundToLong

/** For the shared code, which names the one of Java. */
internal object Math {
    fun floorDiv(
        a: Long,
        b: Long,
    ) = a.floorDiv(b)

    fun round(value: Double) = value.roundToLong()
}
