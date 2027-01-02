package com.booksmanhwa.platform.reader.epub

import com.booksmanhwa.platform.core.security.ArchiveExtractResult
import com.booksmanhwa.platform.core.security.ArchiveLimits
import com.booksmanhwa.platform.core.security.HtmlSanitizer
import com.booksmanhwa.platform.core.security.SafeArchiveExtractor
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.File
import java.nio.charset.StandardCharsets

data class EpubChapter(
    val id: String,
    val title: String,
    val plainText: String,
    val isRtl: Boolean
)

data class ParsedEpubBook(
    val title: String,
    val author: String?,
    val languageTag: String,
    val isRtl: Boolean,
    val chapters: List<EpubChapter>
)

/**
 * Pure-Kotlin EPUB 2/3 parser built on top of [SafeArchiveExtractor] and [HtmlSanitizer].
 * Parses `META-INF/container.xml`, OPF metadata/manifest/spine, and sanitizes every chapter
 * into safe plain text without executing untrusted JavaScript or opening a WebView.
 */
object EpubBookParser {

    private val epubLimits = ArchiveLimits(
        maxEntries = 1024,
        maxEntryBytes = 12L * 1024L * 1024L,
        maxTotalBytes = 96L * 1024L * 1024L,
        maxCompressionRatio = 25.0
    )

    fun parseFromFile(file: File): Result<ParsedEpubBook> {
        if (!file.exists() || !file.isFile) {
            return Result.failure(IllegalArgumentException("EPUB file does not exist"))
        }
        if (file.length() > epubLimits.maxTotalBytes) {
            return Result.failure(IllegalArgumentException("EPUB file exceeds maximum allowed size"))
        }
        return parseFromBytes(file.readBytes())
    }

    fun parseFromBytes(epubBytes: ByteArray): Result<ParsedEpubBook> {
        val extracted = SafeArchiveExtractor.extractToMemory(epubBytes, epubLimits)
        if (extracted !is ArchiveExtractResult.Success) {
            val err = extracted as ArchiveExtractResult.Failure
            return Result.failure(IllegalArgumentException(err.message))
        }
        val files = extracted.files
        val lowerIndex = files.keys.associateBy { it.lowercase() }

        val containerBytes = lowerIndex["meta-inf/container.xml"]?.let { files[it] }
            ?: return Result.failure(IllegalArgumentException("Missing META-INF/container.xml"))
        val containerDoc = Jsoup.parse(String(containerBytes, StandardCharsets.UTF_8), "", Parser.xmlParser())
        val opfPath = containerDoc.selectFirst("rootfile")?.attr("full-path")?.trim()?.takeIf { it.isNotEmpty() }
            ?: return Result.failure(IllegalArgumentException("Missing OPF rootfile path"))
        val opfBytes = lowerIndex[opfPath.lowercase()]?.let { files[it] }
            ?: return Result.failure(IllegalArgumentException("Missing OPF package document: $opfPath"))

        val opfDir = opfPath.substringBeforeLast('/', missingDelimiterValue = "")
        val opfDoc = Jsoup.parse(String(opfBytes, StandardCharsets.UTF_8), "", Parser.xmlParser())

        val title = opfDoc.selectFirst("metadata > title, dc\\:title")?.text()?.trim().orEmpty().ifEmpty { "Untitled Book" }
        val author = opfDoc.selectFirst("metadata > creator, dc\\:creator")?.text()?.trim()?.takeIf { it.isNotEmpty() }
        val language = opfDoc.selectFirst("metadata > language, dc\\:language")?.text()?.trim()?.lowercase().orEmpty().ifEmpty { "en" }
        val spineDir = opfDoc.selectFirst("spine")?.attr("page-progression-direction")?.lowercase()
        val bookIsRtl = spineDir == "rtl" || language.startsWith("ar") || language.startsWith("fa") || language.startsWith("ur") || language.startsWith("he")

        val manifestById = HashMap<String, String>()
        opfDoc.select("manifest > item").forEach { item ->
            val id = item.attr("id").trim()
            val href = item.attr("href").substringBefore('#').trim()
            val mediaType = item.attr("media-type").trim().lowercase()
            if (id.isNotEmpty() && href.isNotEmpty() &&
                (mediaType.contains("html") || mediaType.contains("xml") || href.endsWith(".xhtml", true) || href.endsWith(".html", true) || href.endsWith(".htm", true))
            ) {
                manifestById[id] = resolveRelativePath(opfDir, href)
            }
        }

        val chapters = mutableListOf<EpubChapter>()
        opfDoc.select("spine > itemref").forEachIndexed { idx, ref ->
            val idRef = ref.attr("idref").trim()
            val resolved = manifestById[idRef] ?: return@forEachIndexed
            val chapterBytes = lowerIndex[resolved.lowercase()]?.let { files[it] } ?: return@forEachIndexed
            val rawHtml = String(chapterBytes, StandardCharsets.UTF_8)
            val parsedHtml = Jsoup.parse(rawHtml)
            val rawHeading = parsedHtml.body().selectFirst("h1, h2")?.text()
                ?: parsedHtml.head().selectFirst("title")?.text()
            val heading = rawHeading?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() }
            val text = HtmlSanitizer.toPlainText(parsedHtml.body().html())
            if (text.isBlank()) return@forEachIndexed
            val chapterDir = parsedHtml.selectFirst("html, body")?.attr("dir")?.lowercase()
            val isRtl = when (chapterDir) {
                "rtl" -> true
                "ltr" -> false
                else -> bookIsRtl || containsMajorityArabic(text)
            }
            chapters.add(
                EpubChapter(
                    id = idRef.ifEmpty { "ch_${idx + 1}" },
                    title = heading ?: "Chapter ${idx + 1}",
                    plainText = text,
                    isRtl = isRtl
                )
            )
        }

        return if (chapters.isEmpty()) {
            Result.failure(IllegalArgumentException("EPUB contains no readable text chapters"))
        } else {
            Result.success(
                ParsedEpubBook(
                    title = title,
                    author = author,
                    languageTag = language,
                    isRtl = bookIsRtl,
                    chapters = chapters
                )
            )
        }
    }

    private fun resolveRelativePath(baseDir: String, relativeHref: String): String {
        val combined = if (baseDir.isEmpty()) relativeHref else "$baseDir/$relativeHref"
        val segments = ArrayDeque<String>()
        for (part in combined.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> if (segments.isNotEmpty()) segments.removeLast()
                else -> segments.addLast(part)
            }
        }
        return segments.joinToString("/")
    }

    private fun containsMajorityArabic(text: String): Boolean {
        var arabic = 0
        var latin = 0
        val sample = text.take(400)
        for (ch in sample) {
            when {
                ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' -> arabic++
                ch in 'a'..'z' || ch in 'A'..'Z' -> latin++
            }
        }
        return arabic > latin && arabic > 5
    }
}
