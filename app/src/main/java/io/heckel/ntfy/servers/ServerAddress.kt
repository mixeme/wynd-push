package io.heckel.ntfy.servers

import java.net.URI
import java.net.URISyntaxException

/**
 * Address rules for a Wynd push server.
 *
 * The deliverer only talks to public HTTPS servers: the server address is
 * shown to other UnifiedPush applications and must be reachable from the
 * internet. Normalization keeps the stored form stable: lowercase host,
 * no trailing slash, no default :443, no path or query.
 */
object ServerAddress {
    private const val MAX_URL_LENGTH = 2048
    private const val MAX_HOST_LENGTH = 253

    fun normalize(raw: String?): String? {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty() || value.length > MAX_URL_LENGTH) return null
        if (value.any { it.isWhitespace() }) return null

        val withScheme = if (value.contains("://")) value else "https://$value"
        val uri = try {
            URI(withScheme)
        } catch (_: URISyntaxException) {
            return null
        }

        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        if (uri.userInfo != null || uri.query != null || uri.fragment != null) return null
        val path = uri.path.orEmpty()
        if (path.isNotEmpty() && path != "/") return null

        val rawHost = uri.host ?: return null
        val host = rawHost.trimEnd('.').lowercase()
        if (host.isEmpty() || host.length > MAX_HOST_LENGTH) return null
        if (!isPublicHost(host)) return null

        val port = uri.port
        if (port != -1 && (port < 1 || port > 65535)) return null
        return if (port == -1 || port == 443) "https://$host" else "https://$host:$port"
    }

    fun isPublicHost(rawHost: String): Boolean {
        val host = rawHost.trimEnd('.').lowercase()
        if (host.isEmpty()) return false
        if (host == "localhost" || host.endsWith(".localhost") || host.endsWith(".local")) return false
        if (host.contains(' ') || host.contains('_')) return false

        val ipv6 = host.removePrefix("[").removeSuffix("]")
        if (ipv6.contains(':')) {
            return !(ipv6 == "::" || ipv6 == "::1" ||
                ipv6.startsWith("fc") || ipv6.startsWith("fd") ||
                ipv6.startsWith("fe80") || ipv6.startsWith("ff"))
        }

        val parts = host.split('.')
        val isIpv4 = parts.size == 4 && parts.all { part ->
            part.isNotEmpty() && part.length <= 3 && part.all(Char::isDigit) &&
                (part.toIntOrNull() ?: -1) in 0..255
        }
        if (isIpv4) {
            val first = parts[0].toInt()
            val second = parts[1].toInt()
            return !(first == 0 || first == 10 || first == 127 ||
                (first == 169 && second == 254) ||
                (first == 172 && second in 16..31) ||
                (first == 192 && second == 168) ||
                (first == 100 && second in 64..127) ||
                first >= 224)
        }

        // A public name has at least one dot; single-label names are private.
        return parts.size >= 2 && parts.all { it.isNotEmpty() && !it.startsWith('-') && !it.endsWith('-') }
    }
}
