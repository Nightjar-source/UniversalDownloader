package com.karrar.downloadmanager.core.security

import com.karrar.downloadmanager.core.model.AppError
import com.karrar.downloadmanager.core.model.AppErrorException
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.InetAddress
import java.net.Inet4Address
import java.net.Inet6Address
import java.util.Locale

/**
 * Validates untrusted link input and blocks SSRF at both parse time and DNS time.
 * Redirects are protected because OkHttp resolves every hop through [SafeDns].
 */
object UrlGuard {

    private const val MAX_URL_LENGTH = 4096
    private val BLOCKED_HOST_SUFFIXES = listOf(
        ".localhost", ".local", ".internal", ".localdomain", ".home.arpa"
    )

    fun validate(rawInput: String): HttpUrl {
        val input = rawInput.trim()
        if (input.isEmpty() || input.length > MAX_URL_LENGTH) throw AppErrorException(AppError.InvalidHost)

        if (input.contains("://")) {
            val rawScheme = input.substringBefore("://").lowercase(Locale.ROOT).trim()
            if (rawScheme != "http" && rawScheme != "https") {
                throw AppErrorException(AppError.UnsupportedScheme)
            }
        }
        val withScheme = if (input.contains("://")) input else "https://$input"
        val url = withScheme.toHttpUrlOrNull() ?: throw AppErrorException(AppError.InvalidHost)
        val scheme = url.scheme.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") {
            throw AppErrorException(AppError.UnsupportedScheme)
        }
        if (url.username.isNotEmpty() || url.password.isNotEmpty()) {
            throw AppErrorException(AppError.UnsupportedScheme)
        }
        val host = url.host.lowercase(Locale.ROOT)
        if (host.isEmpty()) throw AppErrorException(AppError.InvalidHost)
        if (host == "localhost" || BLOCKED_HOST_SUFFIXES.any { host.endsWith(it) }) {
            throw AppErrorException(AppError.BlockedHost)
        }
        if (isBlockedLiteral(host)) throw AppErrorException(AppError.BlockedHost)
        return url
    }

    fun validateOrNull(rawInput: String): HttpUrl? = try {
        validate(rawInput)
    } catch (_: AppErrorException) {
        null
    }

    private fun isBlockedLiteral(host: String): Boolean {
        val h = host.removePrefix("[").removeSuffix("]")
        val asIp = parseIpLiteral(h) ?: return false
        return isUnsafeAddress(asIp)
    }

    private fun parseIpLiteral(host: String): InetAddress? = try {
        InetAddress.getByName(host)
    } catch (_: Exception) {
        null
    }

    internal fun isUnsafeAddress(address: InetAddress): Boolean {
        if (address.isLoopbackAddress || address.isLinkLocalAddress ||
            address.isSiteLocalAddress || address.isMulticastAddress || address.isAnyLocalAddress
        ) return true
        return when (address) {
            is Inet4Address -> {
                val b = address.address
                b[0] == 0.toByte() || b[0] == 10.toByte() ||
                    (b[0] == 172.toByte() && b[1] in 16..31) ||
                    (b[0] == 192.toByte() && b[1] == 168.toByte()) ||
                    (b[0] == 169.toByte() && b[1] == 254.toByte()) ||
                    (b[0] == 100.toByte() && b[1] in 64..127) ||
                    (b[0].toInt() and 0xFF) >= 224
            }
            is Inet6Address -> {
                val b = address.address
                (b[0] == 0xfc.toByte() || b[0] == 0xfd.toByte()) || // unique local
                    (b[0] == 0xfe.toByte() && (b[1].toInt() and 0xc0) == 0x80) // link local
            }
            else -> true
        }
    }
}

/** DNS wrapper that fails resolution when any resolved address is private/loopback. */
object SafeDns : Dns {
    // OkHttp 5 renamed Dns.resolve to Dns.lookup.
    override fun lookup(hostname: String): List<InetAddress> {
        val resolved = Dns.SYSTEM.lookup(hostname)
        if (resolved.isEmpty()) throw java.net.UnknownHostException("No address for host")
        if (resolved.any { UrlGuard.isUnsafeAddress(it) }) {
            throw java.net.UnknownHostException("Blocked address for host")
        }
        return resolved
    }
}
