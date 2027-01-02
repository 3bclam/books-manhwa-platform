package com.booksmanhwa.platform.extensions.runtime

import com.booksmanhwa.platform.core.model.BookFormat
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.ReadingDirection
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
    fun archiveOrgPipelineResolvesSearchMetadataAndPublicEpubPdf() = runTest {
        val (server, executor, baseUrl) = testServer("mock.archive.example")
        try {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return when (request.url.encodedPath) {
                        "/advancedsearch.php" -> MockResponse.Builder()
                            .code(200)
                            .body("""{"response":{"numFound":25,"docs":[{"identifier":"sample-ar","title":"كتاب تجريبي","creator":["مؤلف أول"],"language":"ara"}]}}""")
                            .build()
                        "/metadata/sample-ar" -> MockResponse.Builder()
                            .code(200)
                            .body("""{"metadata":{"title":"كتاب تجريبي","creator":"مؤلف أول","language":"ara"},"files":[{"name":"book file.epub","private":"false"},{"name":"secret.epub","private":"true"},{"name":"book.pdf"}]}""")
                            .build()
                        else -> MockResponse.Builder().code(404).build()
                    }
                }
            }
            val desc = BuiltInCatalog.gutendexDescriptor.copy(
                id = "org.booksmanhwa.ext.archive_arabic_pd",
                supportedLanguages = setOf("ar"),
                defaultReadingDirection = ReadingDirection.RTL,
                permissions = ExtensionPermissions(
                    networkDomains = setOf("mock.archive.example"),
                    capabilities = setOf(ExtensionCapability.NETWORK_HTTPS, ExtensionCapability.HTML_PARSE_HOST)
                )
            )
            val spec = DeclarativePipelineSpec(
                mode = DeclarativeMode.ARCHIVE_ORG_BOOKS,
                searchUrlTemplate = "$baseUrl/advancedsearch.php?q={query}&page={page}",
                detailsUrlTemplate = "$baseUrl/metadata/{id}",
                contentType = ContentType.BOOK,
                defaultReadingDirection = ReadingDirection.RTL,
                defaultLanguageTag = "ar",
                assetBaseUrl = baseUrl
            )
            val runtime = DeclarativePipelineRuntime(desc, spec, HostCapabilityBroker(desc, executor))
            val search = (runtime.search(SearchQuery("كتاب")) as ExtensionResult.Success).data
            assertTrue(search.hasNextPage)
            assertEquals("sample-ar", search.items.first().externalId)
            assertEquals("ar", search.items.first().languageTag)
            assertEquals("$baseUrl/services/img/sample-ar", search.items.first().coverUrl)

            val details = (runtime.getDetails("sample-ar") as ExtensionResult.Success).data
            assertEquals(2, details.chapters.size)
            assertTrue(details.chapters.first().sourceUrl!!.endsWith("book%20file.epub"))
            assertFalse(details.chapters.any { it.sourceUrl!!.contains("secret.epub") })
        } finally {
            server.close()
        }
    }

    @Test
    fun wikisourceArabicPipelineSendsUserAgentReturnsRtlTextAndEpubExport() = runTest {
        val (server, executor, baseUrl) = testServer("mock.wikisource.example")
        var capturedUserAgent: String? = null
        try {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    capturedUserAgent = request.headers["User-Agent"]
                    val action = request.url.queryParameter("action")
                    return when (action) {
                        "query" -> MockResponse.Builder()
                            .code(200)
                            .body("""{"query":{"searchinfo":{"totalhits":1},"search":[{"title":"كليلة ودمنة","snippet":"<span>كتاب عربي قديم</span>"}]}}""")
                            .build()
                        "parse" -> MockResponse.Builder()
                            .code(200)
                            .body("""{"parse":{"displaytitle":"كليلة ودمنة","text":{"*":"<div dir=\"rtl\"><p>كان يا ما كان</p><script>bad()</script></div>"}}}""")
                            .build()
                        else -> MockResponse.Builder().code(404).build()
                    }
                }
            }
            val desc = BuiltInCatalog.gutendexDescriptor.copy(
                id = "org.booksmanhwa.ext.arabic_wikisource",
                supportedLanguages = setOf("ar"),
                defaultReadingDirection = ReadingDirection.RTL,
                permissions = ExtensionPermissions(
                    networkDomains = setOf("mock.wikisource.example"),
                    capabilities = setOf(ExtensionCapability.NETWORK_HTTPS, ExtensionCapability.HTML_PARSE_HOST)
                )
            )
            val spec = DeclarativePipelineSpec(
                mode = DeclarativeMode.WIKISOURCE_ARABIC,
                searchUrlTemplate = "$baseUrl/w/api.php?action=query&list=search&srsearch={query}&sroffset={offset}&format=json",
                detailsUrlTemplate = "$baseUrl/w/api.php?action=parse&page={id}&prop=text|displaytitle&format=json",
                epubExportUrlTemplate = "$baseUrl/export?lang=ar&format=epub&page={id}",
                defaultLanguageTag = "ar",
                defaultReadingDirection = ReadingDirection.RTL,
                assetBaseUrl = baseUrl
            )
            val runtime = DeclarativePipelineRuntime(desc, spec, HostCapabilityBroker(desc, executor))
            val sr = (runtime.search(SearchQuery("كليلة")) as ExtensionResult.Success).data
            assertEquals(1, sr.items.size)
            assertEquals("كليلة ودمنة", sr.items.first().title)
            assertTrue(capturedUserAgent?.startsWith("BooksManhwaPlatform/") == true)

            val doc = (runtime.getChapterPayload("كليلة ودمنة", "html") as ExtensionResult.Success).data as ChapterPayload.TextDocument
            assertEquals("ar", doc.languageTag)
            assertTrue(doc.plainText.contains("كان يا ما كان"))
            assertFalse(doc.sanitizedHtml.contains("<script"))

            val epub = (runtime.getChapterPayload("كليلة ودمنة", "epub") as ExtensionResult.Success).data as ChapterPayload.BinaryAssetDescriptor
            assertEquals(BookFormat.EPUB, epub.format)
            assertTrue(epub.downloadUrl.contains("format=epub"))
        } finally {
            server.close()
        }
    }

    @Test
    fun pepperCarrotComicPipelineFiltersLanguagesAndBuildsOrderedPages() = runTest {
        val (server, executor, baseUrl) = testServer("mock.peppercarrot.example")
        try {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return MockResponse.Builder()
                        .code(200)
                        .body(
                            """
                            [
                              {"name":"ep01_Potion-of-Flight","total_pages":3,"translated_languages":["ar","en"]},
                              {"name":"ep39_The-Tavern","total_pages":2,"translated_languages":["en"]}
                            ]
                            """.trimIndent()
                        )
                        .build()
                }
            }
            val desc = BuiltInCatalog.gutendexDescriptor.copy(
                id = "org.booksmanhwa.ext.peppercarrot_comics",
                supportedTypes = setOf(ContentType.MANHWA, ContentType.MANGA),
                supportedLanguages = setOf("en", "ar"),
                defaultReadingDirection = ReadingDirection.VERTICAL_STRIP,
                permissions = ExtensionPermissions(
                    networkDomains = setOf("mock.peppercarrot.example"),
                    capabilities = setOf(ExtensionCapability.NETWORK_HTTPS)
                )
            )
            val spec = DeclarativePipelineSpec(
                mode = DeclarativeMode.PEPPER_CARROT_COMIC,
                searchUrlTemplate = "$baseUrl/0_sources/episodes.json",
                contentType = ContentType.MANHWA,
                defaultReadingDirection = ReadingDirection.VERTICAL_STRIP,
                assetBaseUrl = "$baseUrl/0_sources"
            )
            val runtime = DeclarativePipelineRuntime(desc, spec, HostCapabilityBroker(desc, executor))
            val all = (runtime.search(SearchQuery("pepper")) as ExtensionResult.Success).data
            assertEquals(2, all.items.size)
            assertEquals(ContentType.MANHWA, all.items.first().contentType)

            val arOnly = (runtime.search(SearchQuery("pepper", languageTag = "ar")) as ExtensionResult.Success).data
            assertEquals(1, arOnly.items.size)
            assertEquals("ep01_Potion-of-Flight", arOnly.items.first().externalId)

            val arPages = (runtime.getChapterPayload("ep01_Potion-of-Flight", "ar") as ExtensionResult.Success).data as ChapterPayload.ImagePageList
            assertEquals(3, arPages.pageUrls.size)
            assertEquals(ReadingDirection.RTL, arPages.defaultDirection)
            assertTrue(arPages.pageUrls[0].endsWith("ar_Pepper-and-Carrot_by-David-Revoy_E01P01.jpg"))
            assertTrue(arPages.pageUrls[2].endsWith("ar_Pepper-and-Carrot_by-David-Revoy_E01P03.jpg"))

            val enPages = (runtime.getChapterPayload("ep01_Potion-of-Flight", "en") as ExtensionResult.Success).data as ChapterPayload.ImagePageList
            assertEquals(ReadingDirection.VERTICAL_STRIP, enPages.defaultDirection)
            assertTrue(enPages.pageUrls[0].endsWith("en_Pepper-and-Carrot_by-David-Revoy_E01P01.jpg"))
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
    @Test
    fun jsonApiSupportsSourcePageHandoffAndWrappedDetailsPayload() = runTest {
        val (server, executor, baseUrl) = testServer("mock.ketabonline.example")
        try {
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val body = when (request.url.encodedPath) {
                        "/books" -> """{"code":200,"data":[{"id":123,"title":"كتاب تجريبي","authors":[{"name":"مؤلف"}],"description":"وصف","lang":"ar","files":{"pdf":{"url":"$baseUrl/files/123.pdf"}}}],"links":{"next":"page-2"}}"""
                        "/books/123" -> """{"code":200,"data":{"id":123,"title":"كتاب تجريبي","authors":[{"name":"مؤلف"}],"description":"وصف","lang":"ar","files":{"pdf":{"url":"$baseUrl/files/123.pdf"}}}}"""
                        else -> return MockResponse.Builder().code(404).build()
                    }
                    return MockResponse.Builder()
                        .code(200)
                        .addHeader("Content-Type", "application/json")
                        .body(body)
                        .build()
                }
            }
            val descriptor = BuiltInCatalog.gutendexDescriptor.copy(
                id = "org.booksmanhwa.ext.ketabonline",
                name = "KetabOnline",
                supportedLanguages = setOf("ar"),
                defaultReadingDirection = ReadingDirection.RTL,
                permissions = ExtensionPermissions(
                    networkDomains = setOf("mock.ketabonline.example"),
                    capabilities = setOf(ExtensionCapability.NETWORK_HTTPS)
                )
            )
            val spec = DeclarativePipelineSpec(
                mode = DeclarativeMode.JSON_API,
                searchUrlTemplate = "$baseUrl/books?q={query}&page={page}",
                detailsUrlTemplate = "$baseUrl/books/{id}",
                sourcePageUrlTemplate = "$baseUrl/ar/books/{id}",
                defaultLanguageTag = "ar",
                defaultReadingDirection = ReadingDirection.RTL,
                jsonMapping = JsonFieldMapping(
                    resultsArrayPath = "data",
                    nextPageField = "links.next",
                    creatorPath = "authors.0.name",
                    summaryPath = "description",
                    languagePath = "lang",
                    pdfUrlPath = "files.pdf.url"
                )
            )
            val runtime = DeclarativePipelineRuntime(descriptor, spec, HostCapabilityBroker(descriptor, executor))
            val search = (runtime.search(SearchQuery("كتاب")) as ExtensionResult.Success).data
            assertEquals(1, search.items.size)
            assertEquals("$baseUrl/ar/books/123", search.items.single().sourcePageUrl)
            assertTrue(BookFormat.PDF in search.items.single().availableFormats)
            assertEquals("$baseUrl/files/123.pdf", search.items.single().downloadUrl)

            val details = (runtime.getDetails("123") as ExtensionResult.Success).data
            assertEquals("كتاب تجريبي", details.title)
            assertEquals("$baseUrl/ar/books/123", details.sourcePageUrl)
            assertEquals(BookFormat.PDF, details.chapters.single().format)
            val payload = runtime.getChapterPayload("123", "pdf")
            assertTrue(payload is ExtensionResult.Success)
            assertTrue((payload as ExtensionResult.Success).data is ChapterPayload.BinaryAssetDescriptor)
        } finally {
            server.close()
        }
    }

}
