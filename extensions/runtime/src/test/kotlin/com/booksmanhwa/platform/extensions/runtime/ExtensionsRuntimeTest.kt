package com.booksmanhwa.platform.extensions.runtime

import com.booksmanhwa.platform.core.model.BookFormat
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.network.AddressPolicy
import com.booksmanhwa.platform.core.network.BoundedRedirectExecutor
import com.booksmanhwa.platform.core.network.SafeHttpClientFactory
import com.booksmanhwa.platform.extensions.api.ChapterPayload
import com.booksmanhwa.platform.extensions.api.ExtensionCapability
import com.booksmanhwa.platform.extensions.api.ExtensionDescriptor
import com.booksmanhwa.platform.extensions.api.ExtensionErrorCode
import com.booksmanhwa.platform.extensions.api.ExtensionPermissions
import com.booksmanhwa.platform.extensions.api.ExtensionResult
import com.booksmanhwa.platform.extensions.api.SearchQuery
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.Dns
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class ExtensionsRuntimeTest {

    private val allowLoopbackForTest = object : AddressPolicy {
        override fun isBlockedLiteralHost(host: String): Boolean = host.isBlank()
        override fun isGloballyRoutable(address: InetAddress): Boolean = true
    }

    private fun testServer(hostName: String): Triple<MockWebServer, BoundedRedirectExecutor, String> {
        val cert = HeldCertificate.Builder()
            .addSubjectAlternativeName(hostName)
            .addSubjectAlternativeName("127.0.0.1")
            .build()
        val serverCerts = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val server = MockWebServer().apply {
            useHttps(serverCerts.sslSocketFactory())
            start()
        }
        val localDns = Dns { listOf(InetAddress.getByName("127.0.0.1")) }
        val client = SafeHttpClientFactory.createUntrustedClient(
            dnsDelegate = localDns,
            addressPolicy = allowLoopbackForTest,
            sslSocketFactory = clientCerts.sslSocketFactory(),
            trustManager = clientCerts.trustManager
        )
        return Triple(server, BoundedRedirectExecutor(client, allowLoopbackForTest), "https://$hostName:${server.port}")
    }

    @Test
    fun brokerBlocksUndeclaredCapabilityAndDisallowedDomainAndEnforcesKvQuota() = runTest {
        val (server, executor, baseUrl) = testServer("mock.broker.example")
        try {
            val noNetDescriptor = ExtensionDescriptor(
                id = "org.test.nonet",
                name = "No Net",
                author = "Tester",
                versionName = "1.0.0",
                versionCode = 1,
                supportedTypes = setOf(ContentType.BOOK),
                supportedLanguages = setOf("en"),
                permissions = ExtensionPermissions(
                    networkDomains = setOf("allowed.example.org"),
                    capabilities = setOf(ExtensionCapability.EXTENSION_KV_STORE)
                )
            )
            val broker = HostCapabilityBroker(
                descriptor = noNetDescriptor,
                httpExecutor = executor,
                kvStore = BoundedInMemoryKvStore(maxTotalBytesPerExtension = 32)
            )
            val denied = broker.httpGet("$baseUrl/secret")
            assertTrue(denied is ExtensionResult.Failure && denied.error.code == ExtensionErrorCode.PERMISSION_DENIED)

            val htmlDenied = broker.parseHtmlText("<p>hi</p>", "p")
            assertTrue(htmlDenied is ExtensionResult.Failure && htmlDenied.error.code == ExtensionErrorCode.PERMISSION_DENIED)

            assertTrue(broker.kvPut("k1", "hello") is ExtensionResult.Success)
            assertEquals("hello", (broker.kvGet("k1") as ExtensionResult.Success).data)
            val quotaExceeded = broker.kvPut("k2", "x".repeat(64))
            assertTrue(quotaExceeded is ExtensionResult.Failure && quotaExceeded.error.code == ExtensionErrorCode.QUOTA_EXCEEDED)

            val netDescriptor = noNetDescriptor.copy(
                id = "org.test.limited",
                permissions = ExtensionPermissions(
                    networkDomains = setOf("allowed.example.org"),
                    capabilities = setOf(ExtensionCapability.NETWORK_HTTPS)
                )
            )
            val netBroker = HostCapabilityBroker(netDescriptor, executor)
            val domainDenied = netBroker.httpGet("$baseUrl/blocked")
            assertTrue(domainDenied is ExtensionResult.Failure && domainDenied.error.code == ExtensionErrorCode.DOMAIN_NOT_ALLOWED)
        } finally {
            server.close()
        }
    }

    @Test
    fun declarativeJsonPipelineExecutesSearchDetailsAndSanitizedHtmlChapter() = runTest {
        val (server, executor, baseUrl) = testServer("mock.gutendex.example")
        try {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return when (request.url.encodedPath) {
                        "/books" -> MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "application/json")
                            .body(
                                """
                                {
                                  "count": 1,
                                  "next": "$baseUrl/books?page=2",
                                  "results": [{
                                    "id": 1342,
                                    "title": "Pride and Prejudice",
                                    "authors": [{"name": "Austen, Jane"}],
                                    "summaries": ["Classic novel"],
                                    "languages": ["en"],
                                    "subjects": ["Fiction"],
                                    "formats": {
                                      "application/epub+zip": "$baseUrl/ebooks/1342.epub",
                                      "text/html": "$baseUrl/ebooks/1342.html",
                                      "image/jpeg": "$baseUrl/covers/1342.jpg"
                                    }
                                  }]
                                }
                                """.trimIndent()
                            )
                            .build()
                        "/books/1342" -> MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "application/json")
                            .body(
                                """
                                {
                                  "id": 1342,
                                  "title": "Pride and Prejudice",
                                  "authors": [{"name": "Austen, Jane"}],
                                  "languages": ["en"],
                                  "formats": {
                                    "application/epub+zip": "$baseUrl/ebooks/1342.epub",
                                    "text/html": "$baseUrl/ebooks/1342.html"
                                  }
                                }
                                """.trimIndent()
                            )
                            .build()
                        "/ebooks/1342.html" -> MockResponse.Builder()
                            .code(200)
                            .addHeader("Content-Type", "text/html; charset=utf-8")
                            .body("""<html><body><p dir="rtl">فصل تجريبي</p><script>evil()</script></body></html>""")
                            .build()
                        else -> MockResponse.Builder().code(404).build()
                    }
                }
            }
            val testDescriptor = BuiltInCatalog.gutendexDescriptor.copy(
                permissions = ExtensionPermissions(
                    networkDomains = setOf("mock.gutendex.example"),
                    capabilities = setOf(ExtensionCapability.NETWORK_HTTPS, ExtensionCapability.HTML_PARSE_HOST)
                )
            )
            val spec = BuiltInCatalog.gutendexSpec.copy(
                searchUrlTemplate = "$baseUrl/books?search={query}&page={page}",
                detailsUrlTemplate = "$baseUrl/books/{id}"
            )
            val runtime = DeclarativePipelineRuntime(
                descriptor = testDescriptor,
                spec = spec,
                host = HostCapabilityBroker(testDescriptor, executor)
            )

            val searchRes = runtime.search(SearchQuery("pride"))
            assertTrue(searchRes is ExtensionResult.Success)
            val page = (searchRes as ExtensionResult.Success).data
            assertTrue(page.hasNextPage)
            assertEquals(1, page.items.size)
            assertEquals("Pride and Prejudice", page.items[0].title)
            assertEquals("Austen, Jane", page.items[0].creator)
            assertTrue(BookFormat.EPUB in page.items[0].availableFormats)

            val epubPayload = runtime.getChapterPayload("1342", "epub")
            assertTrue(epubPayload is ExtensionResult.Success)
            assertTrue((epubPayload as ExtensionResult.Success).data is ChapterPayload.BinaryAssetDescriptor)

            val htmlPayload = runtime.getChapterPayload("1342", "html")
            assertTrue(htmlPayload is ExtensionResult.Success)
            val doc = (htmlPayload as ExtensionResult.Success).data as ChapterPayload.TextDocument
            assertTrue(doc.sanitizedHtml.contains("فصل تجريبي"))
            assertFalse(doc.sanitizedHtml.contains("<script"))
        } finally {
            server.close()
        }
    }

    @Test
    fun brokerRejectsRedirectToDisallowedDomainAndStripsAmbientHeaders() = runTest {
        val (server, executor, baseUrl) = testServer("mock.source.example")
        try {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return if (request.url.encodedPath == "/redirect") {
                        MockResponse.Builder()
                            .code(302)
                            .addHeader("Location", "https://evil.example.org/steal")
                            .build()
                    } else {
                        val hasCookie = request.headers["Cookie"] != null
                        val hasAuth = request.headers["Authorization"] != null
                        MockResponse.Builder().code(200).body("cookie=$hasCookie,auth=$hasAuth").build()
                    }
                }
            }
            val descriptor = BuiltInCatalog.gutendexDescriptor.copy(
                permissions = ExtensionPermissions(
                    networkDomains = setOf("mock.source.example"),
                    capabilities = setOf(ExtensionCapability.NETWORK_HTTPS)
                )
            )
            val broker = HostCapabilityBroker(descriptor, executor)

            val redirRes = broker.httpGet("$baseUrl/redirect")
            assertTrue(redirRes is ExtensionResult.Failure && redirRes.error.code == ExtensionErrorCode.DOMAIN_NOT_ALLOWED)

            val echoRes = broker.httpGet(
                "$baseUrl/echo",
                headers = mapOf("Cookie" to "secret=1", "Authorization" to "Bearer tok")
            )
            assertTrue(echoRes is ExtensionResult.Success)
            assertEquals("cookie=false,auth=false", String((echoRes as ExtensionResult.Success).data))
        } finally {
            server.close()
        }
    }
}
