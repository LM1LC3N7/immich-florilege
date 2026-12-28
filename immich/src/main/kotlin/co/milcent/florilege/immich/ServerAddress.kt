package co.milcent.florilege.immich

import java.net.URI

/** Turns what a person types ("photos.famille.fr", a pasted page...) into addresses to try, best first. */
object ServerAddress {
    private const val IMMICH_PORT = 2283

    fun candidates(typed: String): List<String> {
        val text = typed.trim().trimEnd('/')
        if (text.isEmpty() || text.any { it.isWhitespace() }) return emptyList()
        val scheme = text.substringBefore("://", "").lowercase()
        if (scheme !in setOf("", "http", "https")) return emptyList()
        val uri = runCatching { URI("https://" + text.substringAfter("://")) }.getOrNull() ?: return emptyList()
        val host = uri.host ?: return emptyList()
        if (uri.userInfo != null) return emptyList()
        val port = uri.port
        val https = "https://$host" + if (port > 0) ":$port" else ""
        // Without encryption the password would travel in clear: only for who asks for it, and only inside the home.
        // Never in silence: somebody on the same network could block https to read the password.
        if (scheme != "http" || !isHome(host)) return listOf(https)
        return if (port > 0) listOf("http://$host:$port") else listOf("http://$host", "http://$host:$IMMICH_PORT")
    }

    /** An Immich at home seldom has https, and only the person can ask to do without: worth telling when it fails. */
    fun mayNeedHttp(typed: String): Boolean =
        "://" !in typed && candidates(typed).any { isHome(it.substringAfter("://").replace(PORT, "")) }

    private val PORT = Regex(":\\d+$")

    /** Private addresses and the names that only exist on a home network. */
    fun isHome(host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        val bytes = h.split('.').mapNotNull { it.toIntOrNull()?.takeIf { n -> n in 0..255 } }
        if (bytes.size == 4 && h.count { it == '.' } == 3) {
            return bytes[0] == 10 || bytes[0] == 127 || (bytes[0] == 192 && bytes[1] == 168) ||
                (bytes[0] == 172 && bytes[1] in 16..31) || (bytes[0] == 100 && bytes[1] in 64..127)
        }
        if (h.startsWith("[")) return h == "[::1]" || h.startsWith("[fd") || h.startsWith("[fe80")
        return '.' !in h || HOME_SUFFIXES.any(h::endsWith)
    }

    private val HOME_SUFFIXES = listOf(".local", ".lan", ".home", ".home.arpa", ".internal")
}
