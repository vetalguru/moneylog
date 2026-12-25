package org.vetalguru.moneylog.client

import java.net.URI
import java.net.URISyntaxException

/**
 * The server's address as the user types it in Settings, made canonical:
 * scheme and host in lower case, no trailing slash, no query or fragment.
 * HTTPS anywhere. Plain HTTP only to a home-network address (a private
 * IPv4 address, one of Tailscale, a one-word host name like `nas`, or a
 * `.local`, `.lan` or `.home.arpa` name), so that the password never
 * crosses the internet unencrypted.
 */
object ServerUrl {
    sealed interface Result {
        data class Ok(val url: String) : Result
        data class Error(val reason: String) : Result
    }

    fun parse(input: String): Result {
        val s = input.trim()
        if (s.isEmpty()) return Result.Error("empty")
        val withScheme = if ("://" in s) s else "https://$s"
        val uri = try {
            URI(withScheme)
        } catch (_: URISyntaxException) {
            return Result.Error("invalid")
        }
        val scheme = uri.scheme?.lowercase() ?: return Result.Error("invalid")
        if (scheme != "https" && scheme != "http") return Result.Error("scheme")
        val host = uri.host?.lowercase() ?: return Result.Error("invalid")
        if (scheme == "http" && !isHomeNetwork(host)) return Result.Error("https_only")
        if (uri.rawQuery != null || uri.rawFragment != null || uri.rawUserInfo != null) return Result.Error("invalid")
        val port = if (uri.port == -1) "" else ":${uri.port}"
        val path = (uri.rawPath ?: "").trimEnd('/')
        return Result.Ok("$scheme://$host$port$path")
    }

    private val localSuffixes = listOf(".local", ".lan", ".home.arpa")

    /** RFC 1918 private IPv4 ranges, Tailscale's own and this very computer: the first octet and the second octet's range. */
    private val privateRanges = listOf(
        PrivateRange(first = 10, second = 0..255),
        PrivateRange(first = 100, second = 64..127),
        PrivateRange(first = 127, second = 0..255),
        PrivateRange(first = 172, second = 16..31),
        PrivateRange(first = 192, second = 168..168),
    )

    private data class PrivateRange(val first: Int, val second: IntRange)

    private const val IPV4_PARTS = 4
    private val octetDigits = 1..3
    private const val OCTET_MAX = 255
    private val octetValues = 0..OCTET_MAX

    /** True for a host that can only be on the home network. */
    fun isHomeNetwork(host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        val ip = ipv4(h)
        return when {
            h.isEmpty() -> false
            ip != null -> privateRanges.any { ip[0] == it.first && ip[1] in it.second }
            h.all { it.isDigit() || it == '.' } -> false
            '.' !in h -> true
            else -> localSuffixes.any { h.endsWith(it) && h.length > it.length }
        }
    }

    private fun ipv4(h: String): List<Int>? {
        val parts = h.split('.')
        if (parts.size != IPV4_PARTS) return null
        return parts.map { p ->
            val n = p.toIntOrNull()
            if (n == null || p.length !in octetDigits || n !in octetValues) return null
            n
        }
    }
}
