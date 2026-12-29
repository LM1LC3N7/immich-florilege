@file:Suppress("ktlint:standard:package-name")

package java.net

/** Only what says where a server is. */
class URI(
    text: String,
) {
    private val authority = text.substringAfter("://").takeWhile { it !in "/?#" }
    private val place = authority.substringAfterLast('@')
    val userInfo: String? = if ('@' in authority) authority.substringBeforeLast('@') else null
    val port: Int =
        PORT
            .find(place)
            ?.groupValues
            ?.get(1)
            ?.toInt() ?: -1
    val host: String? = place.replace(PORT, "").takeIf { HOST.matches(it) }

    private companion object {
        val PORT = Regex(":(\\d{1,5})$")
        val HOST = Regex("[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?\\.?|\\[[0-9A-Fa-f:.]+]")
    }
}
