@file:Suppress("ktlint:standard:package-name")

package java.util

object Base64 {
    fun getDecoder() = this

    fun decode(text: String?): ByteArray =
        kotlin.io.encoding.Base64
            .decode(requireNotNull(text))
}
