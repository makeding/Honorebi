package com.beeregg2001.komorebi.data.network

import okhttp3.ConnectionPool
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigInteger
import java.net.InetAddress
import java.net.Socket
import java.security.Principal
import java.security.PublicKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Date
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.SSLSession
import javax.net.ssl.X509TrustManager
import java.lang.reflect.Proxy

class LocalNetworkTlsTest {

    @Test
    fun recognizesPrivateAndLocalIpv4AddressesOnly() {
        val local = listOf(
            "127.0.0.1",
            "127.255.255.254",
            "10.0.0.1",
            "10.255.255.254",
            "172.16.0.1",
            "172.31.255.254",
            "192.168.0.1",
            "192.168.100.254",
            "169.254.1.1",
            "100.64.0.1",
            "100.127.255.254",
        )
        val public = listOf(
            "8.8.8.8",
            "1.1.1.1",
            "172.15.255.255",
            "172.32.0.1",
            "192.167.1.1",
            "192.169.1.1",
            "100.63.255.255",
            "100.128.0.1",
            "169.253.1.1",
        )

        local.forEach { ip ->
            assertTrue("Expected $ip to be local", LocalNetworkTls.isLocalAddress(InetAddress.getByName(ip)))
            assertTrue("Expected literal $ip to be local", LocalNetworkTls.isLocalIpLiteral(ip))
        }
        public.forEach { ip ->
            assertFalse("Expected $ip to be public", LocalNetworkTls.isLocalAddress(InetAddress.getByName(ip)))
            assertFalse("Expected literal $ip to be public", LocalNetworkTls.isLocalIpLiteral(ip))
        }
    }

    @Test
    fun recognizesLocalIpv6AddressesAndRejectsPublicIpv6() {
        val local = listOf(
            "::1",
            "[::1]",
            "fe80::1",
            "febf::1",
            "fe80::1%eth0",
            "[fe80::1%wlan0]",
            "fc00::1",
            "fd12:3456:789a::1",
            "::ffff:192.168.1.10",
            "::ffff:10.0.0.5",
        )
        val public = listOf(
            "2001:4860:4860::8888",
            "2606:4700:4700::1111",
            "fbff::1",
            "fe7f::1",
            "fec0::1",
            "::ffff:8.8.8.8",
        )

        local.forEach { ip ->
            assertTrue("Expected literal $ip to be local", LocalNetworkTls.isLocalIpLiteral(ip))
        }
        public.forEach { ip ->
            assertFalse("Expected literal $ip to be public", LocalNetworkTls.isLocalIpLiteral(ip))
        }
    }

    @Test
    fun recognizesOnlyLocalHostnamesForHostnameFallback() {
        assertTrue(LocalNetworkTls.isLocalHostnameOrIp("localhost"))
        assertTrue(LocalNetworkTls.isLocalHostnameOrIp("LOCALHOST."))
        assertTrue(LocalNetworkTls.isLocalHostnameOrIp("nas.local"))
        assertTrue(LocalNetworkTls.isLocalHostnameOrIp("nas.local."))
        assertTrue(LocalNetworkTls.isLocalHostnameOrIp("192.168.1.10"))

        assertFalse(LocalNetworkTls.isLocalHostnameOrIp("example.com"))
        assertFalse(LocalNetworkTls.isLocalHostnameOrIp("192-168-1-10.local.konomi.tv"))
        assertFalse(LocalNetworkTls.isLocalHostnameOrIp("my.local.konomi.tv"))
        assertFalse(LocalNetworkTls.isLocalHostnameOrIp("evil-local"))
        assertFalse(LocalNetworkTls.isLocalHostnameOrIp(""))
    }

    @Test
    fun trustManagerAllowsSelfSignedOnlyForLocalSocketWithCertificateChain() {
        val rejectingDelegate = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                throw CertificateException("untrusted")
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val tm = LocalNetworkTrustManager(rejectingDelegate, isEnabled = { true })
        val chain = arrayOf(stubCertificate())

        val localSocket = socketWithAddress("192.168.1.10")
        tm.checkServerTrusted(chain, "RSA", localSocket) // must not throw

        val disabledTm = LocalNetworkTrustManager(rejectingDelegate, isEnabled = { false })
        assertThrowsCertificateException {
            disabledTm.checkServerTrusted(chain, "RSA", localSocket)
        }

        val publicSocket = socketWithAddress("8.8.8.8")
        assertThrowsCertificateException {
            tm.checkServerTrusted(chain, "RSA", publicSocket)
        }
        assertThrowsCertificateException {
            tm.checkServerTrusted(emptyArray(), "RSA", localSocket)
        }
        assertThrowsCertificateException {
            tm.checkServerTrusted(chain, "RSA")
        }
    }

    @Test
    fun hostnameVerifierFallsBackOnlyForLocalHostsAndRespectsDelegate() {
        val rejectAll = HostnameVerifier { _, _ -> false }
        val allowAll = HostnameVerifier { _, _ -> true }
        val dummySession = Proxy.newProxyInstance(
            SSLSession::class.java.classLoader,
            arrayOf(SSLSession::class.java),
        ) { _, _, _ -> null } as SSLSession

        val strict = LocalNetworkHostnameVerifier(rejectAll, isEnabled = { true })
        assertTrue(strict.verify("192.168.1.10", dummySession))
        assertTrue(strict.verify("nas.local", dummySession))
        assertTrue(strict.verify("localhost", dummySession))
        assertFalse(strict.verify("example.com", dummySession))
        assertFalse(strict.verify("8.8.8.8", dummySession))
        assertFalse(strict.verify("192-168-1-10.local.konomi.tv", dummySession))

        val disabled = LocalNetworkHostnameVerifier(rejectAll, isEnabled = { false })
        assertFalse(disabled.verify("192.168.1.10", dummySession))
        assertFalse(disabled.verify("localhost", dummySession))

        val passing = LocalNetworkHostnameVerifier(allowAll, isEnabled = { false })
        assertTrue(passing.verify("example.com", dummySession))
    }

    @Test
    fun purposeScopedClientUsesLocalNetworkTlsPolicyAndDefaultsOff() {
        val client = purposeScopedHttpClient(ConnectionPool())
        assertSame(LocalNetworkTls.hostnameVerifier, client.hostnameVerifier)
        assertSame(LocalNetworkTls.sslSocketFactory, client.sslSocketFactory)
        assertFalse(LocalNetworkTls.isEnabled())
    }

    private fun socketWithAddress(ip: String): Socket {
        val addr = InetAddress.getByName(ip)
        return object : Socket() {
            override fun getInetAddress(): InetAddress = addr
        }
    }

    private fun assertThrowsCertificateException(block: () -> Unit) {
        var threw = false
        try {
            block()
        } catch (_: CertificateException) {
            threw = true
        }
        assertTrue("Expected CertificateException to be thrown", threw)
    }

    private fun stubCertificate(): X509Certificate = object : X509Certificate() {
        override fun hasUnsupportedCriticalExtension(): Boolean = false
        override fun getCriticalExtensionOIDs(): MutableSet<String> = mutableSetOf()
        override fun getNonCriticalExtensionOIDs(): MutableSet<String> = mutableSetOf()
        override fun getExtensionValue(oid: String?): ByteArray? = null
        override fun getEncoded(): ByteArray = byteArrayOf()
        override fun verify(key: PublicKey?) = Unit
        override fun verify(key: PublicKey?, sigProvider: String?) = Unit
        override fun toString(): String = "stub"
        override fun getPublicKey(): PublicKey = throw UnsupportedOperationException()
        override fun checkValidity() = Unit
        override fun checkValidity(date: Date?) = Unit
        override fun getVersion(): Int = 3
        override fun getSerialNumber(): BigInteger = BigInteger.ONE
        override fun getIssuerDN(): Principal = throw UnsupportedOperationException()
        override fun getSubjectDN(): Principal = throw UnsupportedOperationException()
        override fun getNotBefore(): Date = Date(0)
        override fun getNotAfter(): Date = Date(Long.MAX_VALUE)
        override fun getTBSCertificate(): ByteArray = byteArrayOf()
        override fun getSignature(): ByteArray = byteArrayOf()
        override fun getSigAlgName(): String = "SHA256withRSA"
        override fun getSigAlgOID(): String = "1.2.840.113549.1.1.11"
        override fun getSigAlgParams(): ByteArray? = null
        override fun getIssuerUniqueID(): BooleanArray? = null
        override fun getSubjectUniqueID(): BooleanArray? = null
        override fun getKeyUsage(): BooleanArray? = null
        override fun getBasicConstraints(): Int = -1
    }
}
