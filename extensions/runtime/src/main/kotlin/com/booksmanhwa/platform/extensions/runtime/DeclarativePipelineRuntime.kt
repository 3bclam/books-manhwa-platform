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
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

@Serializable
enum class DeclarativeMode {
    JSON_API,
    HTML_CSS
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
        val langParam = query.languageTag?.trim()?.lowercase()?.takeIf { it.matches(Regex("^[a-z]{2,3}$")) } ?: ""
        val url = renderTemplate(
            spec.searchUrlTemplate,
            mapOf(
                "query" to encodeQueryParam(trimmed),
                "page" to query.page.toString(),
                "lang" to encodeQueryParam(langParam)
            )
        )
        return when (spec.mode) {
            DeclarativeMode.JSON_API -> executeJsonSearch(url)
            DeclarativeMode.HTML_CSS -> executeHtmlSearch(url)
        }
    }

    override suspend fun getDetails(externalId: String): ExtensionResult<WorkDetails> {
        val cleanId = externalId.trim()
        if (cleanId.isEmpty() || cleanId.contains("..") || cleanId.contains('/')) {
            return ExtensionResult.Failure(
                ExtensionError(ExtensionErrorCode.INVALID_INPUT, "Invalid external item id")
            )
        }
        val template = spec.detailsUrlTemplate ?: return ExtensionResult.Failure(
            ExtensionError(ExtensionErrorCode.UNSUPPORTED_OPERATION, "Extension does not define details endpoint")
        )
        val url = renderTemplate(template, mapOf("id" to encodeQueryParam(cleanId)))
        val bodyRes = host.httpGet(url)
        if (bodyRes is ExtensionResult.Failure) return bodyRes
        val bodyText = String((bodyRes as ExtensionResult.Success).data, StandardCharsets.UTF_8)

        return when (spec.mode) {
            DeclarativeMode.JSON_API -> {
                val obj = runCatching { json.parseToJsonElement(bodyText) as? JsonObject }.getOrNull()
                    ?: return ExtensionResult.Failure(
                        ExtensionError(ExtensionErrorCode.PARSE_ERROR, "Expected JSON object from details endpoint")
                    )
                val item = mapJsonWorkItem(obj)
                    ?: return ExtensionResult.Failure(
                        ExtensionError(ExtensionErrorCode.PARSE_ERROR, "Details JSON missing required id/title")
                    )
                ExtensionResult.Success(buildWorkDetailsFromItem(item, url))
            }
            DeclarativeMode.HTML_CSS -> {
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
                        sourcePageUrl = url
                    )
                )
            }
        }
    }

    override suspend fun getChapterPayload(
        externalId: String,
        chapterId: String
    ): ExtensionResult<ChapterPayload> {
        // Chapter ID encodes format prefix ("epub", "pdf", "html", "text") resolved via live details.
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
                val looksHtml = chapter.externalId == "html" || raw.contains("<html", ignoreCase = true) || raw.contains("<p", ignoreCase = true)
                val sanitizedHtml = if (looksHtml) HtmlSanitizer.sanitize(raw, sourceUrl) else "<pre>${escapeHtml(raw)}</pre>"
                val plainText = if (looksHtml) HtmlSanitizer.toPlainText(raw) else raw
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
        val lang = m.languagePath?.let { extractString(obj, it) } ?: "en"
        val genres = m.genresPath?.let { path ->
            (resolvePath(obj, path) as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty) }
                ?.take(8)
        } ?: emptyList()

        val formatsObj = m.formatsMapPath?.let { resolvePath(obj, it) as? JsonObject }
        val epubUrl = firstHttpsUrl(formatsObj, m.epubMimeKeys)
        val pdfUrl = firstHttpsUrl(formatsObj, m.pdfMimeKeys)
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
            sourcePageUrl = htmlUrl ?: epubUrl ?: pdfUrl ?: textUrl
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
            sourcePageUrl = item.sourcePageUrl ?: detailsUrl
        )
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

    private fun renderTemplate(template: String, values: Map<String, String>): String {
        var out = template
        values.forEach { (k, v) -> out = out.replace("{$k}", v) }
        return out
    }

    private fun encodeQueryParam(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun escapeHtml(raw: String): String =
        raw.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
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
