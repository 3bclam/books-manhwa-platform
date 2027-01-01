package com.booksmanhwa.platform.core.network

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Dns
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress

class BoundedRedirectExecutorTest {

    private lateinit var serverA: MockWebServer
    private lateinit var serverB: MockWebServer
    private lateinit var clientCerts: HandshakeCertificates

    /**
     * Test-only AddressPolicy allowing loopback solely for MockWebServer TLS tests.
     * Production SafeHttpClientFactory always defaults to strict IanaIpAddressPolicy.
     */
    private val loopbackTestPolicy = object : AddressPolicy {
        override fun isGloballyRoutable(address: InetAddress): Boolean = true
        override fun isBlockedLiteralHost(host: String): Boolean = host.isBlank()
    }

    @Before
    fun setUp() {
        val cert = HeldCertificate.Builder()
            .addSubjectAlternativeName("a.example.test")
            .addSubjectAlternativeName("b.example.test")
            .addSubjectAlternativeName("127.0.0.1")
            .build()
        val serverCerts = HandshakeCertificates.Builder()
            .heldCertificate(cert)
            .build()
        clientCerts = HandshakeCertificates.Builder()
            .addTrustedCertificate(cert.certificate)
            .build()

        serverA = MockWebServer().apply {
            useHttps(serverCerts.sslSocketFactory())
            start()
        }
        serverB = MockWebServer().apply {
            useHttps(serverCerts.sslSocketFactory())
            start()
        }
    }

    @After
    fun tearDown() {
        serverA.close()
        serverB.close()
    }

    private fun newExecutor(rateLimiter: DomainRateLimiter? = null): BoundedRedirectExecutor {
        val localDns = Dns { listOf(InetAddress.getByName("127.0.0.1")) }
        val client = SafeHttpClientFactory.createUntrustedClient(
            dnsDelegate = localDns,
            addressPolicy = loopbackTestPolicy,
            sslSocketFactory = clientCerts.sslSocketFactory(),
            trustManager = clientCerts.trustManager
        )
        return BoundedRedirectExecutor(client = client, addressPolicy = loopbackTestPolicy, rateLimiter = rateLimiter)
    }

    @Test
    fun stripsCredentialsOnCrossOriginHostAndPortRedirects() = runTest {
        val exec = newExecutor()
        serverA.enqueue(
            MockResponse.Builder()
                .code(302)
                .addHeader("Location", "https://b.example.test:${serverB.port}/target")
                .build()
        )
        serverB.enqueue(
            MockResponse.Builder().code(200).body("ok").build()
        )
        val res = exec.execute(
            NetworkRequest(
                url = "https://a.example.test:${serverA.port}/start",
                headers = mapOf(
                    "Authorization" to "Bearer secret-tok",
                    "Proxy-Authorization" to "Basic secret-proxy",
                    "Cookie" to "sid=123",
                    "Cookie2" to "sid2=456",
                    "Accept" to "application/json"
                )
            )
        )
        assertTrue(res is NetworkResult.Success)
        val targetReq = serverB.takeRequest()
        assertNull(targetReq.headers["Authorization"])
        assertNull(targetReq.headers["Proxy-Authorization"])
        assertNull(targetReq.headers["Cookie"])
        assertNull(targetReq.headers["Cookie2"])
        assertEquals("application/json", targetReq.headers["Accept"])
    }

    @Test
    fun keepsHeadersOnSameOriginRedirectAndDropsOnPortChange() = runTest {
        val exec = newExecutor()
        serverA.enqueue(
            MockResponse.Builder().code(302).addHeader("Location", "/same-origin").build()
        )
        serverA.enqueue(
            MockResponse.Builder().code(302).addHeader("Location", "https://a.example.test:${serverB.port}/other-port").build()
        )
        serverB.enqueue(MockResponse.Builder().code(200).body("done").build())

        val res = exec.execute(
            NetworkRequest(
                url = "https://a.example.test:${serverA.port}/init",
                headers = mapOf("Authorization" to "Bearer tok", "Cookie" to "c=1")
            )
        )
        assertTrue(res is NetworkResult.Success)
        serverA.takeRequest()
        val sameHop = serverA.takeRequest()
        assertEquals("Bearer tok", sameHop.headers["Authorization"])
        assertEquals("c=1", sameHop.headers["Cookie"])
        val portHop = serverB.takeRequest()
        assertNull(portHop.headers["Authorization"])
        assertNull(portHop.headers["Cookie"])
    }

    @Test
    fun rejectsHttpDowngradeUserinfoAllowlistAndMaxRedirects() = runTest {
        val exec = newExecutor()
        val httpRes = exec.execute(NetworkRequest(url = "http://a.example.test:${serverA.port}/"))
        assertEquals(NetworkErrorCode.HTTPS_REQUIRED, (httpRes as NetworkResult.Failure).code)

        val userInfoRes = exec.execute(NetworkRequest(url = "https://user:pass@a.example.test:${serverA.port}/"))
        assertEquals(NetworkErrorCode.USERINFO_FORBIDDEN, (userInfoRes as NetworkResult.Failure).code)

        serverA.enqueue(
            MockResponse.Builder().code(302).addHeader("Location", "http://a.example.test:${serverA.port}/plain").build()
        )
        val downRes = exec.execute(NetworkRequest(url = "https://a.example.test:${serverA.port}/redir"))
        assertEquals(NetworkErrorCode.HTTPS_REQUIRED, (downRes as NetworkResult.Failure).code)

        serverA.enqueue(
            MockResponse.Builder().code(302).addHeader("Location", "https://b.example.test:${serverB.port}/evil").build()
        )
        val allowRes = exec.execute(
            NetworkRequest(
                url = "https://a.example.test:${serverA.port}/start",
                isDomainAllowed = { it == "a.example.test" }
            )
        )
        assertEquals(NetworkErrorCode.DOMAIN_NOT_ALLOWED, (allowRes as NetworkResult.Failure).code)

        repeat(3) {
            serverA.enqueue(MockResponse.Builder().code(302).addHeader("Location", "/loop").build())
        }
        val loopRes = exec.execute(NetworkRequest(url = "https://a.example.test:${serverA.port}/loop", maxRedirects = 2))
        assertEquals(NetworkErrorCode.TOO_MANY_REDIRECTS, (loopRes as NetworkResult.Failure).code)
    }

    @Test
    fun enforcesNoCookiesNoImplicitAuthByteCapsAndNotModified() = runTest {
        val exec = newExecutor()
        serverA.enqueue(MockResponse.Builder().code(200).addHeader("Set-Cookie", "track=1").body("first").build())
        serverA.enqueue(MockResponse.Builder().code(200).body("second").build())
        exec.execute(NetworkRequest(url = "https://a.example.test:${serverA.port}/1"))
        exec.execute(NetworkRequest(url = "https://a.example.test:${serverA.port}/2"))
        serverA.takeRequest()
        assertNull(serverA.takeRequest().headers["Cookie"])

        serverA.enqueue(MockResponse.Builder().code(401).addHeader("WWW-Authenticate", "Basic realm=test").body("no").build())
        val authRes = exec.execute(NetworkRequest(url = "https://a.example.test:${serverA.port}/401"))
        assertEquals(401, (authRes as NetworkResult.Success).statusCode)

        serverA.enqueue(MockResponse.Builder().code(200).body("1234567890123456").build())
        val capRes = exec.execute(NetworkRequest(url = "https://a.example.test:${serverA.port}/big", maxResponseBytes = 8))
        assertEquals(NetworkErrorCode.RESPONSE_TOO_LARGE, (capRes as NetworkResult.Failure).code)

        serverA.enqueue(MockResponse.Builder().code(304).addHeader("ETag", "\"v1\"").build())
        val nmRes = exec.execute(NetworkRequest(url = "https://a.example.test:${serverA.port}/etag", ifNoneMatch = "\"v1\""))
        assertEquals("\"v1\"", (nmRes as NetworkResult.NotModified).etag)
    }

    @Test
    fun productionFactoryUsesStrictPolicyAndRejectsLoopback() = runTest {
        val strictClient = SafeHttpClientFactory.createUntrustedClient()
        val strictExec = BoundedRedirectExecutor(client = strictClient)
        val res = strictExec.execute(NetworkRequest(url = "https://127.0.0.1:${serverA.port}/"))
        assertEquals(NetworkErrorCode.BLOCKED_ADDRESS, (res as NetworkResult.Failure).code)
    }

    @Test
    fun tokenBucketRateLimiterDelaysDeterministically() = runTest {
        var clockMs = 1_000L
        var totalSlept = 0L
        val limiter = DomainRateLimiter(
            capacity = 2,
            refillPerSecond = 2.0,
            nowMillis = { clockMs },
            sleepMillis = { ms ->
                totalSlept += ms
                clockMs += ms
            }
        )
        limiter.acquire("books.example.org")
        limiter.acquire("books.example.org")
        assertEquals(0L, totalSlept)
        limiter.acquire("books.example.org")
        assertEquals(500L, totalSlept)
    }
}
