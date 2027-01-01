package com.booksmanhwa.platform.reader.comics

import com.booksmanhwa.platform.core.security.ArchiveExtractResult
import com.booksmanhwa.platform.core.security.ArchiveLimits
import com.booksmanhwa.platform.core.security.SafeArchiveExtractor
import java.io.File

data class ComicPageData(
    val name: String,
    val bytes: ByteArray
)

/**
 * Loads `.cbz` / `.zip` comic archives through [SafeArchiveExtractor] with natural numeric
 * ordering (e.g., `page_2.jpg` before `page_10.jpg`) and strict zip-slip/symlink/bomb limits.
 */
object CbzArchiveLoader {
    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp")
    private val naturalChunkRegex = Regex("(\\d+|\\D+)")

    private val comicLimits = ArchiveLimits(
        maxEntries = 500,
        maxEntryBytes = 16L * 1024L * 1024L,
        maxTotalBytes = 160L * 1024L * 1024L,
        maxCompressionRatio = 20.0
    )

    fun loadFromBytes(archiveBytes: ByteArray): Result<List<ComicPageData>> {
        val extracted = SafeArchiveExtractor.extractToMemory(archiveBytes, comicLimits)
        if (extracted !is ArchiveExtractResult.Success) {
            val err = extracted as ArchiveExtractResult.Failure
            return Result.failure(IllegalArgumentException(err.message))
        }
        val pages = extracted.files.entries
            .filter { (path, _) ->
                val ext = path.substringAfterLast('.', "").lowercase()
                ext in imageExtensions
            }
            .sortedWith { a, b -> compareNatural(a.key, b.key) }
            .map { (path, data) -> ComicPageData(path, data) }

        return if (pages.isEmpty()) {
            Result.failure(IllegalArgumentException("No supported image pages found in archive"))
        } else {
            Result.success(pages)
        }
    }

    fun loadFromFile(file: File): Result<List<ComicPageData>> {
        if (!file.exists() || !file.isFile) {
            return Result.failure(IllegalArgumentException("Archive file does not exist"))
        }
        if (file.length() > comicLimits.maxTotalBytes) {
            return Result.failure(IllegalArgumentException("Archive file exceeds maximum allowed size"))
        }
        return loadFromBytes(file.readBytes())
    }

    internal fun compareNatural(a: String, b: String): Int {
        val ca = naturalChunkRegex.findAll(a.lowercase()).map { it.value }.toList()
        val cb = naturalChunkRegex.findAll(b.lowercase()).map { it.value }.toList()
        val count = minOf(ca.size, cb.size)
        for (i in 0 until count) {
            val sa = ca[i]
            val sb = cb[i]
            if (sa == sb) continue
            val na = sa.toLongOrNull()
            val nb = sb.toLongOrNull()
            val cmp = if (na != null && nb != null) na.compareTo(nb) else sa.compareTo(sb)
            if (cmp != 0) return cmp
        }
        return ca.size.compareTo(cb.size)
    }
}
