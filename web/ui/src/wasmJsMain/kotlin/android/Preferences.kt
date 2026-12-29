@file:Suppress("ktlint:standard:package-name")

package android.content

/** Small values that stay from one visit to the next. */
class SharedPreferences(
    private val name: String,
) {
    fun getBoolean(
        key: String,
        otherwise: Boolean,
    ) = read(key)?.toBooleanStrictOrNull() ?: otherwise

    fun getInt(
        key: String,
        otherwise: Int,
    ) = read(key)?.toIntOrNull() ?: otherwise

    fun getString(
        key: String,
        otherwise: String?,
    ) = read(key) ?: otherwise

    fun getStringSet(
        key: String,
        otherwise: Set<String>?,
    ) = read(key)?.let { it.split(',').filterTo(HashSet()) { value -> value.isNotEmpty() } } ?: otherwise

    /** Names of photos: none has a comma. */
    fun putStringSet(
        key: String,
        values: Set<String>,
    ) = write("$name.$key", values.joinToString(","))

    fun putBoolean(
        key: String,
        value: Boolean,
    ) = write("$name.$key", value.toString())

    fun putInt(
        key: String,
        value: Int,
    ) = write("$name.$key", value.toString())

    /** False when the browser has no room left. */
    fun putString(
        key: String,
        value: String,
    ) = write("$name.$key", value)

    fun remove(key: String) = forget("$name.$key")

    private fun read(key: String) = stored("$name.$key")
}

private fun stored(key: String): String? = js("localStorage.getItem(key)")

private fun write(
    key: String,
    value: String,
): Boolean = js("{ try { localStorage.setItem(key, value); return true; } catch (e) { return false; } }")

private fun forget(key: String): Unit = js("{ localStorage.removeItem(key); }")
