@file:Suppress("ktlint:standard:package-name")

package java.util.concurrent

/** A page has one thread: nothing else to do. */
class ConcurrentHashMap<K, V>(
    private val map: MutableMap<K, V> = HashMap(),
) : MutableMap<K, V> by map {
    companion object {
        fun <T> newKeySet(): MutableSet<T> = HashSet()
    }
}
