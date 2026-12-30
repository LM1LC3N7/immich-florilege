package co.milcent.florilege.engine

import kotlin.math.PI

/** For the shared code, which names the one of Java. */
internal object Math {
    fun toRadians(degrees: Double) = degrees / 180 * PI

    fun toDegrees(radians: Double) = radians * 180 / PI
}
