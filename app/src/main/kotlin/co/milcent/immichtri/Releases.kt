package co.milcent.immichtri

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

/** A published version of the app. */
data class Release(
    val version: String,
    val apk: String,
    /** SHA-256 given by GitHub, in lower case hexadecimal. */
    val digest: String,
)

/**
 * The releases of the app on GitHub, read without an account: GitHub learns the address of the phone, like
 * any site, and nothing else. Whether a file may be installed is decided by [ApkInstaller].
 */
class Releases(
    private val latest: String,
) {
    /** The version to update to, or null when there is none. */
    @Throws(IOException::class)
    fun newerThan(current: String): Release? {
        val answer = open(latest)?.use { it.readUpTo(MAX_ANSWER) } ?: return null
        val release =
            try {
                JSON.decodeFromString(GithubRelease.serializer(), answer.decodeToString())
            } catch (e: SerializationException) {
                throw IOException("Unexpected answer", e)
            }
        val version = release.tag.removePrefix("v")
        val apk = release.assets.singleOrNull { it.name.endsWith(".apk") } ?: return null
        val digest = apk.digest?.removePrefix("sha256:")?.takeIf { it.length == 64 } ?: return null
        return Release(version, apk.url, digest).takeIf { isNewer(version, current) }
    }

    /** Writes the APK in [file], and fails unless it is exactly the published one. */
    @Throws(IOException::class)
    fun download(
        release: Release,
        file: File,
    ) {
        val hash = MessageDigest.getInstance("SHA-256")
        val input = open(release.apk) ?: throw IOException("The file is gone")
        input.use {
            file.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val read = it.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > MAX_APK) throw IOException("File too large")
                    hash.update(buffer, 0, read)
                    output.write(buffer, 0, read)
                }
            }
        }
        if (hash.digest().toHexString() != release.digest) throw IOException("Damaged file")
    }

    /** Null when there is nothing at this address: no release yet, or a private repository. */
    private fun open(address: String): InputStream? {
        var url = URI(address).toURL()
        repeat(MAX_REDIRECTS) {
            if (!isTrusted(url)) throw IOException("Unexpected address")
            val connection = url.openConnection() as HttpURLConnection
            // GitHub sends to its file server: each step is checked.
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10_000
            connection.readTimeout = 30_000
            when (val status = connection.responseCode) {
                200 -> {
                    return connection.inputStream
                }

                404 -> {
                    connection.disconnect()
                    return null
                }

                in 300..399 -> {
                    val next = connection.getHeaderField("Location") ?: throw IOException("Lost redirect")
                    connection.disconnect()
                    url = url.toURI().resolve(next).toURL()
                }

                else -> {
                    connection.disconnect()
                    throw IOException("Status $status")
                }
            }
        }
        throw IOException("Too many redirects")
    }

    private fun isTrusted(url: URL): Boolean {
        val home = URI(latest).toURL()
        // The address the app was built with is the only one that may be a test server.
        if (url.protocol == home.protocol && url.host == home.host && url.port == home.port) return true
        return url.protocol == "https" && url.port == -1 &&
            (url.host == "github.com" || url.host.endsWith(".githubusercontent.com"))
    }

    private fun InputStream.readUpTo(limit: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = read(buffer)
            if (read < 0) return output.toByteArray()
            output.write(buffer, 0, read)
            if (output.size() > limit) throw IOException("Answer too large")
        }
    }

    @Serializable
    private class GithubRelease(
        @SerialName("tag_name") val tag: String,
        val assets: List<GithubAsset> = emptyList(),
    )

    @Serializable
    private class GithubAsset(
        val name: String,
        @SerialName("browser_download_url") val url: String,
        val digest: String? = null,
    )

    companion object {
        private const val MAX_ANSWER = 1024 * 1024
        private const val MAX_APK = 200L * 1024 * 1024
        private const val MAX_REDIRECTS = 5
        private val JSON = Json { ignoreUnknownKeys = true }

        /** Both like "1.2.3"; anything else is never newer. */
        internal fun isNewer(
            version: String,
            current: String,
        ): Boolean {
            val new = numbers(version) ?: return false
            val old = numbers(current.substringBefore('-')) ?: return false
            return new.zip(old).firstOrNull { (a, b) -> a != b }?.let { (a, b) -> a > b } ?: false
        }

        private fun numbers(version: String): List<Int>? =
            version.split('.').map { it.toIntOrNull() ?: return null }.takeIf { it.size == 3 }
    }
}
