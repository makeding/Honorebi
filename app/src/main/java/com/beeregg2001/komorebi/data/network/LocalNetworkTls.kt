package com.beeregg2001.komorebi.data.network

import okhttp3.OkHttpClient
import okhttp3.internal.tls.OkHostnameVerifier
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.Socket
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSession
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509ExtendedTrustManager
import javax.net.ssl.X509TrustManager

/**
 * Allows self-signed or mismatched TLS certificates strictly for local/private network peers:
 * RFC 1918 (10/8, 172.16/12, 192.168/16), loopback (127/8, ::1), link-local (169.254/16, fe80::/10),
 * RFC 4193 IPv6 ULA (fc00::/7), and RFC 6598 CGNAT/Tailscale (100.64/10).
 * Public hosts always undergo standard platform trust-store and hostname verification.
 */
internal object LocalNetworkTls {
    private val enabled = AtomicBoolean(false)

    fun isEnabled(): Boolean = enabled.get()

    fun setEnabled(value: Boolean) {
        enabled.set(value)
    }

    private val platformTrustManager: X509TrustManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        factory.init(null as KeyStore?)
        factory.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
            ?: throw IllegalStateException("No platform X509TrustManager available")
    }

    val trustManager: X509TrustManager by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        LocalNetworkTrustManager(platformTrustManager, ::isEnabled)
    }

    val sslSocketFactory: SSLSocketFactory by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustManager), SecureRandom())
        }.socketFactory
    }

    val hostnameVerifier: HostnameVerifier = LocalNetworkHostnameVerifier(OkHostnameVerifier, ::isEnabled)

    fun configure(builder: OkHttpClient.Builder) {
        builder.sslSocketFactory(sslSocketFactory, trustManager)
        builder.hostnameVerifier(hostnameVerifier)
    }

    fun isLocalAddress(address: InetAddress?): Boolean {
        if (address == null) return false
        return when (address) {
            is Inet4Address -> isLocalIpv4Bytes(address.address)
            is Inet6Address -> isLocalIpv6Bytes(address.address)
            else -> false
        }
    }

    fun isLocalHostnameOrIp(rawHost: String?): Boolean {
        val host = normalizeHost(rawHost) ?: return false
        if (host == "localhost" || host.endsWith(".local")) return true
        return isLocalIpLiteral(host)
    }

    fun isLocalIpLiteral(rawHost: String?): Boolean {
        val host = normalizeHost(rawHost) ?: return false
        parseIpv4Literal(host)?.let { return isLocalIpv4Bytes(it) }
        return parseIpv6LiteralAddress(host)?.let { isLocalAddress(it) } ?: false
    }

    private fun normalizeHost(rawHost: String?): String? {
        if (rawHost.isNullOrBlank()) return null
        var host = rawHost.trim()
        if (host.startsWith("[") && host.endsWith("]") && host.length >= 2) {
            host = host.substring(1, host.length - 1)
        }
        val zoneIndex = host.indexOf('%')
        if (zoneIndex >= 0) {
            host = host.substring(0, zoneIndex)
        }
        while (host.endsWith('.')) {
            host = host.dropLast(1)
        }
        return host.lowercase().ifEmpty { null }
    }

    internal fun isLocalIpv4Bytes(bytes: ByteArray): Boolean {
        if (bytes.size != 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        return when {
            b0 == 127 -> true // Loopback 127.0.0.0/8
            b0 == 10 -> true // RFC 1918 10.0.0.0/8
            b0 == 172 && b1 in 16..31 -> true // RFC 1918 172.16.0.0/12
            b0 == 192 && b1 == 168 -> true // RFC 1918 192.168.0.0/16
            b0 == 169 && b1 == 254 -> true // Link-local 169.254.0.0/16
            b0 == 100 && b1 in 64..127 -> true // RFC 6598 CGNAT / Tailscale 100.64.0.0/10
            else -> false
        }
    }

    internal fun isLocalIpv6Bytes(bytes: ByteArray): Boolean {
        if (bytes.size != 16) return false
        // ::1 loopback
        val isLoopback = (0..14).all { bytes[it].toInt() == 0 } && bytes[15].toInt() == 1
        if (isLoopback) return true
        // ::ffff:0:0/96 IPv4-mapped IPv6 address
        val isIpv4Mapped = (0..9).all { bytes[it].toInt() == 0 } &&
            (bytes[10].toInt() and 0xFF) == 0xFF &&
            (bytes[11].toInt() and 0xFF) == 0xFF
        if (isIpv4Mapped) {
            return isLocalIpv4Bytes(bytes.copyOfRange(12, 16))
        }
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        // fc00::/7 Unique Local Address (RFC 4193)
        if ((b0 and 0xFE) == 0xFC) return true
        // fe80::/10 Link-Local (RFC 4291)
        if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return true
        return false
    }

    private fun parseIpv4Literal(host: String): ByteArray? {
        val parts = host.split('.')
        if (parts.size != 4) return null
        val out = ByteArray(4)
        for (i in 0..3) {
            val part = parts[i]
            if (part.isEmpty() || part.length > 3 || !part.all { it in '0'..'9' }) return null
            val value = part.toIntOrNull() ?: return null
            if (value !in 0..255) return null
            out[i] = value.toByte()
        }
        return out
    }

    private fun parseIpv6LiteralAddress(host: String): InetAddress? {
        if (!host.contains(':')) return null
        if (!host.all { it in '0'..'9' || it in 'a'..'f' || it == ':' || it == '.' }) return null
        return try {
            InetAddress.getByName(host)
        } catch (_: Exception) {
            null
        }
    }
}

internal class LocalNetworkTrustManager(
    private val delegate: X509TrustManager,
    private val isEnabled: () -> Boolean = { true },
) : X509ExtendedTrustManager() {

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        delegate.checkClientTrusted(chain, authType)
    }

    override fun checkClientTrusted(
        chain: Array<out X509Certificate>?,
        authType: String?,
        socket: Socket?,
    ) {
        if (delegate is X509ExtendedTrustManager) {
            delegate.checkClientTrusted(chain, authType, socket)
        } else {
            delegate.checkClientTrusted(chain, authType)
        }
    }

    override fun checkClientTrusted(
        chain: Array<out X509Certificate>?,
        authType: String?,
        engine: SSLEngine?,
    ) {
        if (delegate is X509ExtendedTrustManager) {
            delegate.checkClientTrusted(chain, authType, engine)
        } else {
            delegate.checkClientTrusted(chain, authType)
        }
    }

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        // Without a socket/engine peer address, never bypass certificate verification.
        delegate.checkServerTrusted(chain, authType)
    }

    override fun checkServerTrusted(
        chain: Array<out X509Certificate>?,
        authType: String?,
        socket: Socket?,
    ) {
        try {
            if (delegate is X509ExtendedTrustManager) {
                delegate.checkServerTrusted(chain, authType, socket)
            } else {
                delegate.checkServerTrusted(chain, authType)
            }
        } catch (e: CertificateException) {
            if (isEnabled() && !chain.isNullOrEmpty() && LocalNetworkTls.isLocalAddress(socket?.inetAddress)) {
                return
            }
            throw e
        }
    }

    override fun checkServerTrusted(
        chain: Array<out X509Certificate>?,
        authType: String?,
        engine: SSLEngine?,
    ) {
        try {
            if (delegate is X509ExtendedTrustManager) {
                delegate.checkServerTrusted(chain, authType, engine)
            } else {
                delegate.checkServerTrusted(chain, authType)
            }
        } catch (e: CertificateException) {
            if (isEnabled() && !chain.isNullOrEmpty() && LocalNetworkTls.isLocalIpLiteral(engine?.peerHost)) {
                return
            }
            throw e
        }
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = delegate.acceptedIssuers
}

internal class LocalNetworkHostnameVerifier(
    private val delegate: HostnameVerifier,
    private val isEnabled: () -> Boolean = { true },
) : HostnameVerifier {
    override fun verify(hostname: String?, session: SSLSession?): Boolean {
        if (delegate.verify(hostname, session)) return true
        return isEnabled() && LocalNetworkTls.isLocalHostnameOrIp(hostname)
    }
}
