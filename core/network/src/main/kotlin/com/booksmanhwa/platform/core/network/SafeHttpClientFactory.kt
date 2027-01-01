package com.booksmanhwa.platform.core.network

import okhttp3.Authenticator
import okhttp3.ConnectionSpec
import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager

/**
 * Produces hardened OkHttp clients for untrusted repository and extension traffic:
 * - HTTPS only (ConnectionSpec.MODERN_TLS)
 * - ZERO ambient credentials (CookieJar.NO_COOKIES, Authenticator.NONE, proxyAuthenticator NONE)
 * - ZERO automatic redirects or implicit retries
 * - SsrfSafeDns enforcing IanaIpAddressPolicy (default-deny non-global-unicast)
 * - Hard timeouts: 10s connect, 15s read, 30s call
 */
object SafeHttpClientFactory {
    const val CONNECT_TIMEOUT_SECONDS: Long = 10L
    const val READ_TIMEOUT_SECONDS: Long = 15L
    const val CALL_TIMEOUT_SECONDS: Long = 30L

    fun createUntrustedClient(
        dnsDelegate: Dns = Dns.SYSTEM,
        addressPolicy: AddressPolicy = IanaIpAddressPolicy,
        sslSocketFactory: SSLSocketFactory? = null,
        trustManager: X509TrustManager? = null
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
            .cookieJar(CookieJar.NO_COOKIES)
            .authenticator(Authenticator.NONE)
            .proxyAuthenticator(Authenticator.NONE)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .callTimeout(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            .dns(SsrfSafeDns(delegate = dnsDelegate, policy = addressPolicy))

        if (sslSocketFactory != null && trustManager != null) {
            builder.sslSocketFactory(sslSocketFactory, trustManager)
        }
        return builder.build()
    }
}
