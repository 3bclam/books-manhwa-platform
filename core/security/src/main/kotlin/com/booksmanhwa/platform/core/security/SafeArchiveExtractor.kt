package com.booksmanhwa.platform.core.security

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.zip.ZipInputStream

data class ArchiveLimits(
    val maxEntries: Int = 128,
    val maxEntryBytes: Long = 8L * 1024L * 1024L,
    val maxTotalBytes: Long = 32L * 1024L * 1024L,
    val maxCompressionRatio: Double = 20.0,
    val ratioCheckMinUncompressedBytes: Long = 4096L
)

enum class ArchiveErrorCode {
    INVALID_ARCHIVE,
    PATH_TRAVERSAL,
    SYMLINK_FORBIDDEN,
    DUPLICATE_ENTRY,
    TOO_MANY_ENTRIES,
    ENTRY_TOO_LARGE,
    TOTAL_TOO_LARGE,
    COMPRESSION_RATIO_EXCEEDED
}

sealed interface ArchiveExtractResult {
    data class Success(val files: Map<String, ByteArray>) : ArchiveExtractResult
    data class DirectorySuccess(val extractedPaths: List<String>, val totalBytes: Long) : ArchiveExtractResult
    data class Failure(val code: ArchiveErrorCode, val message: String) : ArchiveExtractResult
}

/**
 * Hardened ZIP extractor for `.bmext` extension bundles, `.epub` books, and `.cbz` comic archives.
 *
 * Mitigates:
 * - Zip-slip path traversal (`..`, backslashes, leading slashes, Windows drive letters, null bytes)
 * - Unix symlink entries encoded in the ZIP Central Directory (`S_IFLNK = 0xA000`)
 * - Duplicate normalized entry names (case-insensitive collision check)
 * - Zip bombs via entry-count caps, streaming uncompressed byte caps, and compression-ratio checks
 */
object SafeArchiveExtractor {

    fun extractToMemory(
        zipBytes: ByteArray,
        limits: ArchiveLimits = ArchiveLimits()
    ): ArchiveExtractResult {
        if (hasCentralDirectorySymlink(zipBytes)) {
            return ArchiveExtractResult.Failure(
                ArchiveErrorCode.SYMLINK_FORBIDDEN,
                "Archive contains forbidden symbolic link entries"
            )
        }
        val compressedRatioBaseline = zipBytes.size.toLong().coerceAtLeast(1L)
        return try {
            val out = LinkedHashMap<String, ByteArray>()
            val seenLower = HashSet<String>()
            var totalBytes = 0L
            var entryCount = 0

            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val normalizedName = normalizeAndValidateEntryName(entry.name)
                        ?: return ArchiveExtractResult.Failure(
                            ArchiveErrorCode.PATH_TRAVERSAL,
                            "Unsafe archive entry path: ${entry.name}"
                        )
                    if (entry.isDirectory) {
                        zis.closeEntry()
                        continue
                    }
                    entryCount++
                    if (entryCount > limits.maxEntries) {
                        return ArchiveExtractResult.Failure(
                            ArchiveErrorCode.TOO_MANY_ENTRIES,
                            "Archive exceeds maximum entry count (${limits.maxEntries})"
                        )
                    }
                    val lower = normalizedName.lowercase(Locale.ROOT)
                    if (!seenLower.add(lower)) {
                        return ArchiveExtractResult.Failure(
                            ArchiveErrorCode.DUPLICATE_ENTRY,
                            "Duplicate normalized archive entry: $normalizedName"
                        )
                    }
                    val entryBytes = readBoundedEntry(zis, limits.maxEntryBytes)
                        ?: return ArchiveExtractResult.Failure(
                            ArchiveErrorCode.ENTRY_TOO_LARGE,
                            "Archive entry '$normalizedName' exceeded max size (${limits.maxEntryBytes})"
                        )
                    totalBytes += entryBytes.size
                    if (totalBytes > limits.maxTotalBytes) {
                        return ArchiveExtractResult.Failure(
                            ArchiveErrorCode.TOTAL_TOO_LARGE,
                            "Archive uncompressed size exceeded max total (${limits.maxTotalBytes})"
                        )
                    }
                    if (entryBytes.size >= limits.ratioCheckMinUncompressedBytes) {
                        val compSize = entry.compressedSize
                        val effectiveCompressed = if (compSize > 0L) compSize else compressedRatioBaseline
                        if (entryBytes.size.toDouble() / effectiveCompressed.toDouble() > limits.maxCompressionRatio) {
                            return ArchiveExtractResult.Failure(
                                ArchiveErrorCode.COMPRESSION_RATIO_EXCEEDED,
                                "Archive entry '$normalizedName' exceeded compression ratio limit (${limits.maxCompressionRatio}:1)"
                            )
                        }
                    }
                    out[normalizedName] = entryBytes
                    zis.closeEntry()
                }
            }
            ArchiveExtractResult.Success(out)
        } catch (e: Exception) {
            ArchiveExtractResult.Failure(
                ArchiveErrorCode.INVALID_ARCHIVE,
                e.message ?: "Failed to read ZIP archive"
            )
        }
    }

    fun extractToDirectory(
        zipBytes: ByteArray,
        destinationDir: File,
        limits: ArchiveLimits = ArchiveLimits()
    ): ArchiveExtractResult {
        val memResult = extractToMemory(zipBytes, limits)
        if (memResult !is ArchiveExtractResult.Success) return memResult

        val canonicalRoot = destinationDir.canonicalFile
        if (!canonicalRoot.exists() && !canonicalRoot.mkdirs()) {
            return ArchiveExtractResult.Failure(
                ArchiveErrorCode.INVALID_ARCHIVE,
                "Failed to create extraction directory"
            )
        }
        val rootPrefix = canonicalRoot.path + File.separator
        val extracted = ArrayList<String>(memResult.files.size)
        var total = 0L

        for ((relativePath, content) in memResult.files) {
            val target = File(canonicalRoot, relativePath).canonicalFile
            if (!target.path.startsWith(rootPrefix)) {
                return ArchiveExtractResult.Failure(
                    ArchiveErrorCode.PATH_TRAVERSAL,
                    "Resolved path escaped extraction root: $relativePath"
                )
            }
            target.parentFile?.mkdirs()
            target.writeBytes(content)
            extracted.add(relativePath)
            total += content.size
        }
        return ArchiveExtractResult.DirectorySuccess(extracted, total)
    }

    fun normalizeAndValidateEntryName(rawName: String): String? {
        if (rawName.isEmpty() || rawName.indexOf('\u0000') >= 0) return null
        if (rawName.contains('\\') || rawName.startsWith('/')) return null
        // Reject Windows drive prefixes like "C:" or "C:/foo"
        if (rawName.length >= 2 && rawName[0].isLetter() && rawName[1] == ':') return null
        val trimmed = rawName.trimEnd('/')
        if (trimmed.isEmpty()) return null
        val segments = trimmed.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null
        return segments.joinToString("/")
    }

    /**
     * Scans ZIP Central Directory File Headers (signature 0x02014B50) for Unix symlink
     * mode bits (S_IFMT == S_IFLNK, i.e. 0xA000) stored in external file attributes.
     */
    internal fun hasCentralDirectorySymlink(zipBytes: ByteArray): Boolean {
        val len = zipBytes.size
        if (len < 22) return false
        // Locate End of Central Directory (0x06054B50) scanning backwards (max comment = 65535).
        val minEocdPos = (len - 22 - 65535).coerceAtLeast(0)
        var eocdPos = -1
        for (i in (len - 22) downTo minEocdPos) {
            if (readUInt32LE(zipBytes, i) == 0x06054B50L) {
                eocdPos = i
                break
            }
        }
        if (eocdPos < 0 || eocdPos + 20 > len) return false

        val totalEntries = readUInt16LE(zipBytes, eocdPos + 10)
        var offset = readUInt32LE(zipBytes, eocdPos + 16).toInt()
        if (offset < 0 || offset >= len) return false

        var parsed = 0
        while (parsed < totalEntries && offset + 46 <= len) {
            val sig = readUInt32LE(zipBytes, offset)
            if (sig != 0x02014B50L) return false
            val versionMadeBy = readUInt16LE(zipBytes, offset + 4)
            val osMadeBy = (versionMadeBy ushr 8) and 0xFF
            val extAttrs = readUInt32LE(zipBytes, offset + 38)
            val unixMode = ((extAttrs ushr 16) and 0xFFFFL).toInt()
            // OS 3 = Unix, OS 19 = macOS/Darwin; check S_IFLNK (0xA000) when Unix type bits exist.
            if ((osMadeBy == 3 || osMadeBy == 19) && (unixMode and 0xF000) == 0xA000) {
                return true
            }
            val nameLen = readUInt16LE(zipBytes, offset + 28)
            val extraLen = readUInt16LE(zipBytes, offset + 30)
            val commentLen = readUInt16LE(zipBytes, offset + 32)
            offset += 46 + nameLen + extraLen + commentLen
            parsed++
        }
        return false
    }

    private fun readBoundedEntry(input: InputStream, maxBytes: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val read = input.read(buf)
            if (read == -1) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun readUInt16LE(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun readUInt32LE(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xFFL) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFFL) shl 24)
}
