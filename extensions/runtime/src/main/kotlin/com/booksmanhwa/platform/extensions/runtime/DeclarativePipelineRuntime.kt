package com.booksmanhwa.platform.extensions.runtime

import com.booksmanhwa.platform.core.common.InputValidators
import com.booksmanhwa.platform.core.model.BookFormat
import com.booksmanhwa.platform.core.model.ContentType
import com.booksmanhwa.platform.core.model.ExtensionRuntimeType
import com.booksmanhwa.platform.core.model.ReadingDirection
import com.booksmanhwa.platform.core.security.HtmlSanitizer
import com.booksmanhwa.platform.extensions.api.ChapterPayload
import com.booksmanhwa.platform.extensions.api.ChapterSummary
import com.booksmanhwa.platform.extensions.api.CURRENT_EXTENSION_API_VERSION
import com.booksmanhwa.platform.extensions.api.ExtensionCapability
import com.booksmanhwa.platform.extensions.api.ExtensionDescriptor
import com.booksmanhwa.platform.extensions.api.ExtensionError
import com.booksmanhwa.platform.extensions.api.ExtensionErrorCode
import com.booksmanhwa.platform.extensions.api.ExtensionPermissions
import com.booksmanhwa.platform.extensions.api.ExtensionPlugin
import com.booksmanhwa.platform.extensions.api.ExtensionResult
import com.booksmanhwa.platform.extensions.api.RateLimitPolicy
import com.booksmanhwa.platform.extensions.api.SearchPage
import com.booksmanhwa.platform.extensions.api.SearchQuery
import com.booksmanhwa.platform.extensions.api.SearchResultItem
import com.booksmanhwa.platform.extensions.api.WorkDetails
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

@Serializable
enum class DeclarativeMode {
    JSON_API,
    HTML_CSS,
    ARCHIVE_ORG_BOOKS,
    WIKISOURCE_ARABIC,
    PEPPER_CARROT_COMIC
}

@Serializable
data class JsonFieldMapping(
    val resultsArrayPath: String = "results",
    val nextPageField: String? = "next",
    val idPath: String = "id",
    val titlePath: String = "title",
    val creatorPath: String? = "authors.0.name",
    val summaryPath: String? = "summaries.0",
    val languagePath: String? = "languages.0",
    val genresPath: String? = "subjects",
    val formatsMapPath: String? = "formats",
    val coverUrlPath: String? = null,
    val pdfUrlPath: String? = null,
    val epubMimeKeys: List<String> = listOf("application/epub+zip"),
    val pdfMimeKeys: List<String> = listOf("application/pdf"),
    val htmlMimeKeys: List<String> = listOf("text/html", "text/html; charset=utf-8"),
    val textMimeKeys: List<String> = listOf("text/plain; charset=utf-8", "text/plain; charset=us-ascii", "text/plain"),
    val coverMimeKeys: List<String> = listOf("image/jpeg", "image/png")
)

@Serializable
data class HtmlSelectorMapping(
    val itemSelector: String,
    val titleSelector: String,
    val linkSelector: String,
    val coverSelector: String? = null,
    val creatorSelector: String? = null,
    val idAttribute: String = "href"
)

@Serializable
data class DeclarativePipelineSpec(
    val mode: DeclarativeMode,
    val searchUrlTemplate: String,
    val detailsUrlTemplate: String? = null,
    val contentType: ContentType = ContentType.BOOK,
    val defaultReadingDirection: ReadingDirection = ReadingDirection.LTR,
    val defaultLanguageTag: String = "en",
    val epubExportUrlTemplate: String? = null,
    val assetBaseUrl: String? = null,
    val sourcePageUrlTemplate: String? = null,
    val jsonMapping: JsonFieldMapping = JsonFieldMapping(),
    val htmlMapping: HtmlSelectorMapping? = null
)

/**
 * Default and first shippable extension runtime: executes strictly declarative JSON pipelines
 * through [HostCapabilityBroker] with ZERO arbitrary code execution, ZERO .dex loading,
 * and ZERO native script-engine overhead.
 */
class DeclarativePipelineRuntime(
    override val descriptor: ExtensionDescriptor,
    private val spec: DeclarativePipelineSpec,
    private val host: HostCapabilityBroker
) : ExtensionPlugin {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun search(query: SearchQuery): ExtensionResult<SearchPage> {
        val trimmed = query.query.trim()
        if (trimmed.isEmpty()) {
            return ExtensionResult.Failure(
                ExtensionError(ExtensionErrorCode.INVALID_INPUT, "Search query must not be empty")
            )
        }
        val langParam = query.languageTag?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.matches(Regex("^[a-z]{2,3}$")) } ?: ""
        val offset = ((query.page - 1) * 20).coerceAtLeast(0)
        val url = renderTemplate(
            spec.searchUrlTemplate,
            mapOf(
                "query" to encodeQueryParam(trimmed),
                "page" to query.page.toString(),
                "offset" to offset.toString(),
                "lang" to encodeQueryParam(langParam)
            )
        )
        return when (spec.mode) {
            DeclarativeMode.JSON_API -> executeJsonSearch(url)
            DeclarativeMode.HTML_CSS -> executeHtmlSearch(url)
            DeclarativeMode.ARCHIVE_ORG_BOOKS -> executeArchiveSearch(url, query.page)
            DeclarativeMode.WIKISOURCE_ARABIC -> executeWikisourceSearch(url, offset)
            DeclarativeMode.PEPPER_CARROT_COMIC -> executePepperCarrotSearch(url, trimmed, langParam)
        }
    }

    override suspend fun getDetails(externalId: String): ExtensionResult<WorkDetails> {
        val cleanId = externalId.trim()
        if (cleanId.isEmpty() || cleanId.contains("..") || cleanId.contains('/') || cleanId.contains('\\') || cleanId.any { it.code < 0x20 }) {
            return ExtensionResult.Failure(
                ExtensionError(ExtensionErrorCode.INVALID_INPUT, "Invalid external item id")
            )
        }
        return when (spec.mode) {
            DeclarativeMode.ARCHIVE_ORG_BOOKS -> fetchArchiveDetails(cleanId)
            DeclarativeMode.WIKISOURCE_ARABIC -> fetchWikisourceDetails(cleanId)
            DeclarativeMode.PEPPER_CARROT_COMIC -> fetchPepperCarrotDetails(cleanId)
            DeclarativeMode.JSON_API, DeclarativeMode.HTML_CSS -> {
                val template = spec.detailsUrlTemplate ?: return ExtensionResult.Failure(
                    ExtensionError(ExtensionErrorCode.UNSUPPORTED_OPERATION, "Extension does not define details endpoint")
                )
                val url = renderTemplate(template, mapOf("id" to encodeQueryParam(cleanId)))
                val bodyRes = host.httpGet(url)
                if (bodyRes is ExtensionResult.Failure) return bodyRes
                val bodyText = String((bodyRes as ExtensionResult.Success).data, StandardCharsets.UTF_8)

                if (spec.mode == DeclarativeMode.JSON_API) {
                    val obj = runCatching { json.parseToJsonElement(bodyText) as? JsonObject }.getOrNull()
                        ?: return ExtensionResult.Failure(
                            ExtensionError(ExtensionErrorCode.PARSE_ERROR, "Expected JSON object from details endpoint")
                        )
                    val detailObject = (obj["data"] as? JsonObject) ?: obj
                    val item = mapJsonWorkItem(detailObject)
                        ?: return ExtensionResult.Failure(
                            ExtensionError(ExtensionErrorCode.PARSE_ERROR, "Details JSON missing required id/title")
                        )
                    ExtensionResult.Success(buildWorkDetailsFromItem(item, url))
                } else {
                    val doc = Jsoup.parse(bodyText, url)
                    val title = doc.selectFirst("h1")?.text()?.trim().orEmpty().ifEmpty { cleanId }
                    val desc = doc.selectFirst("p")?.text()?.trim()
                    ExtensionResult.Success(
                        WorkDetails(
                            extensionId = descriptor.id,
                            externalId = cleanId,
                            contentType = spec.contentType,
                            title = title,
                            description = desc,
                            languageTag = spec.defaultLanguageTag,
                            sourcePageUrl = url
                        )
                    )
                }
            }
        }
    }

    override suspend fun getChapterPayload(
        externalId: String,
        chapterId: String
    ): ExtensionResult<ChapterPayload> {
        if (spec.mode == DeclarativeMode.PEPPER_CARROT_COMIC) {
            return resolvePepperCarrotPages(externalId.trim(), chapterId.trim().lowercase(Locale.ROOT))
        }
        val detailsRes = getDetails(externalId)
        if (detailsRes is ExtensionResult.Failure) return detailsRes
        val details = (detailsRes as ExtensionResult.Success).data
        val chapter = details.chapters.firstOrNull { it.externalId == chapterId }
            ?: details.chapters.firstOrNull()
            ?: return ExtensionResult.Failure(
                ExtensionError(ExtensionErrorCode.NOT_FOUND, "No readable chapter/format found for $externalId")
            )
        val sourceUrl = chapter.sourceUrl
            ?: return ExtensionResult.Failure(
                ExtensionError(ExtensionErrorCode.NOT_FOUND, "Format has no accessible URL")
            )
        if (!host.isUrlAllowed(sourceUrl)) {
            return ExtensionResult.Failure(
                ExtensionError(ExtensionErrorCode.DOMAIN_NOT_ALLOWED, "Asset URL host is not in allowlist")
            )
        }
        return when (chapter.format) {
            BookFormat.EPUB, BookFormat.PDF -> {
                val ext = if (chapter.format == BookFormat.EPUB) "epub" else "pdf"
                val suggested = "${InputValidators.sanitizeFileName(details.title)}_${InputValidators.sanitizeFileName(externalId)}.$ext"
                ExtensionResult.Success(
                    ChapterPayload.BinaryAssetDescriptor(
                        format = chapter.format!!,
                        downloadUrl = sourceUrl,
                        suggestedFileName = suggested
                    )
                )
            }
            BookFormat.ONLINE_TEXT, null -> {
                val bodyRes = host.httpGet(sourceUrl)
                if (bodyRes is ExtensionResult.Failure) return bodyRes
                val raw = String((bodyRes as ExtensionResult.Success).data, StandardCharsets.UTF_8)
                val htmlContent = if (spec.mode == DeclarativeMode.WIKISOURCE_ARABIC) {
                    val root = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
                    extractString(root ?: JsonObject(emptyMap()), "parse.text.*") ?: raw
                } else {
                    raw
                }
                val looksHtml = spec.mode == DeclarativeMode.WIKISOURCE_ARABIC ||
                    chapter.externalId == "html" ||
                    htmlContent.contains("<html", ignoreCase = true) ||
                    htmlContent.contains("<p", ignoreCase = true)
                val sanitizedHtml = if (looksHtml) HtmlSanitizer.sanitize(htmlContent, sourceUrl) else "<pre>${escapeHtml(htmlContent)}</pre>"
                val plainText = if (looksHtml) HtmlSanitizer.toPlainText(htmlContent) else htmlContent
                ExtensionResult.Success(
                    ChapterPayload.TextDocument(
                        title = details.title,
                        sanitizedHtml = sanitizedHtml,
                        plainText = plainText,
                        languageTag = details.languageTag
                    )
                )
            }
        }
    }

    // --- Archive.org Public-Domain / Gutenberg Books ---

    private suspend fun executeArchiveSearch(url: String, page: Int): ExtensionResult<SearchPage> {
        val bodyRes = host.httpGet(url)
        if (bodyRes is ExtensionResult.Failure) return bodyRes
        val bodyText = String((bodyRes as ExtensionResult.Success).data, StandardCharsets.UTF_8)
        val root = runCatching { json.parseToJsonElement(bodyText) as? JsonObject }.getOrNull()
            ?: return ExtensionResult.Failure(ExtensionError(ExtensionErrorCode.PARSE_ERROR, "Invalid Archive.org JSON response"))
        val responseObj = root["response"] as? JsonObject
            ?: return ExtensionResult.Failure(ExtensionError(ExtensionErrorCode.PARSE_ERROR, "Missing 'response' object"))
        val docs = responseObj["docs"] as? JsonArray ?: JsonArray(emptyList())
        val numFound = (responseObj["numFound"] as? JsonPrimitive)?.intOrNull ?: docs.size
        val base = (spec.assetBaseUrl ?: "https://archive.org").trimEnd('/')

        val items = docs.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = extractString(obj, "identifier") ?: return@mapNotNull null
            val title = extractStringOrFirst(obj, "title") ?: return@mapNotNull null
            val creator = extractStringOrFirst(obj, "creator")
            val desc = extractStringOrFirst(obj, "description")
            val rawLang = extractStringOrFirst(obj, "language")?.lowercase(Locale.ROOT)
            val lang = when {
                rawLang == null -> spec.defaultLanguageTag
                rawLang.startsWith("ar") -> "ar"
                rawLang.startsWith("en") -> "en"
                else -> rawLang.take(2)
            }
            SearchResultItem(
                extensionId = descriptor.id,
                externalId = id,
                contentType = spec.contentType,
                title = title,
                creator = creator,
                summary = desc,
                coverUrl = "$base/services/img/${encodePathSegment(id)}",
                languageTag = lang,
                availableFormats = listOf(BookFormat.EPUB, BookFormat.PDF),
                sourcePageUrl = "$base/details/${encodePathSegment(id)}"
            )
        }
        return ExtensionResult.Success(
            SearchPage(items = items, hasNextPage = page * 20 < numFound)
        )
    }

    private suspend fun fetchArchiveDetails(identifier: String): ExtensionResult<WorkDetails> {
        val template = spec.detailsUrlTemplate ?: return ExtensionResult.Failure(
            ExtensionError(ExtensionErrorCode.UNSUPPORTED_OPERATION, "Missing detailsUrlTemplate")
        )
        val url = renderTemplate(template, mapOf("id" to encodePathSegment(identifier)))
        val bodyRes = host.httpGet(url)
        if (bodyRes is ExtensionResult.Failure) return bodyRes
        val bodyText = String((bodyRes as ExtensionResult.Success).data, StandardCharsets.UTF_8)
        val root = runCatching { json.parseToJsonElement(bodyText) as? JsonObject }.getOrNull()
            ?: return ExtensionResult.Failure(ExtensionError(ExtensionErrorCode.PARSE_ERROR, "Invalid Archive.org metadata JSON"))
        val meta = root["metadata"] as? JsonObject
            ?: return ExtensionResult.Failure(ExtensionError(ExtensionErrorCode.NOT_FOUND, "Archive.org item metadata not found"))
        val base = (spec.assetBaseUrl ?: "https://archive.org").trimEnd('/')

        val title = extractStringOrFirst(meta, "title") ?: identifier
        val creator = extractStringOrFirst(meta, "creator")
        val description = extractStringOrFirst(meta, "description")?.let { HtmlSanitizer.toPlainText(it) }
        val rawLang = extractStringOrFirst(meta, "language")?.lowercase(Locale.ROOT)
        val lang = when {
            rawLang == null -> spec.defaultLanguageTag
            rawLang.startsWith("ar") -> "ar"
            rawLang.startsWith("en") -> "en"
            else -> rawLang.take(2)
        }

        val files = (root["files"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
        val chapters = mutableListOf<ChapterSummary>()
        val formats = mutableListOf<BookFormat>()

        val epubFile = files.firstOrNull { f ->
            val name = extractString(f, "name").orEmpty()
            val priv = extractString(f, "private")
            priv != "true" && name.endsWith(".epub", ignoreCase = true)
        }
        val pdfFile = files.firstOrNull { f ->
            val name = extractString(f, "name").orEmpty()
            val priv = extractString(f, "private")
            priv != "true" && name.endsWith(".pdf", ignoreCase = true)
        }
        val txtFile = files.firstOrNull { f ->
            val name = extractString(f, "name").orEmpty()
            val priv = extractString(f, "private")
            priv != "true" && name.endsWith(".txt", ignoreCase = true) && !name.contains("_djvu.txt", ignoreCase = true)
        }

        epubFile?.let {
            val fileName = extractString(it, "name")!!
            formats.add(BookFormat.EPUB)
            chapters.add(
                ChapterSummary(
                    externalId = "epub",
                    title = "EPUB Edition ($fileName)",
                    chapterNumber = 1f,
                    languageTag = lang,
                    sourceUrl = "$base/download/${encodePathSegment(identifier)}/${encodeArchivePath(fileName)}",
                    format = BookFormat.EPUB,
                    downloadPermitted = true
                )
            )
        }
        pdfFile?.let {
            val fileName = extractString(it, "name")!!
            formats.add(BookFormat.PDF)
            chapters.add(
                ChapterSummary(
                    externalId = "pdf",
                    title = "PDF Edition ($fileName)",
                    chapterNumber = 2f,
                    languageTag = lang,
                    sourceUrl = "$base/download/${encodePathSegment(identifier)}/${encodeArchivePath(fileName)}",
                    format = BookFormat.PDF,
                    downloadPermitted = true
                )
            )
        }
        txtFile?.let {
            val fileName = extractString(it, "name")!!
            formats.add(BookFormat.ONLINE_TEXT)
            chapters.add(
                ChapterSummary(
                    externalId = "text",
                    title = "Plain Text Edition ($fileName)",
                    chapterNumber = 3f,
                    languageTag = lang,
                    sourceUrl = "$base/download/${encodePathSegment(identifier)}/${encodeArchivePath(fileName)}",
                    format = BookFormat.ONLINE_TEXT,
                    downloadPermitted = true
                )
            )
        }

        return ExtensionResult.Success(
            WorkDetails(
                extensionId = descriptor.id,
                externalId = identifier,
                contentType = spec.contentType,
                title = title,
                creator = creator,
                description = description,
                coverUrl = "$base/services/img/${encodePathSegment(identifier)}",
                languageTag = lang,
                availableFormats = formats,
                chapters = chapters,
                sourcePageUrl = "$base/details/${encodePathSegment(identifier)}"
            )
        )
    }

    // --- Arabic Wikisource + ws-export EPUB ---

    private suspend fun executeWikisourceSearch(url: String, offset: Int): ExtensionResult<SearchPage> {
        val bodyRes = host.httpGet(url)
        if (bodyRes is ExtensionResult.Failure) return bodyRes
        val bodyText = String((bodyRes as ExtensionResult.Success).data, StandardCharsets.UTF_8)
        val root = runCatching { json.parseToJsonElement(bodyText) as? JsonObject }.getOrNull()
            ?: return ExtensionResult.Failure(ExtensionError(ExtensionErrorCode.PARSE_ERROR, "Invalid Wikisource JSON response"))
        val queryObj = root["query"] as? JsonObject ?: return ExtensionResult.Success(SearchPage(emptyList(), false))
        val totalHits = (resolvePath(queryObj, "searchinfo.totalhits") as? JsonPrimitive)?.intOrNull ?: 0
        val arr = queryObj["search"] as? JsonArray ?: JsonArray(emptyList())
        val base = (spec.assetBaseUrl ?: "https://ar.wikisource.org").trimEnd('/')

        val items = arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val title = extractString(obj, "title") ?: return@mapNotNull null
            val snippet = extractString(obj, "snippet")?.let { HtmlSanitizer.toPlainText(it) }
            SearchResultItem(
                extensionId = descriptor.id,
                externalId = title,
                contentType = ContentType.BOOK,
                title = title,
                summary = snippet,
                languageTag = spec.defaultLanguageTag,
                availableFormats = listOf(BookFormat.EPUB, BookFormat.ONLINE_TEXT),
                sourcePageUrl = "$base/wiki/${encodePathSegment(title.replace(' ', '_'))}"
            )
        }
        return ExtensionResult.Success(SearchPage(items = items, hasNextPage = offset + items.size < totalHits))
    }

    private suspend fun fetchWikisourceDetails(pageTitle: String): ExtensionResult<WorkDetails> {
        val template = spec.detailsUrlTemplate ?: return ExtensionResult.Failure(
            ExtensionError(ExtensionErrorCode.UNSUPPORTED_OPERATION, "Missing detailsUrlTemplate")
        )
        val encodedPage = encodeQueryParam(pageTitle)
        val parseUrl = renderTemplate(template, mapOf("id" to encodedPage))
        val bodyRes = host.httpGet(parseUrl)
        if (bodyRes is ExtensionResult.Failure) return bodyRes
        val bodyText = String((bodyRes as ExtensionResult.Success).data, StandardCharsets.UTF_8)
        val root = runCatching { json.parseToJsonElement(bodyText) as? JsonObject }.getOrNull()
            ?: return ExtensionResult.Failure(ExtensionError(ExtensionErrorCode.PARSE_ERROR, "Invalid Wikisource parse JSON"))
        if (root["error"] != null) {
            return ExtensionResult.Failure(ExtensionError(ExtensionErrorCode.NOT_FOUND, "Wikisource page not found: $pageTitle"))
        }
        val displayTitle = extractString(root, "parse.displaytitle")?.let { HtmlSanitizer.toPlainText(it) } ?: pageTitle
        val previewHtml = extractString(root, "parse.text.*").orEmpty()
        val preview = HtmlSanitizer.toPlainText(previewHtml).take(400).takeIf { it.isNotBlank() }

        val chapters = buildList {
            spec.epubExportUrlTemplate?.let { epubTmpl ->
                add(
                    ChapterSummary(
                        externalId = "epub",
                        title = "EPUB Edition (Wikisource Export)",
                        chapterNumber = 1f,
                        languageTag = spec.defaultLanguageTag,
                        sourceUrl = renderTemplate(epubTmpl, mapOf("id" to encodedPage)),
                        format = BookFormat.EPUB,
                        downloadPermitted = true
                    )
                )
            }
            add(
                ChapterSummary(
                    externalId = "html",
                    title = "Online Reading (RTL Text)",
                    chapterNumber = 2f,
                    languageTag = spec.defaultLanguageTag,
                    sourceUrl = parseUrl,
                    format = BookFormat.ONLINE_TEXT,
                    downloadPermitted = false
                )
            )
        }
        val base = (spec.assetBaseUrl ?: "https://ar.wikisource.org").trimEnd('/')
        return ExtensionResult.Success(
            WorkDetails(
                extensionId = descriptor.id,
                externalId = pageTitle,
                contentType = ContentType.BOOK,
                title = displayTitle,
                creator = "Wikisource (${spec.defaultLanguageTag.uppercase(Locale.ROOT)})",
                description = preview,
                languageTag = spec.defaultLanguageTag,
                availableFormats = listOf(BookFormat.EPUB, BookFormat.ONLINE_TEXT),
                chapters = chapters,
                sourcePageUrl = "$base/wiki/${encodePathSegment(pageTitle.replace(' ', '_'))}"
            )
        )
    }

    // --- Pepper&Carrot CC-BY 4.0 Open Webcomic (English + Arabic) ---

    private suspend fun executePepperCarrotSearch(
        url: String,
        rawQuery: String,
        langFilter: String
    ): ExtensionResult<SearchPage> {
        val bodyRes = host.httpGet(url)
        if (bodyRes is ExtensionResult.Failure) return bodyRes
        val bodyText = String((bodyRes as ExtensionResult.Success).data, StandardCharsets.UTF_8)
        val arr = runCatching { json.parseToJsonElement(bodyText) as? JsonArray }.getOrNull()
            ?: return ExtensionResult.Failure(ExtensionError(ExtensionErrorCode.PARSE_ERROR, "Invalid Pepper&Carrot episodes JSON"))
        val base = (spec.assetBaseUrl ?: "https://www.peppercarrot.com/0_sources").trimEnd('/')
        val q = rawQuery.lowercase(Locale.ROOT)
        val showAll = q in setOf("*", "all", "pepper", "carrot", "pepper&carrot", "comic", "manga", "manhwa", "webcomic", "مانهوا", "مانجا", "كوميك")

        val items = arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val name = extractString(obj, "name") ?: return@mapNotNull null
            val totalPages = (obj["total_pages"] as? JsonPrimitive)?.intOrNull ?: 0
            if (totalPages <= 0) return@mapNotNull null
            val langs = (obj["translated_languages"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase(Locale.ROOT) }
                .orEmpty()
            val hasAr = "ar" in langs
            val hasEn = "en" in langs
            if (!hasAr && !hasEn) return@mapNotNull null
            if (langFilter == "ar" && !hasAr) return@mapNotNull null
            if (langFilter == "en" && !hasEn) return@mapNotNull null

            val epNum = extractEpisodeNumber(name)
            val prettyTitle = formatPepperCarrotTitle(name, epNum)
            if (!showAll && !prettyTitle.lowercase(Locale.ROOT).contains(q) && !name.lowercase(Locale.ROOT).contains(q) && epNum != q) {
                return@mapNotNull null
            }
            val coverLang = when {
                langFilter == "ar" && hasAr -> "ar"
                hasEn -> "en"
                else -> "ar"
            }
            SearchResultItem(
                extensionId = descriptor.id,
                externalId = name,
                contentType = spec.contentType,
                title = prettyTitle,
                creator = "David Revoy (CC-BY 4.0)",
                summary = buildString {
                    append("Pepper&Carrot Episode $epNum · $totalPages pages · ")
                    if (hasAr && hasEn) append("Arabic (RTL) & English")
                    else if (hasAr) append("Arabic (RTL)")
                    else append("English")
                },
                coverUrl = "$base/$name/low-res/${coverLang}_Pepper-and-Carrot_by-David-Revoy_E${epNum}P00.jpg",
                languageTag = if (hasAr && langFilter == "ar") "ar" else if (hasEn) "en" else "ar",
                genres = listOf("Fantasy", "Webcomic", "CC-BY 4.0"),
                sourcePageUrl = "https://www.peppercarrot.com/"
            )
        }
        return ExtensionResult.Success(SearchPage(items = items, hasNextPage = false))
    }

    private suspend fun fetchPepperCarrotDetails(episodeName: String): ExtensionResult<WorkDetails> {
        val bodyRes = host.httpGet(spec.searchUrlTemplate)
        if (bodyRes is ExtensionResult.Failure) return bodyRes
        val bodyText = String((bodyRes as ExtensionResult.Success).data, StandardCharsets.UTF_8)
        val arr = runCatching { json.parseToJsonElement(bodyText) as? JsonArray }.getOrNull()
            ?: return ExtensionResult.Failure(ExtensionError(ExtensionErrorCode.PARSE_ERROR, "Invalid Pepper&Carrot episodes JSON"))
        val obj = arr.mapNotNull { it as? JsonObject }.firstOrNull { extractString(it, "name") == episodeName }
            ?: return ExtensionResult.Failure(ExtensionError(ExtensionErrorCode.NOT_FOUND, "Episode not found: $episodeName"))
        val totalPages = (obj["total_pages"] as? JsonPrimitive)?.intOrNull ?: 0
        val langs = (obj["translated_languages"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.lowercase(Locale.ROOT) }
            .orEmpty()
        val hasAr = "ar" in langs
        val hasEn = "en" in langs
        val epNum = extractEpisodeNumber(episodeName)
        val base = (spec.assetBaseUrl ?: "https://www.peppercarrot.com/0_sources").trimEnd('/')

        val chapters = buildList {
            if (hasAr) {
                add(
                    ChapterSummary(
                        externalId = "ar",
                        title = "Episode $epNum — العربية (Arabic · $totalPages pages)",
                        chapterNumber = 1f,
                        languageTag = "ar",
                        sourceUrl = "$base/$episodeName/low-res/ar_Pepper-and-Carrot_by-David-Revoy_E${epNum}P01.jpg",
                        format = null,
                        downloadPermitted = false
                    )
                )
            }
            if (hasEn) {
                add(
                    ChapterSummary(
                        externalId = "en",
                        title = "Episode $epNum — English ($totalPages pages)",
                        chapterNumber = 2f,
                        languageTag = "en",
                        sourceUrl = "$base/$episodeName/low-res/en_Pepper-and-Carrot_by-David-Revoy_E${epNum}P01.jpg",
                        format = null,
                        downloadPermitted = false
                    )
                )
            }
        }
        val coverLang = if (hasEn) "en" else "ar"
        return ExtensionResult.Success(
            WorkDetails(
                extensionId = descriptor.id,
                externalId = episodeName,
                contentType = spec.contentType,
                title = formatPepperCarrotTitle(episodeName, epNum),
                creator = "David Revoy (CC-BY 4.0)",
                description = "Official open-source webcomic published under Creative Commons Attribution 4.0 (CC-BY 4.0). $totalPages illustrated pages.",
                coverUrl = "$base/$episodeName/low-res/${coverLang}_Pepper-and-Carrot_by-David-Revoy_E${epNum}P00.jpg",
                languageTag = if (hasEn) "en" else "ar",
                genres = listOf("Fantasy", "Comedy", "CC-BY 4.0"),
                chapters = chapters,
                sourcePageUrl = "https://www.peppercarrot.com/"
            )
        )
    }

    private suspend fun resolvePepperCarrotPages(episodeName: String, lang: String): ExtensionResult<ChapterPayload> {
        val cleanLang = if (lang == "ar" || lang == "en") lang else "en"
        val bodyRes = host.httpGet(spec.searchUrlTemplate)
        if (bodyRes is ExtensionResult.Failure) return bodyRes
        val bodyText = String((bodyRes as ExtensionResult.Success).data, StandardCharsets.UTF_8)
        val arr = runCatching { json.parseToJsonElement(bodyText) as? JsonArray }.getOrNull()
            ?: return ExtensionResult.Failure(ExtensionError(ExtensionErrorCode.PARSE_ERROR, "Invalid Pepper&Carrot episodes JSON"))
        val obj = arr.mapNotNull { it as? JsonObject }.firstOrNull { extractString(it, "name") == episodeName }
            ?: return ExtensionResult.Failure(ExtensionError(ExtensionErrorCode.NOT_FOUND, "Episode not found: $episodeName"))
        val totalPages = (obj["total_pages"] as? JsonPrimitive)?.intOrNull ?: 0
        if (totalPages <= 0) {
            return ExtensionResult.Failure(ExtensionError(ExtensionErrorCode.NOT_FOUND, "Episode has no pages"))
        }
        val epNum = extractEpisodeNumber(episodeName)
        val base = (spec.assetBaseUrl ?: "https://www.peppercarrot.com/0_sources").trimEnd('/')
        val pageUrls = (1..totalPages).map { page ->
            val pStr = page.toString().padStart(2, '0')
            "$base/$episodeName/low-res/${cleanLang}_Pepper-and-Carrot_by-David-Revoy_E${epNum}P${pStr}.jpg"
        }
        if (pageUrls.any { !host.isUrlAllowed(it) }) {
            return ExtensionResult.Failure(ExtensionError(ExtensionErrorCode.DOMAIN_NOT_ALLOWED, "Image URL host is not in allowlist"))
        }
        return ExtensionResult.Success(
            ChapterPayload.ImagePageList(
                pageUrls = pageUrls,
                defaultDirection = if (cleanLang == "ar") ReadingDirection.RTL else spec.defaultReadingDirection
            )
        )
    }

    private fun extractEpisodeNumber(name: String): String {
        val match = Regex("^ep(\\d+)", RegexOption.IGNORE_CASE).find(name)
        return match?.groupValues?.getOrNull(1)?.padStart(2, '0') ?: "01"
    }

    private fun formatPepperCarrotTitle(name: String, epNum: String): String {
        val slug = name.substringAfter('_', name).replace('-', ' ')
        return "Ep $epNum: $slug"
    }

    // --- Existing Generic JSON_API & HTML_CSS modes ---

    private suspend fun executeJsonSearch(url: String): ExtensionResult<SearchPage> {
        val bodyRes = host.httpGet(url)
        if (bodyRes is ExtensionResult.Failure) return bodyRes
        val bodyText = String((bodyRes as ExtensionResult.Success).data, StandardCharsets.UTF_8)
        val root = runCatching { json.parseToJsonElement(bodyText) as? JsonObject }.getOrNull()
            ?: return ExtensionResult.Failure(
                ExtensionError(ExtensionErrorCode.PARSE_ERROR, "Expected JSON object from search endpoint")
            )
        val arr = resolvePath(root, spec.jsonMapping.resultsArrayPath) as? JsonArray
            ?: return ExtensionResult.Failure(
                ExtensionError(ExtensionErrorCode.PARSE_ERROR, "Missing JSON array at '${spec.jsonMapping.resultsArrayPath}'")
            )
        val items = arr.mapNotNull { el -> (el as? JsonObject)?.let(::mapJsonWorkItem) }
        val hasNext = spec.jsonMapping.nextPageField?.let { field ->
            val el = resolvePath(root, field)
            el is JsonPrimitive && !el.contentOrNull.isNullOrBlank()
        } ?: false
        return ExtensionResult.Success(SearchPage(items = items, hasNextPage = hasNext))
    }

    private suspend fun executeHtmlSearch(url: String): ExtensionResult<SearchPage> {
        val mapping = spec.htmlMapping ?: return ExtensionResult.Failure(
            ExtensionError(ExtensionErrorCode.PARSE_ERROR, "HTML_CSS mode requires htmlMapping")
        )
        val bodyRes = host.httpGet(url)
        if (bodyRes is ExtensionResult.Failure) return bodyRes
        val bodyText = String((bodyRes as ExtensionResult.Success).data, StandardCharsets.UTF_8)
        val doc = Jsoup.parse(bodyText, url)
        val items = doc.select(mapping.itemSelector).mapNotNull { el ->
            val title = el.selectFirst(mapping.titleSelector)?.text()?.trim().orEmpty()
            val linkEl = el.selectFirst(mapping.linkSelector)
            val rawLink = linkEl?.absUrl("href")?.trim().orEmpty()
            val id = linkEl?.attr(mapping.idAttribute)?.trim().orEmpty().ifEmpty { rawLink }
            if (title.isEmpty() || id.isEmpty()) return@mapNotNull null
            val cover = mapping.coverSelector?.let { sel ->
                el.selectFirst(sel)?.absUrl("src")?.takeIf { it.startsWith("https://") }
            }
            val creator = mapping.creatorSelector?.let { sel -> el.selectFirst(sel)?.text()?.trim() }
            SearchResultItem(
                extensionId = descriptor.id,
                externalId = id,
                contentType = spec.contentType,
                title = title,
                creator = creator?.takeIf { it.isNotEmpty() },
                coverUrl = cover,
                languageTag = spec.defaultLanguageTag,
                sourcePageUrl = rawLink.takeIf { it.startsWith("https://") }
            )
        }
        return ExtensionResult.Success(SearchPage(items = items, hasNextPage = false))
    }

    private fun mapJsonWorkItem(obj: JsonObject): SearchResultItem? {
        val m = spec.jsonMapping
        val id = extractString(obj, m.idPath) ?: return null
        val title = extractString(obj, m.titlePath) ?: return null
        val creator = m.creatorPath?.let { extractString(obj, it) }
        val summary = m.summaryPath?.let { extractString(obj, it) }
        val lang = m.languagePath?.let { extractString(obj, it) } ?: spec.defaultLanguageTag
        val genres = m.genresPath?.let { path ->
            (resolvePath(obj, path) as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
                ?.take(8)
        } ?: emptyList()

        val formatsObj = m.formatsMapPath?.let { resolvePath(obj, it) as? JsonObject }
        val epubUrl = firstHttpsUrl(formatsObj, m.epubMimeKeys)
        val pdfUrl = firstHttpsUrl(formatsObj, m.pdfMimeKeys)
            ?: m.pdfUrlPath?.let { path -> extractString(obj, path)?.takeIf { it.startsWith("https://", ignoreCase = true) } }
        val htmlUrl = firstHttpsUrl(formatsObj, m.htmlMimeKeys)
        val textUrl = firstHttpsUrl(formatsObj, m.textMimeKeys)
        val coverUrl = m.coverUrlPath?.let { extractString(obj, it)?.takeIf { u -> u.startsWith("https://") } }
            ?: firstHttpsUrl(formatsObj, m.coverMimeKeys)

        val formats = buildList {
            if (epubUrl != null) add(BookFormat.EPUB)
            if (pdfUrl != null) add(BookFormat.PDF)
            if (htmlUrl != null || textUrl != null) add(BookFormat.ONLINE_TEXT)
        }
        return SearchResultItem(
            extensionId = descriptor.id,
            externalId = id,
            contentType = spec.contentType,
            title = title,
            creator = creator,
            summary = summary,
            coverUrl = coverUrl,
            languageTag = lang,
            genres = genres,
            availableFormats = formats,
            downloadUrl = epubUrl ?: pdfUrl,
            readableHtmlUrl = htmlUrl,
            readableTextUrl = textUrl,
            sourcePageUrl = sourcePageUrlFor(id) ?: htmlUrl ?: epubUrl ?: pdfUrl ?: textUrl
        )
    }

    private fun buildWorkDetailsFromItem(item: SearchResultItem, detailsUrl: String): WorkDetails {
        val chapters = buildList {
            if (item.downloadUrl != null && BookFormat.EPUB in item.availableFormats) {
                add(
                    ChapterSummary(
                        externalId = "epub",
                        title = "EPUB Edition",
                        chapterNumber = 1f,
                        languageTag = item.languageTag,
                        sourceUrl = item.downloadUrl,
                        format = BookFormat.EPUB,
                        downloadPermitted = true
                    )
                )
            }
            if (item.downloadUrl != null && BookFormat.PDF in item.availableFormats && BookFormat.EPUB !in item.availableFormats) {
                add(
                    ChapterSummary(
                        externalId = "pdf",
                        title = "PDF Edition",
                        chapterNumber = 1f,
                        languageTag = item.languageTag,
                        sourceUrl = item.downloadUrl,
                        format = BookFormat.PDF,
                        downloadPermitted = true
                    )
                )
            }
            if (item.readableHtmlUrl != null) {
                add(
                    ChapterSummary(
                        externalId = "html",
                        title = "Online Reading (HTML)",
                        chapterNumber = 2f,
                        languageTag = item.languageTag,
                        sourceUrl = item.readableHtmlUrl,
                        format = BookFormat.ONLINE_TEXT,
                        downloadPermitted = false
                    )
                )
            }
            if (item.readableTextUrl != null) {
                add(
                    ChapterSummary(
                        externalId = "text",
                        title = "Plain Text Edition",
                        chapterNumber = 3f,
                        languageTag = item.languageTag,
                        sourceUrl = item.readableTextUrl,
                        format = BookFormat.ONLINE_TEXT,
                        downloadPermitted = true
                    )
                )
            }
        }
        return WorkDetails(
            extensionId = descriptor.id,
            externalId = item.externalId,
            contentType = item.contentType,
            title = item.title,
            creator = item.creator,
            description = item.summary,
            coverUrl = item.coverUrl,
            languageTag = item.languageTag,
            genres = item.genres,
            availableFormats = item.availableFormats,
            chapters = chapters,
            sourcePageUrl = sourcePageUrlFor(item.externalId) ?: item.sourcePageUrl ?: detailsUrl
        )
    }

    private fun sourcePageUrlFor(id: String): String? {
        val template = spec.sourcePageUrlTemplate ?: return null
        val url = renderTemplate(template, mapOf("id" to encodePathSegment(id)))
        return url.takeIf { it.startsWith("https://") && host.isUrlAllowed(it) }
    }

    private fun firstHttpsUrl(formatsObj: JsonObject?, keys: List<String>): String? {
        if (formatsObj == null) return null
        for (key in keys) {
            val raw = (formatsObj[key] as? JsonPrimitive)?.contentOrNull?.trim() ?: continue
            if (raw.startsWith("https://", ignoreCase = true)) {
                return raw
            }
        }
        return null
    }

    private fun resolvePath(root: JsonElement, path: String): JsonElement? {
        var current: JsonElement = root
        for (segment in path.split('.')) {
            if (segment.isEmpty()) continue
            current = when (current) {
                is JsonObject -> current[segment] ?: return null
                is JsonArray -> {
                    val idx = segment.toIntOrNull() ?: return null
                    current.getOrNull(idx) ?: return null
                }
                else -> return null
            }
        }
        return current
    }

    private fun extractString(root: JsonObject, path: String): String? {
        val el = resolvePath(root, path) ?: return null
        return (el as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun extractStringOrFirst(root: JsonObject, key: String): String? {
        val el = root[key] ?: return null
        return when (el) {
            is JsonPrimitive -> el.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            is JsonArray -> el.firstNotNullOfOrNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
            else -> null
        }
    }

    private fun renderTemplate(template: String, values: Map<String, String>): String {
        var out = template
        values.forEach { (k, v) -> out = out.replace("{$k}", v) }
        return out.replace("|", "%7C")
    }

    private fun encodeQueryParam(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun encodePathSegment(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private fun encodeArchivePath(fileName: String): String =
        fileName.split('/').joinToString("/") { encodePathSegment(it) }

    private fun escapeHtml(raw: String): String =
        raw.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

    companion object {
        private val specJson = Json { ignoreUnknownKeys = true }

        fun parseSpec(rawJson: String): Result<DeclarativePipelineSpec> = runCatching {
            specJson.decodeFromString<DeclarativePipelineSpec>(rawJson)
        }
    }
}

/**
 * Built-in authorized open-access catalog descriptors (public-domain works only).
 */
object BuiltInCatalog {
    const val GUTENDEX_EXTENSION_ID = "org.booksmanhwa.builtin.gutendex"

    val gutendexDescriptor = ExtensionDescriptor(
        id = GUTENDEX_EXTENSION_ID,
        name = "Project Gutenberg (Gutendex)",
        description = "Open-access public-domain books via the Gutendex catalog API (EPUB & online text).",
        author = "Books & Manhwa Platform",
        versionName = "1.0.0",
        versionCode = 1,
        apiVersion = CURRENT_EXTENSION_API_VERSION,
        runtimeType = ExtensionRuntimeType.DECLARATIVE_PIPELINE,
        supportedTypes = setOf(ContentType.BOOK),
        supportedLanguages = setOf("en", "ar", "fr", "es", "de"),
        defaultReadingDirection = ReadingDirection.LTR,
        permissions = ExtensionPermissions(
            networkDomains = setOf("gutendex.com", "gutenberg.org", "*.gutenberg.org"),
            capabilities = setOf(ExtensionCapability.NETWORK_HTTPS, ExtensionCapability.HTML_PARSE_HOST)
        ),
        rateLimit = RateLimitPolicy(maxRequestsPerMinute = 30, maxConcurrentRequests = 2),
        isBuiltInOpenAccess = true
    )

    val gutendexSpec = DeclarativePipelineSpec(
        mode = DeclarativeMode.JSON_API,
        searchUrlTemplate = "https://gutendex.com/books/?search={query}&page={page}",
        detailsUrlTemplate = "https://gutendex.com/books/{id}/",
        contentType = ContentType.BOOK,
        defaultReadingDirection = ReadingDirection.LTR,
        jsonMapping = JsonFieldMapping()
    )
}