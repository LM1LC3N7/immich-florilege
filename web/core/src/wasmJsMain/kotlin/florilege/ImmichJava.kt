package co.milcent.florilege.immich

import kotlinx.coroutines.Dispatchers
import kotlin.reflect.KClass
import kotlin.time.Clock

// What the shared code calls by the name that it has on the phone.

internal object Math {
    fun floorDiv(
        a: Long,
        b: Long,
    ) = a.floorDiv(b)
}

internal object System {
    fun currentTimeMillis() = Clock.System.now().toEpochMilliseconds()
}

@Suppress("unused")
internal annotation class Throws(
    vararg val classes: KClass<out Throwable>,
)

/** A page has one thread, and nothing in it blocks. */
internal val Dispatchers.IO get() = Default

internal inline fun <T> synchronized(
    @Suppress("unused") lock: Any,
    action: () -> T,
) = action()

internal class OutOfMemoryError : Error()

/** One value for each: a page keeps far fewer of them. */
internal fun String.intern() = this
