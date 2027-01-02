package com.booksmanhwa.platform.repository.catalog

import com.booksmanhwa.platform.core.common.ArabicNormalizer
import com.booksmanhwa.platform.core.model.BookAvailability
import com.booksmanhwa.platform.core.model.BookFormat
import com.booksmanhwa.platform.core.model.CatalogBook
import com.booksmanhwa.platform.core.model.LibraryCategory
import com.booksmanhwa.platform.core.model.LibraryEdition
import com.booksmanhwa.platform.core.model.LibrarySearchPage
import com.booksmanhwa.platform.core.model.OpenKnowledgeCatalogManifest
import com.booksmanhwa.platform.core.model.ProviderQueryStatus
import com.booksmanhwa.platform.core.model.ProviderStatusState
import com.booksmanhwa.platform.core.network.BoundedRedirectExecutor
import com.booksmanhwa.platform.core.network.NetworkErrorCode
import com.booksmanhwa.platform.core.network.NetworkRequest
import com.booksmanhwa.platform.core.network.NetworkResult
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class DigitalLibraryEndpoints(
    val staticCatalogUrl: String = DigitalLibraryConfig.CATALOG_URL,
    val openLibraryBaseUrl: String = "https://openlibrary.org",
    val archiveOrgBaseUrl: String = "https://archive.org",
    val wikisourceArBaseUrl: String = "https://ar.wikisource.org",
    val wikisourceExportBaseUrl: String = "https://ws-export.wmcloud.org",
    val gutendexBaseUrl: String = "https://gutendex.com",
    val standardEbooksFeedUrl: String = "https://standardebooks.org/feeds/atom/new-releases",
    val googleBooksBaseUrl: String = "https://www.googleapis.com",
    val allowLocalTestHosts: Boolean = false
)

/**
 * Centralized Open Knowledge Library client independent of third-party extension repositories.
 * Queries the static curated index plus real legal public APIs (Open Library, Internet Archive
 * public-domain/Gutenberg collections, Arabic Wikisource, Gutendex, Standard Ebooks Atom metadata,
 * and optional Google Books with graceful HTTP 429 handling).
 */
class DigitalLibraryService(
    private val httpExecutor: BoundedRedirectExecutor,
    private val endpoints: DigitalLibraryEndpoints = DigitalLibraryEndpoints(),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val cacheTtlMs: Long = 10L * 60L * 1000L,
    private val optionalGoogleBooksApiKey: String? = null
) {
    private val json = Json { ignoreUnknownKeys = true }

    private data class CacheEntry<T>(val value: T, val expiresAtMs: Long)

    private val searchCache = ConcurrentHashMap<String, CacheEntry<LibrarySearchPage>>()
    private var cachedManifest: CacheEntry<OpenKnowledgeCatalogManifest>? = null

    private fun isAllowed(host: String): Boolean {
        if (endpoints.allowLocalTestHosts && (host == "127.0.0.1" || host == "localhost")) return true
        return DigitalLibraryConfig.isAllowedHost(host)
    }

    suspend fun fetchCuratedCatalog(forceRefresh: Boolean = false): Result<OpenKnowledgeCatalogManifest> {
        val now = clockMs()
        if (!forceRefresh) {
            cachedManifest?.takeIf { it.expiresAtMs > now }?.let { return Result.success(it.value) }
        }
        val res = getHttpsText(endpoints.staticCatalogUrl, maxBytes = 4L * 1024L * 1024L)
        return when (res) {
            is FetchOutcome.Failure -> Result.failure(IllegalStateException(res.message))
            is FetchOutcome.Ok -> runCatching {
                val manifest = json.decodeFromString<OpenKnowledgeCatalogManifest>(res.text)
                val check = CatalogSchemaValidator.validateManifest(manifest)
                require(check.isValid) { "Catalog validation failed: ${check.errors.joinToString("; ")}" }
                cachedManifest = CacheEntry(manifest, now + cacheTtlMs)
                manifest
            }
        }
    }

    suspend fun browseCategory(
        category: LibraryCategory,
        page: Int = 1,
        pageSize: Int = 20
    ): LibrarySearchPage {
        val curated = fetchCuratedCatalog().getOrNull()?.books
            ?.filter { category in it.categories }
            .orEmpty()

        val olStatusAndItems = if (category == LibraryCategory.ARABIC_NOVELS) {
            fetchArabicWikisource("رواية", limit = 10)
        } else {
            fetchOpenLibrarySubject(category, page, pageSize)
        }

        val combined = CatalogSchemaValidator.deduplicate(curated + olStatusAndItems.second)
        return LibrarySearchPage(
            items = combined,
            page = page,
            pageSize = pageSize,
            totalEstimate = maxOf(combined.size, olStatusAndItems.third),
            hasMore = olStatusAndItems.second.size >= pageSize,
            providerStatuses = listOf(
                ProviderQueryStatus(
                    providerId = DigitalLibraryConfig.REPOSITORY_ID,
                    displayName = "Curated Open Index",
                    state = if (curated.isNotEmpty() || cachedManifest != null) ProviderStatusState.OK else ProviderStatusState.UNREACHABLE,
                    resultCount = curated.size
                ),
                olStatusAndItems.first
            )
        )
    }

    suspend fun searchBooks(
        query: String,
        category: LibraryCategory? = null,
        languageFilter: String? = null,
        page: Int = 1,
        pageSize: Int = 20
    ): LibrarySearchPage = coroutineScope {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            val curatedAll = fetchCuratedCatalog().getOrNull()?.books.orEmpty()
                .filter { category == null || category in it.categories }
                .filter { languageFilter == null || it.languageTag.startsWith(languageFilter, true) }
            val seOutcome = if (languageFilter == null || languageFilter.startsWith("en", true)) {
                val raw = fetchStandardEbooksNewReleases()
                val filtered = raw.second.filter { category == null || category in it.categories }
                Triple(raw.first.copy(resultCount = filtered.size), filtered, filtered.size)
            } else {
                Triple(
                    ProviderQueryStatus("standardebooks", "Standard Ebooks (Atom)", ProviderStatusState.DISABLED, 0),
                    emptyList(),
                    0
                )
            }
            return@coroutineScope LibrarySearchPage(
                items = CatalogSchemaValidator.deduplicate(curatedAll + seOutcome.second),
                page = 1,
                pageSize = pageSize,
                totalEstimate = curatedAll.size + seOutcome.second.size,
                hasMore = false,
                providerStatuses = listOf(
                    ProviderQueryStatus(
                        DigitalLibraryConfig.REPOSITORY_ID,
                        "Curated Open Index",
                        if (curatedAll.isNotEmpty() || cachedManifest != null) ProviderStatusState.OK else ProviderStatusState.UNREACHABLE,
                        curatedAll.size
                    ),
                    seOutcome.first
                )
            )
        }

        val cacheKey = "${ArabicNormalizer.normalize(trimmed)}|${category?.name.orEmpty()}|${languageFilter.orEmpty()}|$page|$pageSize"
        val now = clockMs()
        searchCache[cacheKey]?.takeIf { it.expiresAtMs > now }?.let { return@coroutineScope it.value }

        val curatedDef = async {
            val normQ = ArabicNormalizer.normalize(trimmed)
            val catalog = fetchCuratedCatalog()
            val matches = catalog.getOrNull()?.books.orEmpty().filter { book ->
                val textHit = ArabicNormalizer.normalize(book.title).contains(normQ) ||
                    book.authors.any { ArabicNormalizer.normalize(it).contains(normQ) } ||
                    book.isbn?.contains(trimmed.filter { it.isDigit() }) == true ||
                    book.alternativeTitles.any { ArabicNormalizer.normalize(it).contains(normQ) }
                val catOk = category == null || category in book.categories
                val langOk = languageFilter == null || book.languageTag.startsWith(languageFilter, true)
                textHit && catOk && langOk
            }
            val status = ProviderQueryStatus(
                DigitalLibraryConfig.REPOSITORY_ID,
                "Curated Open Index",
                if (catalog.isSuccess) ProviderStatusState.OK else ProviderStatusState.UNREACHABLE,
                matches.size,
                catalog.exceptionOrNull()?.message
            )
            Triple(status, matches, matches.size)
        }

        val olDef = async { fetchOpenLibrarySearch(trimmed, page, pageSize) }
        val iaDef = async { fetchArchiveOrgSearch(trimmed, languageFilter, page, minOf(10, pageSize)) }
        val wsDef = async {
            if (languageFilter == null || languageFilter.startsWith("ar", true)) {
                fetchArabicWikisource(trimmed, limit = 8)
            } else {
                Triple(
                    ProviderQueryStatus("ar.wikisource", "Arabic Wikisource", ProviderStatusState.DISABLED, 0),
                    emptyList(),
                    0
                )
            }
        }
        val gbDef = async { fetchGoogleBooksSearch(trimmed, maxResults = 6) }

        val results = listOf(curatedDef, olDef, iaDef, wsDef, gbDef).awaitAll()
        val statuses = results.map { it.first }
        val rawBooks = results.flatMap { it.second }
            .filter { category == null || category in it.categories || it.categories.isEmpty() }
            .filter { languageFilter == null || it.languageTag.startsWith(languageFilter, true) || it.availableLanguages.any { l -> l.startsWith(languageFilter, true) } }
        val deduped = CatalogSchemaValidator.deduplicate(rawBooks)
        val totalEstimate = maxOf(deduped.size, results.maxOfOrNull { it.third } ?: deduped.size)
        val pageResult = LibrarySearchPage(
            items = deduped,
            page = page,
            pageSize = pageSize,
            totalEstimate = totalEstimate,
            hasMore = results.any { it.third > page * pageSize },
            providerStatuses = statuses
        )
        searchCache[cacheKey] = CacheEntry(pageResult, now + cacheTtlMs)
        pageResult
    }

    suspend fun enrichBookDetails(book: CatalogBook): CatalogBook {
        if (book.bookId.startsWith("ol:") && book.description.isNullOrBlank()) {
            val olWorkKey = book.sourceUrl.removePrefix("https://openlibrary.org").substringBefore('?')
            if (olWorkKey.startsWith("/works/")) {
                val res = getHttpsText("${endpoints.openLibraryBaseUrl}$olWorkKey.json")
                if (res is FetchOutcome.Ok) {
                    val desc = runCatching {
                        val obj = json.parseToJsonElement(res.text).jsonObject
                        extractOpenLibraryDescription(obj["description"])
                    }.getOrNull()
                    if (!desc.isNullOrBlank()) {
                        return book.copy(description = desc)
                    }
                }
            }
        }
        if (book.sourceProvider == "Arabic Wikisource" && book.description.isNullOrBlank()) {
            val pageTitle = book.bookId.removePrefix("ws:")
            val textRes = fetchWikisourcePlainText(pageTitle)
            if (textRes.isSuccess) {
                val snippet = textRes.getOrNull()?.take(420)?.trim()
                if (!snippet.isNullOrBlank()) {
                    return book.copy(description = snippet)
                }
            }
        }
        return book
    }

    suspend fun fetchWikisourcePlainText(pageTitle: String): Result<String> {
        val enc = encode(pageTitle)
        val url = "${endpoints.wikisourceArBaseUrl}/w/api.php?action=parse&page=$enc&prop=text%7Cdisplaytitle&format=json"
        val res = getHttpsText(url, maxBytes = 4L * 1024L * 1024L)
        return when (res) {
            is FetchOutcome.Failure -> Result.failure(IllegalStateException(res.message))
            is FetchOutcome.Ok -> runCatching {
                val root = json.parseToJsonElement(res.text).jsonObject
                val html = root["parse"]?.jsonObject?.get("text")?.jsonObject?.get("*")?.jsonPrimitive?.content
                    ?: error("Wikisource article text unavailable")
                stripHtmlToPlainText(html)
            }
        }
    }

    private suspend fun fetchOpenLibrarySearch(
        query: String,
        page: Int,
        pageSize: Int
    ): Triple<ProviderQueryStatus, List<CatalogBook>, Int> {
        val enc = encode(query)
        val fields = "key,title,author_name,ebook_access,ia,cover_i,isbn,publisher,first_publish_year,subject,language,edition_count"
        val url = "${endpoints.openLibraryBaseUrl}/search.json?q=$enc&page=$page&limit=$pageSize&fields=$fields"
        return when (val res = getHttpsText(url)) {
            is FetchOutcome.Failure -> Triple(
                ProviderQueryStatus("openlibrary", "Open Library", res.state, 0, res.message),
                emptyList(),
                0
            )
            is FetchOutcome.Ok -> runCatching {
                val root = json.parseToJsonElement(res.text).jsonObject
                val total = root["numFound"]?.jsonPrimitive?.intOrNull ?: 0
                val docs = root["docs"]?.jsonArray.orEmpty()
                val books = docs.mapNotNull { mapOpenLibraryDoc(it.jsonObject) }
                Triple(ProviderQueryStatus("openlibrary", "Open Library", ProviderStatusState.OK, books.size), books, total)
            }.getOrElse { e ->
                Triple(ProviderQueryStatus("openlibrary", "Open Library", ProviderStatusState.ERROR, 0, e.message), emptyList(), 0)
            }
        }
    }

    private suspend fun fetchOpenLibrarySubject(
        category: LibraryCategory,
        page: Int,
        pageSize: Int
    ): Triple<ProviderQueryStatus, List<CatalogBook>, Int> {
        val offset = ((page - 1).coerceAtLeast(0)) * pageSize
        val url = "${endpoints.openLibraryBaseUrl}/subjects/${category.olSubject}.json?limit=$pageSize&offset=$offset"
        return when (val res = getHttpsText(url)) {
            is FetchOutcome.Failure -> Triple(
                ProviderQueryStatus("openlibrary", "Open Library", res.state, 0, res.message),
                emptyList(),
                0
            )
            is FetchOutcome.Ok -> runCatching {
                val root = json.parseToJsonElement(res.text).jsonObject
                val total = root["work_count"]?.jsonPrimitive?.intOrNull ?: 0
                val works = root["works"]?.jsonArray.orEmpty()
                val books = works.mapNotNull { el ->
                    val w = el.jsonObject
                    val key = w["key"]?.jsonPrimitive?.content ?: return@mapNotNull null
                    val title = w["title"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    val authors = w["authors"]?.jsonArray?.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.content }.orEmpty()
                    val coverId = w["cover_id"]?.jsonPrimitive?.intOrNull
                    val coverUrl = coverId?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg" }
                    val statusStr = w["availability"]?.jsonObject?.get("status")?.jsonPrimitive?.content?.lowercase(Locale.ROOT)
                    val isBorrowable = statusStr == "borrow_available" || statusStr == "borrowable"
                    val isOpen = statusStr == "open"
                    val availability = when {
                        isBorrowable -> BookAvailability.LEGAL_LENDING
                        isOpen -> BookAvailability.PREVIEW_ONLY // Require explicit license check before claiming direct full download
                        else -> BookAvailability.PURCHASE_REQUIRED
                    }
                    val lendingUrl = if (isBorrowable || isOpen) "https://openlibrary.org$key" else null
                    CatalogBook(
                        bookId = "ol:${key.removePrefix("/works/")}",
                        title = title,
                        authors = authors,
                        coverUrl = coverUrl,
                        languageTag = if (category == LibraryCategory.ARABIC_NOVELS) "ar" else "en",
                        categories = listOf(category),
                        publicationDate = w["first_publish_year"]?.jsonPrimitive?.intOrNull?.toString(),
                        availability = availability,
                        license = if (isOpen) "Open Library readable (verify rights on provider)" else "Copyrighted / library metadata",
                        sourceProvider = "Open Library",
                        sourceUrl = "https://openlibrary.org$key",
                        previewUrl = if (isOpen) "https://openlibrary.org$key" else null,
                        lendingUrl = lendingUrl,
                        purchaseLinks = DigitalLibraryConfig.buildLegalLinks(title, authors.firstOrNull(), null, key, lendingUrl = lendingUrl)
                    )
                }
                Triple(ProviderQueryStatus("openlibrary", "Open Library", ProviderStatusState.OK, books.size), books, total)
            }.getOrElse { e ->
                Triple(ProviderQueryStatus("openlibrary", "Open Library", ProviderStatusState.ERROR, 0, e.message), emptyList(), 0)
            }
        }
    }

    private fun mapOpenLibraryDoc(doc: JsonObject): CatalogBook? {
        val key = doc["key"]?.jsonPrimitive?.content ?: return null
        val title = doc["title"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        // Skip known corrupt placeholder titles from Open Library
        if (title.startsWith("No, original ", ignoreCase = true)) return null
        val authors = doc["author_name"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }.orEmpty()
        val coverId = doc["cover_i"]?.jsonPrimitive?.intOrNull
        val coverUrl = coverId?.let { "https://covers.openlibrary.org/b/id/$it-L.jpg" }
        val isbns = doc["isbn"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }.orEmpty()
        val bestIsbn = isbns.firstOrNull { it.length == 13 && it.all(Char::isDigit) }
            ?: isbns.firstOrNull { it.length == 10 }
        val publishers = doc["publisher"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }.orEmpty()
        val subjects = doc["subject"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }.orEmpty()
        val langs = doc["language"]?.jsonArray?.mapNotNull { normalizeOlLang(it.jsonPrimitive.content) }?.distinct().orEmpty()
        val ebookAccess = doc["ebook_access"]?.jsonPrimitive?.content?.lowercase(Locale.ROOT) ?: "no_ebook"
        val availability = when (ebookAccess) {
            "public" -> BookAvailability.PREVIEW_ONLY
            "borrowable" -> BookAvailability.LEGAL_LENDING
            "printdisabled" -> BookAvailability.LEGAL_LENDING
            else -> BookAvailability.PURCHASE_REQUIRED
        }
        val sourceUrl = "https://openlibrary.org$key"
        val lendingUrl = if (availability == BookAvailability.LEGAL_LENDING) sourceUrl else null
        val previewUrl = if (ebookAccess == "public") sourceUrl else null
        val licenseNote = when (ebookAccess) {
            "public" -> "Open Library public listing (verify edition license on provider)"
            "borrowable" -> "Controlled Digital Lending via Open Library"
            "printdisabled" -> "Print-disabled / commercial edition metadata only"
            else -> "Commercial / metadata only — purchase or library lending required"
        }
        val rightsNote = when (availability) {
            BookAvailability.LEGAL_LENDING -> "Borrow legally via Open Library Controlled Digital Lending; no unauthorized downloads."
            BookAvailability.PREVIEW_ONLY -> "Open reading link available on Open Library. Verify local copyright before downloading."
            else -> "Full book is not freely distributable. Use legal store or library links."
        }
        return CatalogBook(
            bookId = "ol:${key.removePrefix("/works/")}",
            title = title,
            authors = authors,
            coverUrl = coverUrl,
            languageTag = langs.firstOrNull() ?: "en",
            availableLanguages = langs,
            categories = inferCategories(subjects),
            genres = subjects.take(6),
            isbn = bestIsbn,
            publisher = publishers.firstOrNull(),
            publicationDate = doc["first_publish_year"]?.jsonPrimitive?.intOrNull?.toString(),
            editionCount = doc["edition_count"]?.jsonPrimitive?.intOrNull ?: 1,
            availability = availability,
            license = licenseNote,
            rightsNote = rightsNote,
            sourceProvider = "Open Library",
            sourceUrl = sourceUrl,
            previewUrl = previewUrl,
            lendingUrl = lendingUrl,
            purchaseLinks = DigitalLibraryConfig.buildLegalLinks(
                title = title,
                author = authors.firstOrNull(),
                isbn = bestIsbn,
                openLibraryKey = key,
                previewUrl = previewUrl,
                lendingUrl = lendingUrl
            ),
            editions = listOf(
                LibraryEdition(
                    editionId = "ol_ed_${key.removePrefix("/works/")}",
                    formatLabel = when (availability) {
                        BookAvailability.LEGAL_LENDING -> "Lending"
                        BookAvailability.PREVIEW_ONLY -> "Web Read"
                        else -> "Metadata"
                    },
                    label = when (availability) {
                        BookAvailability.LEGAL_LENDING -> "Open Library Lending (${publishers.firstOrNull() ?: "Edition"})"
                        BookAvailability.PREVIEW_ONLY -> "Open Library Public Listing"
                        else -> "Catalog Metadata (${publishers.firstOrNull() ?: "Commercial Edition"})"
                    },
                    languageTag = langs.firstOrNull() ?: "en",
                    availability = availability,
                    publisher = publishers.firstOrNull(),
                    publicationDate = doc["first_publish_year"]?.jsonPrimitive?.intOrNull?.toString(),
                    isbn = bestIsbn,
                    previewUrl = previewUrl,
                    lendingUrl = lendingUrl,
                    purchaseUrl = bestIsbn?.let { "https://bookshop.org/book/$it" },
                    sourceProvider = "Open Library",
                    license = licenseNote
                )
            )
        )
    }

    private suspend fun fetchArchiveOrgSearch(
        query: String,
        languageFilter: String?,
        page: Int,
        rows: Int
    ): Triple<ProviderQueryStatus, List<CatalogBook>, Int> {
        val safeQ = query.replace("\"", " ").trim()
        val scopeQuery = if (languageFilter?.startsWith("ar", true) == true) {
            "language:ara AND licenseurl:*publicdomain* AND -collection:inlibrary AND -collection:printdisabled AND mediatype:texts AND title:($safeQ)"
        } else {
            "collection:gutenberg AND title:($safeQ)"
        }
        val url = "${endpoints.archiveOrgBaseUrl}/advancedsearch.php?q=${encode(scopeQuery)}" +
            "&fl[]=identifier,title,creator,language,licenseurl,year,item_size&rows=$rows&page=$page&output=json"
        return when (val res = getHttpsText(url)) {
            is FetchOutcome.Failure -> Triple(
                ProviderQueryStatus("archive.org", "Internet Archive (PD)", res.state, 0, res.message),
                emptyList(),
                0
            )
            is FetchOutcome.Ok -> runCatching {
                val root = json.parseToJsonElement(res.text).jsonObject
                val resp = root["response"]?.jsonObject
                val total = resp?.get("numFound")?.jsonPrimitive?.intOrNull ?: 0
                val docs = resp?.get("docs")?.jsonArray.orEmpty()
                val books = docs.mapNotNull { el ->
                    val d = el.jsonObject
                    val id = d["identifier"]?.jsonPrimitive?.content ?: return@mapNotNull null
                    val title = d["title"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    val author = extractStringOrFirst(d["creator"])
                    val lang = extractStringOrFirst(d["language"])?.let(::normalizeOlLang) ?: "en"
                    val license = d["licenseurl"]?.jsonPrimitive?.content ?: "US Public Domain (Project Gutenberg)"
                    val sourceUrl = "https://archive.org/details/$id"
                    val coverUrl = "https://archive.org/services/img/$id"
                    val epubUrl = if (id.endsWith("gut")) {
                        val gutNum = Regex("(\\d{1,6})gut$").find(id)?.groupValues?.get(1)
                        gutNum?.let { "https://www.gutenberg.org/ebooks/${it.trimStart('0').ifEmpty { "0" }}.epub3.images" }
                    } else null
                    CatalogBook(
                        bookId = "ia:$id",
                        title = title,
                        authors = listOfNotNull(author),
                        coverUrl = coverUrl,
                        languageTag = lang,
                        availableLanguages = listOf(lang),
                        primaryFormat = if (epubUrl != null) BookFormat.EPUB else null,
                        availability = if (epubUrl != null) BookAvailability.FULL_READABLE else BookAvailability.PREVIEW_ONLY,
                        license = license,
                        rightsNote = "Public domain source verified by Archive.org collection filter.",
                        sourceProvider = "Internet Archive (Public Domain)",
                        sourceUrl = sourceUrl,
                        downloadUrl = epubUrl,
                        previewUrl = sourceUrl,
                        editions = buildList {
                            if (epubUrl != null) {
                                add(
                                    LibraryEdition(
                                        editionId = "ia_epub_$id",
                                        formatLabel = "EPUB",
                                        bookFormat = BookFormat.EPUB,
                                        label = "EPUB3 Edition (Project Gutenberg)",
                                        languageTag = lang,
                                        availability = BookAvailability.FULL_READABLE,
                                        downloadUrl = epubUrl,
                                        sourceProvider = "Project Gutenberg",
                                        license = "US Public Domain"
                                    )
                                )
                            }
                            add(
                                LibraryEdition(
                                    editionId = "ia_web_$id",
                                    formatLabel = "Web Archive",
                                    label = "Internet Archive Details & Formats",
                                    languageTag = lang,
                                    availability = BookAvailability.PREVIEW_ONLY,
                                    previewUrl = sourceUrl,
                                    sourceProvider = "Internet Archive",
                                    license = license
                                )
                            )
                        }
                    )
                }
                Triple(ProviderQueryStatus("archive.org", "Internet Archive (PD)", ProviderStatusState.OK, books.size), books, total)
            }.getOrElse { e ->
                Triple(ProviderQueryStatus("archive.org", "Internet Archive (PD)", ProviderStatusState.ERROR, 0, e.message), emptyList(), 0)
            }
        }
    }

    private suspend fun fetchArabicWikisource(
        query: String,
        limit: Int
    ): Triple<ProviderQueryStatus, List<CatalogBook>, Int> {
        val url = "${endpoints.wikisourceArBaseUrl}/w/api.php?action=query&list=search&srsearch=${encode(query)}&srlimit=$limit&format=json"
        return when (val res = getHttpsText(url)) {
            is FetchOutcome.Failure -> Triple(
                ProviderQueryStatus("ar.wikisource", "Arabic Wikisource", res.state, 0, res.message),
                emptyList(),
                0
            )
            is FetchOutcome.Ok -> runCatching {
                val root = json.parseToJsonElement(res.text).jsonObject
                val total = root["query"]?.jsonObject?.get("searchinfo")?.jsonObject?.get("totalhits")?.jsonPrimitive?.intOrNull ?: 0
                val items = root["query"]?.jsonObject?.get("search")?.jsonArray.orEmpty()
                val books = items.mapNotNull { el ->
                    val obj = el.jsonObject
                    val title = obj["title"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    val pageEnc = encode(title.replace(" ", "_"))
                    val sourceUrl = "https://ar.wikisource.org/wiki/$pageEnc"
                    val epubUrl = "${endpoints.wikisourceExportBaseUrl}/?lang=ar&page=$pageEnc&format=epub"
                    CatalogBook(
                        bookId = "ws:$title",
                        title = title,
                        authors = listOf("Arabic Wikisource"),
                        languageTag = "ar",
                        availableLanguages = listOf("ar"),
                        categories = listOf(LibraryCategory.LITERATURE),
                        primaryFormat = BookFormat.EPUB,
                        availability = BookAvailability.FULL_READABLE,
                        license = "Public Domain / CC-BY-SA 4.0 (Wikisource)",
                        rightsNote = "Open Arabic text hosted on Arabic Wikisource. Attribution required for CC-BY-SA texts.",
                        sourceProvider = "Arabic Wikisource",
                        sourceUrl = sourceUrl,
                        downloadUrl = epubUrl,
                        editions = listOf(
                            LibraryEdition(
                                editionId = "ws_epub_${title.hashCode()}",
                                formatLabel = "EPUB",
                                bookFormat = BookFormat.EPUB,
                                label = "EPUB Export (ws-export)",
                                languageTag = "ar",
                                availability = BookAvailability.FULL_READABLE,
                                downloadUrl = epubUrl,
                                sourceProvider = "Arabic Wikisource",
                                license = "Public Domain / CC-BY-SA 4.0"
                            ),
                            LibraryEdition(
                                editionId = "ws_txt_${title.hashCode()}",
                                formatLabel = "Online RTL",
                                bookFormat = BookFormat.ONLINE_TEXT,
                                label = "Online Reading (Arabic RTL Text)",
                                languageTag = "ar",
                                availability = BookAvailability.FULL_READABLE,
                                readableUrl = sourceUrl,
                                sourceProvider = "Arabic Wikisource",
                                license = "Public Domain / CC-BY-SA 4.0"
                            )
                        )
                    )
                }
                Triple(ProviderQueryStatus("ar.wikisource", "Arabic Wikisource", ProviderStatusState.OK, books.size), books, total)
            }.getOrElse { e ->
                Triple(ProviderQueryStatus("ar.wikisource", "Arabic Wikisource", ProviderStatusState.ERROR, 0, e.message), emptyList(), 0)
            }
        }
    }

    private suspend fun fetchStandardEbooksNewReleases(): Triple<ProviderQueryStatus, List<CatalogBook>, Int> {
        // Atom feed is public CC0 metadata; direct EPUB downloads sit behind browser verification,
        // so entries link out to the official Standard Ebooks page without bypassing any check.
        return when (val res = getHttpsText(endpoints.standardEbooksFeedUrl)) {
            is FetchOutcome.Failure -> Triple(
                ProviderQueryStatus("standardebooks", "Standard Ebooks (Atom)", res.state, 0, res.message),
                emptyList(),
                0
            )
            is FetchOutcome.Ok -> runCatching {
                val books = parseStandardEbooksAtom(res.text).take(10)
                Triple(ProviderQueryStatus("standardebooks", "Standard Ebooks (Atom)", ProviderStatusState.OK, books.size), books, books.size)
            }.getOrElse { e ->
                Triple(ProviderQueryStatus("standardebooks", "Standard Ebooks (Atom)", ProviderStatusState.ERROR, 0, e.message), emptyList(), 0)
            }
        }
    }

    private fun parseStandardEbooksAtom(xml: String): List<CatalogBook> {
        val entries = Regex("<entry>([\\s\\S]*?)</entry>").findAll(xml)
        return entries.mapNotNull { m ->
            val block = m.groupValues[1]
            val idUrl = extractXmlTag(block, "id") ?: return@mapNotNull null
            if (!idUrl.startsWith("https://standardebooks.org/")) return@mapNotNull null
            val title = extractXmlTag(block, "title")?.let(::decodeXmlEntities)?.trim() ?: return@mapNotNull null
            val author = Regex("<author>\\s*<name>([^<]+)</name>").find(block)?.groupValues?.get(1)?.let(::decodeXmlEntities)
            val summary = extractXmlTag(block, "summary")?.let(::decodeXmlEntities)?.trim()
            val thumb = Regex("media:thumbnail[^>]*url=\"([^\"]+)\"").find(block)?.groupValues?.get(1)
            val slug = idUrl.removePrefix("https://standardebooks.org/ebooks/")
            CatalogBook(
                bookId = "se:$slug",
                title = title,
                authors = listOfNotNull(author),
                description = summary,
                coverUrl = thumb?.takeIf { it.startsWith("https://") },
                languageTag = "en",
                availableLanguages = listOf("en"),
                categories = listOf(LibraryCategory.LITERATURE, LibraryCategory.ENGLISH_NOVELS),
                availability = BookAvailability.PREVIEW_ONLY,
                license = "CC0 1.0 formatting / US Public Domain text",
                rightsNote = "Direct automated downloads require browser verification on standardebooks.org; open official page to download.",
                sourceProvider = "Standard Ebooks",
                sourceUrl = idUrl,
                previewUrl = idUrl,
                purchaseLinks = DigitalLibraryConfig.buildLegalLinks(title, author, null, previewUrl = idUrl),
                editions = listOf(
                    LibraryEdition(
                        editionId = "se_web_${slug.hashCode()}",
                        formatLabel = "Web Download",
                        label = "Standard Ebooks Official Page (EPUB / KEPUB / AZW3)",
                        languageTag = "en",
                        availability = BookAvailability.PREVIEW_ONLY,
                        previewUrl = idUrl,
                        sourceProvider = "Standard Ebooks",
                        license = "CC0 1.0 / US Public Domain"
                    )
                )
            )
        }.toList()
    }

    private suspend fun fetchGoogleBooksSearch(
        query: String,
        maxResults: Int
    ): Triple<ProviderQueryStatus, List<CatalogBook>, Int> {
        val keyParam = optionalGoogleBooksApiKey?.takeIf { it.isNotBlank() }?.let { "&key=${encode(it)}" }.orEmpty()
        val url = "${endpoints.googleBooksBaseUrl}/books/v1/volumes?q=${encode(query)}&maxResults=$maxResults$keyParam"
        return when (val res = getHttpsText(url)) {
            is FetchOutcome.Failure -> Triple(
                ProviderQueryStatus("googlebooks", "Google Books", res.state, 0, res.message),
                emptyList(),
                0
            )
            is FetchOutcome.Ok -> runCatching {
                val root = json.parseToJsonElement(res.text).jsonObject
                val total = root["totalItems"]?.jsonPrimitive?.intOrNull ?: 0
                val items = root["items"]?.jsonArray.orEmpty()
                val books = items.mapNotNull { el ->
                    val obj = el.jsonObject
                    val id = obj["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
                    val vi = obj["volumeInfo"]?.jsonObject ?: return@mapNotNull null
                    val ai = obj["accessInfo"]?.jsonObject
                    val si = obj["saleInfo"]?.jsonObject
                    val title = vi["title"]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    val authors = vi["authors"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }.orEmpty()
                    val previewLink = vi["previewLink"]?.jsonPrimitive?.content?.replace("http://", "https://")
                    val buyLink = si?.get("buyLink")?.jsonPrimitive?.content?.replace("http://", "https://")
                    val cover = vi["imageLinks"]?.jsonObject?.get("thumbnail")?.jsonPrimitive?.content?.replace("http://", "https://")
                    val viewability = ai?.get("viewability")?.jsonPrimitive?.content ?: "NO_PAGES"
                    val isPublicDomain = ai?.get("publicDomain")?.jsonPrimitive?.booleanOrNull == true
                    val isbn = vi["industryIdentifiers"]?.jsonArray?.firstOrNull {
                        it.jsonObject["type"]?.jsonPrimitive?.content == "ISBN_13"
                    }?.jsonObject?.get("identifier")?.jsonPrimitive?.content
                    val availability = when {
                        isPublicDomain && viewability == "ALL_PAGES" -> BookAvailability.PREVIEW_ONLY
                        viewability == "PARTIAL" || viewability == "ALL_PAGES" -> BookAvailability.PREVIEW_ONLY
                        else -> BookAvailability.PURCHASE_REQUIRED
                    }
                    val links = buildList {
                        if (!buyLink.isNullOrBlank()) add(com.booksmanhwa.platform.core.model.PurchaseLink("Google Play Books", buyLink, "buy"))
                        addAll(DigitalLibraryConfig.buildLegalLinks(title, authors.firstOrNull(), isbn, previewUrl = previewLink))
                    }.distinctBy { it.url }
                    CatalogBook(
                        bookId = "gb:$id",
                        title = title,
                        authors = authors,
                        description = vi["description"]?.jsonPrimitive?.content,
                        coverUrl = cover,
                        languageTag = vi["language"]?.jsonPrimitive?.content ?: "en",
                        isbn = isbn,
                        publisher = vi["publisher"]?.jsonPrimitive?.content,
                        publicationDate = vi["publishedDate"]?.jsonPrimitive?.content,
                        categories = inferCategories(vi["categories"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }.orEmpty()),
                        genres = vi["categories"]?.jsonArray?.mapNotNull { it.jsonPrimitive.content }.orEmpty().take(5),
                        availability = availability,
                        license = if (isPublicDomain) "Public domain (Google Books listing)" else "Copyrighted / preview metadata",
                        sourceProvider = "Google Books",
                        sourceUrl = previewLink ?: "https://books.google.com/books?id=$id",
                        previewUrl = if (availability == BookAvailability.PREVIEW_ONLY) previewLink else null,
                        purchaseLinks = links
                    )
                }
                Triple(ProviderQueryStatus("googlebooks", "Google Books", ProviderStatusState.OK, books.size), books, total)
            }.getOrElse { e ->
                Triple(ProviderQueryStatus("googlebooks", "Google Books", ProviderStatusState.ERROR, 0, e.message), emptyList(), 0)
            }
        }
    }

    private sealed interface FetchOutcome {
        data class Ok(val text: String) : FetchOutcome
        data class Failure(val state: ProviderStatusState, val message: String) : FetchOutcome
    }

    private suspend fun getHttpsText(url: String, maxBytes: Long = 2L * 1024L * 1024L): FetchOutcome {
        val res = httpExecutor.execute(
            NetworkRequest(
                url = url,
                headers = mapOf(
                    "User-Agent" to DigitalLibraryConfig.USER_AGENT,
                    "Accept" to "application/json, application/atom+xml, application/xml, text/xml;q=0.9, */*;q=0.5"
                ),
                maxResponseBytes = maxBytes,
                isDomainAllowed = ::isAllowed
            )
        )
        return when (res) {
            is NetworkResult.Success -> when {
                res.statusCode == 429 -> FetchOutcome.Failure(
                    ProviderStatusState.RATE_LIMITED,
                    "Rate limited (HTTP 429) — try again later or configure an optional API key"
                )
                res.statusCode in 200..299 -> FetchOutcome.Ok(res.body.toString(StandardCharsets.UTF_8))
                else -> FetchOutcome.Failure(
                    ProviderStatusState.ERROR,
                    "HTTP ${res.statusCode}"
                )
            }
            is NetworkResult.NotModified -> FetchOutcome.Failure(ProviderStatusState.ERROR, "Unexpected HTTP 304")
            is NetworkResult.Failure -> {
                val status = when (res.code) {
                    NetworkErrorCode.IO_FAILURE, NetworkErrorCode.DNS_FAILURE -> ProviderStatusState.UNREACHABLE
                    else -> ProviderStatusState.ERROR
                }
                FetchOutcome.Failure(status, res.message)
            }
        }
    }

    private fun extractOpenLibraryDescription(el: JsonElement?): String? = when (el) {
        is JsonPrimitive -> el.content
        is JsonObject -> el["value"]?.jsonPrimitive?.content
        else -> null
    }

    private fun extractStringOrFirst(el: JsonElement?): String? = when (el) {
        is JsonPrimitive -> el.content
        is JsonArray -> el.firstOrNull()?.jsonPrimitive?.content
        else -> null
    }

    private fun normalizeOlLang(code: String): String = when (code.lowercase(Locale.ROOT)) {
        "ara", "ar" -> "ar"
        "eng", "en" -> "en"
        "fre", "fra", "fr" -> "fr"
        "ger", "deu", "de" -> "de"
        "spa", "es" -> "es"
        else -> code.lowercase(Locale.ROOT).take(2)
    }

    private fun inferCategories(subjects: List<String>): List<LibraryCategory> {
        val joined = subjects.joinToString(" ").lowercase(Locale.ROOT)
        return buildList {
            if (joined.contains("self-help") || joined.contains("habit") || joined.contains("personal growth")) add(LibraryCategory.SELF_DEVELOPMENT)
            if (joined.contains("psycholog")) add(LibraryCategory.PSYCHOLOGY)
            if (joined.contains("philosoph")) add(LibraryCategory.PHILOSOPHY)
            if (joined.contains("histor")) add(LibraryCategory.HISTORY)
            if (joined.contains("religion") || joined.contains("islam") || joined.contains("christian") || joined.contains("theolog")) add(LibraryCategory.RELIGION)
            if (joined.contains("science") || joined.contains("biology") || joined.contains("physics")) add(LibraryCategory.SCIENCE)
            if (joined.contains("business") || joined.contains("econom")) add(LibraryCategory.BUSINESS_ECONOMICS)
            if (joined.contains("education") || joined.contains("teaching")) add(LibraryCategory.EDUCATION)
            if (joined.contains("biograph") || joined.contains("memoir")) add(LibraryCategory.BIOGRAPHY)
            if (joined.contains("poet")) add(LibraryCategory.POETRY)
            if (joined.contains("fiction") || joined.contains("novel")) add(LibraryCategory.FICTION)
            if (joined.contains("literatur") || joined.contains("classic")) add(LibraryCategory.LITERATURE)
        }.distinct()
    }

    private fun extractXmlTag(xml: String, tag: String): String? =
        Regex("<$tag(?:\\s[^>]*)?>([\\s\\S]*?)</$tag>").find(xml)?.groupValues?.get(1)

    internal fun decodeXmlEntities(s: String): String {
        val numericDecoded = Regex("&#(x?[0-9a-fA-F]+);").replace(s) { m ->
            val raw = m.groupValues[1]
            val cp = if (raw.startsWith("x", ignoreCase = true)) {
                raw.substring(1).toIntOrNull(16)
            } else {
                raw.toIntOrNull(10)
            }
            if (cp == null || cp <= 0) ""
            else when (cp) {
                0xA0 -> " "
                0x200B, 0x200C, 0x200D, 0x2060, 0xFEFF -> ""
                else -> runCatching { String(Character.toChars(cp)) }.getOrDefault("")
            }
        }
        return numericDecoded
            .replace("&nbsp;", " ", ignoreCase = true)
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
    }

    internal fun stripHtmlToPlainText(html: String): String {
        val withoutScripts = html
            .replace(Regex("<(script|style)[^>]*>[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE), "")
            .replace(Regex("<!--([\\s\\S]*?)-->"), "")
            .replace(Regex("<(br|/p|/div|/h[1-6]|/li|/tr|/dt|/dd|p|div|h[1-6]|li|tr|dt|dd)[^>]*>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<(td|th)[^>]*>", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("<[^>]+>"), " ")
        val decoded = decodeXmlEntities(decodeXmlEntities(withoutScripts))
        return decoded
            .replace('\u00A0', ' ')
            .replace(Regex("[\\u200B-\\u200D\\u2060\\uFEFF]"), "")
            .replace(Regex("[ \\t]+"), " ")
            .replace(Regex(" *\\n *"), "\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
}
