package com.booksmanhwa.platform.repository.catalog

import com.booksmanhwa.platform.core.model.BookAvailability
import com.booksmanhwa.platform.core.model.BookFormat
import com.booksmanhwa.platform.core.model.CatalogBook
import com.booksmanhwa.platform.core.model.LibraryCategory
import com.booksmanhwa.platform.core.model.LibraryEdition
import com.booksmanhwa.platform.core.model.OpenKnowledgeCatalogManifest
import com.booksmanhwa.platform.core.model.ProviderStatusState
import com.booksmanhwa.platform.core.network.AddressPolicy
import com.booksmanhwa.platform.core.network.BoundedRedirectExecutor
import com.booksmanhwa.platform.core.network.SafeHttpClientFactory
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class DigitalLibraryTest {

    private fun loopbackExecutor(): Pair<MockWebServer, BoundedRedirectExecutor> {
        val cert = HeldCertificate.Builder()
            .addSubjectAlternativeName("127.0.0.1")
            .addSubjectAlternativeName("localhost")
            .build()
        val server = MockWebServer().apply {
            useHttps(HandshakeCertificates.Builder().heldCertificate(cert).build().sslSocketFactory())
            start()
        }
        val allowAll = object : AddressPolicy {
            override fun isBlockedLiteralHost(host: String): Boolean = host.isBlank()
            override fun isGloballyRoutable(address: InetAddress): Boolean = true
        }
        val localDns = Dns { listOf(InetAddress.getByName("127.0.0.1")) }
        val clientCerts = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val okHttp = SafeHttpClientFactory.createUntrustedClient(
            dnsDelegate = localDns,
            addressPolicy = allowAll,
            sslSocketFactory = clientCerts.sslSocketFactory(),
            trustManager = clientCerts.trustManager
        )
        return server to BoundedRedirectExecutor(okHttp, allowAll)
    }

    @Test
    fun schemaValidatorRejectsDownloadUrlOnCommercialBooksAndRequiresOpenLicenseOnFullReadable() {
        val illegalCommercial = CatalogBook(
            bookId = "comm:atomic",
            title = "Atomic Habits",
            authors = listOf("James Clear"),
            availability = BookAvailability.PURCHASE_REQUIRED,
            license = "All rights reserved",
            sourceProvider = "Open Library",
            sourceUrl = "https://openlibrary.org/works/OL17930368W",
            downloadUrl = "https://example.com/pirated.epub"
        )
        assertTrue(CatalogSchemaValidator.validateBook(illegalCommercial).any { it.contains("NOT expose a direct downloadUrl") })

        val missingLicense = CatalogBook(
            bookId = "pd:test",
            title = "Open Book",
            authors = listOf("Author"),
            availability = BookAvailability.FULL_READABLE,
            license = "Unknown License",
            sourceProvider = "Archive.org",
            sourceUrl = "https://archive.org/details/example",
            downloadUrl = "https://archive.org/download/example/book.epub"
        )
        assertTrue(CatalogSchemaValidator.validateBook(missingLicense).any { it.contains("open/public-domain license") })

        val validCommercial = illegalCommercial.copy(
            downloadUrl = null,
            isbn = "9780735211292",
            purchaseLinks = DigitalLibraryConfig.buildLegalLinks("Atomic Habits", "James Clear", "9780735211292", "/works/OL17930368W")
        )
        val validOpen = missingLicense.copy(
            license = "US Public Domain",
            sha256 = "a".repeat(64)
        )
        val manifest = OpenKnowledgeCatalogManifest(
            repositoryId = DigitalLibraryConfig.REPOSITORY_ID,
            name = DigitalLibraryConfig.DISPLAY_NAME,
            description = "Test catalog",
            updatedAt = "2027-01-02T00:00:00Z",
            books = listOf(validCommercial, validOpen)
        )
        assertTrue(CatalogSchemaValidator.validateManifest(manifest).isValid)
    }

    @Test
    fun deduplicatorPrefersFullReadableAndMergesMetadataAndLinks() {
        val commercial = CatalogBook(
            bookId = "ol:1",
            title = "Meditations",
            authors = listOf("Marcus Aurelius"),
            description = "Classic Stoic philosophy.",
            coverUrl = "https://covers.openlibrary.org/b/id/1-L.jpg",
            isbn = "9780140449334",
            availability = BookAvailability.PURCHASE_REQUIRED,
            license = "Metadata",
            sourceProvider = "Open Library",
            sourceUrl = "https://openlibrary.org/works/OL1W",
            categories = listOf(LibraryCategory.PHILOSOPHY)
        )
        val publicDomain = CatalogBook(
            bookId = "ia:med",
            title = "Meditations",
            authors = listOf("Marcus Aurelius"),
            isbn = "9780140449334",
            primaryFormat = BookFormat.EPUB,
            availability = BookAvailability.FULL_READABLE,
            license = "US Public Domain",
            sourceProvider = "Internet Archive",
            sourceUrl = "https://archive.org/details/themeditationsof55317gut",
            downloadUrl = "https://archive.org/download/themeditationsof55317gut/pg55317-images.epub",
            editions = listOf(
                LibraryEdition(
                    editionId = "ed1",
                    formatLabel = "EPUB",
                    bookFormat = BookFormat.EPUB,
                    label = "EPUB",
                    languageTag = "en",
                    availability = BookAvailability.FULL_READABLE,
                    downloadUrl = "https://archive.org/download/themeditationsof55317gut/pg55317-images.epub",
                    sourceProvider = "Archive.org",
                    license = "US Public Domain"
                )
            )
        )
        val merged = CatalogSchemaValidator.deduplicate(listOf(commercial, publicDomain))
        assertEquals(1, merged.size)
        assertEquals(BookAvailability.FULL_READABLE, merged.first().availability)
        assertEquals("Classic Stoic philosophy.", merged.first().description)
        assertEquals(listOf(LibraryCategory.PHILOSOPHY), merged.first().categories)
    }

    @Test
    fun searchAggregatesProvidersClassifiesAtomicHabitsAndHandlesGoogle429() = runTest {
        val (server, executor) = loopbackExecutor()
        try {
            val base = "https://127.0.0.1:${server.port}"
            val service = DigitalLibraryService(
                httpExecutor = executor,
                endpoints = DigitalLibraryEndpoints(
                    staticCatalogUrl = "$base/catalog.json",
                    openLibraryBaseUrl = "$base/ol",
                    archiveOrgBaseUrl = "$base/ia",
                    wikisourceArBaseUrl = "$base/ws",
                    wikisourceExportBaseUrl = "$base/wsexport",
                    googleBooksBaseUrl = "$base/gb",
                    allowLocalTestHosts = true
                )
            )

            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.target
                    return when {
                        path.startsWith("/catalog.json") -> MockResponse.Builder()
                            .code(200)
                            .body(
                                """{"schemaVersion":1,"repositoryId":"org.booksmanhwa.open-knowledge","name":"Open Knowledge Library","description":"d","updatedAt":"2027-01-02T00:00:00Z","books":[]}"""
                            )
                            .build()
                        path.startsWith("/ol/search.json") -> MockResponse.Builder()
                            .code(200)
                            .body(
                                """{"numFound":1,"docs":[{"key":"/works/OL17930368W","title":"Atomic Habits","author_name":["James Clear"],"ebook_access":"printdisabled","cover_i":12539702,"isbn":["9780735211292"],"publisher":["Avery"],"first_publish_year":2016,"edition_count":44,"subject":["Self-Help","Habit"],"language":["eng"]}]}"""
                            )
                            .build()
                        path.startsWith("/ia/advancedsearch.php") -> MockResponse.Builder()
                            .code(200)
                            .body("""{"response":{"numFound":0,"docs":[]}}""")
                            .build()
                        path.startsWith("/ws/w/api.php") -> MockResponse.Builder()
                            .code(200)
                            .body("""{"query":{"searchinfo":{"totalhits":0},"search":[]}}""")
                            .build()
                        path.startsWith("/gb/books/v1/volumes") -> MockResponse.Builder()
                            .code(429)
                            .body("Too Many Requests")
                            .build()
                        else -> MockResponse.Builder().code(404).build()
                    }
                }
            }

            val page = service.searchBooks("Atomic Habits")
            assertEquals(1, page.items.size)
            val book = page.items.first()
            assertEquals("Atomic Habits", book.title)
            assertEquals(BookAvailability.LEGAL_LENDING, book.availability)
            assertNull(book.downloadUrl)
            assertTrue(book.purchaseLinks.any { it.kind == "buy" })
            val gbStatus = page.providerStatuses.first { it.providerId == "googlebooks" }
            assertEquals(ProviderStatusState.RATE_LIMITED, gbStatus.state)
        } finally {
            server.close()
        }
    }

    @Test
    fun languageDetectorAndOnlineTranslatorWorkAsExpected() = runTest {
        assertEquals("ar", LanguageDetector.detect("العادات الذرية طريقك لاكتساب عادات إيجابية"))
        assertEquals("en", LanguageDetector.detect("Small changes lead to remarkable results."))
        assertEquals("en", LanguageDetector.defaultTargetFor("ar"))
        assertEquals("ar", LanguageDetector.defaultTargetFor("en"))

        val (server, executor) = loopbackExecutor()
        try {
            server.enqueue(
                MockResponse.Builder()
                    .code(200)
                    .body("""{"responseStatus":200,"responseData":{"translatedText":"مرحبا بالعالم"}}""")
                    .build()
            )
            val tr = MyMemoryOnlineTranslator(
                executor,
                baseUrl = "https://127.0.0.1:${server.port}"
            )
            val res = tr.translate("Hello world", "en", "ar").getOrThrow()
            assertEquals("مرحبا بالعالم", res.translatedText)
            assertFalse(res.isOffline)
        } finally {
            server.close()
        }
    }

    @Test
    fun wikisourceHtmlStrippingDecodesNumericEntitiesAndPreservesBlockSpacing() = runTest {
        val (server, executor) = loopbackExecutor()
        try {
            val service = DigitalLibraryService(
                httpExecutor = executor,
                endpoints = DigitalLibraryEndpoints(
                    staticCatalogUrl = "https://127.0.0.1:${server.port}/catalog.json",
                    allowLocalTestHosts = true
                )
            )
            val cleaned = service.stripHtmlToPlainText(
                "<p>&#8203;حي بن يقظان&#8203;</p><p>&#160;المؤلف&#160;ابن طفيل</p><div>حي بن يقظان</div><div>ابن طفيل</div><p>&amp;#8203;نص&nbsp;نظيف&#x200B;</p>"
            )
            assertFalse("Raw &#8203; leaked: $cleaned", cleaned.contains("8203"))
            assertFalse("Raw &#160; leaked: $cleaned", cleaned.contains("160"))
            assertFalse("Raw &nbsp; leaked: $cleaned", cleaned.contains("&nbsp;"))
            assertFalse("Adjacent divs merged: $cleaned", cleaned.contains("يقظانابن"))
            assertTrue("Expected spaced author line in: $cleaned", cleaned.contains("المؤلف ابن طفيل"))
            assertTrue("Expected separated div lines in: $cleaned", Regex("حي بن يقظان\\n+ابن طفيل").containsMatchIn(cleaned))
            assertTrue("Expected clean text in: $cleaned", cleaned.contains("نص نظيف"))
        } finally {
            server.close()
        }
    }

    @Test
    fun arabicBrowseDisablesEnglishStandardEbooksFeed() = runTest {
        val (server, executor) = loopbackExecutor()
        try {
            val base = "https://127.0.0.1:${server.port}"
            val service = DigitalLibraryService(
                httpExecutor = executor,
                endpoints = DigitalLibraryEndpoints(
                    staticCatalogUrl = "$base/catalog.json",
                    standardEbooksFeedUrl = "$base/se-atom.xml",
                    allowLocalTestHosts = true
                )
            )
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    return when {
                        request.target.startsWith("/catalog.json") -> MockResponse.Builder()
                            .code(200)
                            .body(
                                """{"schemaVersion":1,"repositoryId":"org.booksmanhwa.open-knowledge","name":"Open Knowledge Library","description":"d","updatedAt":"2027-01-02T00:00:00Z","books":[{"bookId":"ws:test","title":"حي بن يقظان","authors":["ابن طفيل"],"languageTag":"ar","availability":"FULL_READABLE","license":"Public Domain","sourceProvider":"Arabic Wikisource","sourceUrl":"https://ar.wikisource.org/wiki/test","downloadUrl":"https://ws-export.wmcloud.org/?page=test&format=epub"}]}"""
                            )
                            .build()
                        else -> MockResponse.Builder().code(200).body("<feed><entry><id>https://standardebooks.org/ebooks/jane-austen/emma</id><title>Emma</title></entry></feed>").build()
                    }
                }
            }
            val page = service.searchBooks("", languageFilter = "ar")
            assertEquals(1, page.items.size)
            assertEquals("ar", page.items.first().languageTag)
            val seStatus = page.providerStatuses.first { it.providerId == "standardebooks" }
            assertEquals(ProviderStatusState.DISABLED, seStatus.state)
        } finally {
            server.close()
        }
    }
}
