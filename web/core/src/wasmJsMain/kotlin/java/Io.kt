@file:Suppress("ktlint:standard:package-name")

package java.io

open class IOException(
    message: String? = null,
    cause: Throwable? = null,
) : Exception(message, cause)
