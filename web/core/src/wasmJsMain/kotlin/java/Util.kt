@file:Suppress("ktlint:standard:package-name")

package java.util

object Base64 {
    fun getDecoder() = this

    fun decode(text: String?): ByteArray =
        kotlin.io.encoding.Base64
            .decode(requireNotNull(text))
}

class TimeZone private constructor(
    /** "Europe/Paris". */
    val id: String,
) {
    companion object {
        fun getDefault() = TimeZone(zone())
    }
}

private fun zone(): String = js("Intl.DateTimeFormat().resolvedOptions().timeZone || ''")
