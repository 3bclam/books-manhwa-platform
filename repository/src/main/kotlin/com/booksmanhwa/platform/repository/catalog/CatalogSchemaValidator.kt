package com.booksmanhwa.platform.repository.catalog

import com.booksmanhwa.platform.core.common.ArabicNormalizer
import com.booksmanhwa.platform.core.model.BookAvailability
import com.booksmanhwa.platform.core.model.CatalogBook
import com.booksmanhwa.platform.core.model.OpenKnowledgeCatalogManifest
import java.util.Locale

data class CatalogValidationResult(
    val isValid: Boolean,
    val errors: List<String>
)

/**
 * Enforces legal availability classification, HTTPS-only URLs, SHA-256 format validity,
 * and prevents unauthorized download URLs from appearing on commercial/preview/lending records.
 */
object CatalogSchemaValidator {
    private val sha256Regex = Regex("^[a-fA-F0-9]{64}$")
    private val openLicenseKeywords = listOf(
        "public domain",
        "publicdomain",
        "cc0",
        "cc-by",
        "cc by",
        "open access",
        "open-access",
        "gutenberg",
        "wikisource"
    )

    fun validateManifest(manifest: OpenKnowledgeCatalogManifest): CatalogValidationResult {
        val errors = mutableListOf<String>()
        if (manifest.schemaVersion != 1) {
            errors.add("Unsupported catalog schemaVersion: ${manifest.schemaVersion}")
        }
        if (manifest.repositoryId.isBlank()) errors.add("repositoryId must not be blank")
        if (manifest.name.isBlank()) errors.add("name must not be blank")

        val seenIds = HashSet<String>()
        manifest.books.forEachIndexed { idx, book ->
            if (!seenIds.add(book.bookId)) {
                errors.add("books[$idx]: duplicate bookId '${book.bookId}'")
            }
            errors.addAll(validateBook(book).map { "books[$idx] (${book.bookId}): $it" })
        }
        return CatalogValidationResult(isValid = errors.isEmpty(), errors = errors)
    }

    fun validateBook(book: CatalogBook): List<String> {
        val errors = mutableListOf<String>()
        if (book.bookId.isBlank()) errors.add("bookId must not be blank")
        if (book.title.isBlank()) errors.add("title must not be blank")
        if (!book.sourceUrl.startsWith("https://", ignoreCase = true)) {
            errors.add("sourceUrl must use HTTPS")
        }
        if (book.coverUrl != null && !book.coverUrl.startsWith("https://", ignoreCase = true)) {
            errors.add("coverUrl must use HTTPS")
        }
        if (book.downloadUrl != null && !book.downloadUrl.startsWith("https://", ignoreCase = true)) {
            errors.add("downloadUrl must use HTTPS")
        }
        if (book.previewUrl != null && !book.previewUrl.startsWith("https://", ignoreCase = true)) {
            errors.add("previewUrl must use HTTPS")
        }
        if (book.lendingUrl != null && !book.lendingUrl.startsWith("https://", ignoreCase = true)) {
            errors.add("lendingUrl must use HTTPS")
        }
        if (book.sha256 != null && !sha256Regex.matches(book.sha256)) {
            errors.add("sha256 must be 64 hex characters")
        }
        when (book.availability) {
            BookAvailability.FULL_READABLE -> {
                if (book.downloadUrl.isNullOrBlank() && book.editions.none { !it.downloadUrl.isNullOrBlank() || !it.readableUrl.isNullOrBlank() }) {
                    errors.add("FULL_READABLE book must include an authorized downloadUrl or readable edition")
                }
                val lowerLic = book.license.lowercase(Locale.ROOT)
                if (openLicenseKeywords.none { lowerLic.contains(it) }) {
                    errors.add("FULL_READABLE book must declare an open/public-domain license (found: '${book.license}')")
                }
            }
            BookAvailability.PREVIEW_ONLY,
            BookAvailability.LEGAL_LENDING,
            BookAvailability.PURCHASE_REQUIRED -> {
                if (!book.downloadUrl.isNullOrBlank()) {
                    errors.add("${book.availability} book must NOT expose a direct downloadUrl")
                }
                if (book.editions.any { !it.downloadUrl.isNullOrBlank() }) {
                    errors.add("${book.availability} book editions must NOT expose a direct downloadUrl")
                }
            }
            BookAvailability.USER_IMPORTED -> Unit
        }
        return errors
    }

    fun deduplicate(books: List<CatalogBook>): List<CatalogBook> {
        val byKey = LinkedHashMap<String, CatalogBook>()
        for (book in books) {
            val cleanIsbn = book.isbn?.filter { it.isDigit() || it == 'X' || it == 'x' }
                ?.takeIf { it.length == 10 || it.length == 13 }
            val normTitle = ArabicNormalizer.normalize(book.title)
            val normAuthor = ArabicNormalizer.normalize(book.authors.firstOrNull().orEmpty())
            val key = if (cleanIsbn != null && cleanIsbn.length == 13) {
                "isbn:$cleanIsbn"
            } else {
                "ta:$normTitle|$normAuthor"
            }
            val existing = byKey[key]
            if (existing == null) {
                byKey[key] = book
            } else {
                byKey[key] = mergeBooks(existing, book)
            }
        }
        return byKey.values.toList()
    }

    private fun mergeBooks(primary: CatalogBook, secondary: CatalogBook): CatalogBook {
        val preferSecondary = availabilityRank(secondary.availability) > availabilityRank(primary.availability)
        val main = if (preferSecondary) secondary else primary
        val other = if (preferSecondary) primary else secondary
        return main.copy(
            description = main.description ?: other.description,
            coverUrl = main.coverUrl ?: other.coverUrl,
            isbn = main.isbn ?: other.isbn,
            publisher = main.publisher ?: other.publisher,
            publicationDate = main.publicationDate ?: other.publicationDate,
            categories = (main.categories + other.categories).distinct(),
            genres = (main.genres + other.genres).distinct().take(10),
            availableLanguages = (main.availableLanguages + other.availableLanguages + main.languageTag + other.languageTag).distinct(),
            previewUrl = main.previewUrl ?: other.previewUrl,
            lendingUrl = main.lendingUrl ?: other.lendingUrl,
            purchaseLinks = (main.purchaseLinks + other.purchaseLinks).distinctBy { it.url },
            editions = (main.editions + other.editions).distinctBy { it.editionId }
        )
    }

    private fun availabilityRank(availability: BookAvailability): Int = when (availability) {
        BookAvailability.USER_IMPORTED -> 5
        BookAvailability.FULL_READABLE -> 4
        BookAvailability.LEGAL_LENDING -> 3
        BookAvailability.PREVIEW_ONLY -> 2
        BookAvailability.PURCHASE_REQUIRED -> 1
    }
}
