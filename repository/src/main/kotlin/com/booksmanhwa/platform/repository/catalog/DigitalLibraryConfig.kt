package com.booksmanhwa.platform.repository.catalog

import com.booksmanhwa.platform.core.model.PurchaseLink
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object DigitalLibraryConfig {
    const val REPOSITORY_ID = "org.booksmanhwa.open-knowledge"
    const val DISPLAY_NAME = "Open Knowledge Library"
    const val CATALOG_URL = "https://3bclam.github.io/books-manhwa-platform/library/v1/catalog.json"
    const val CATEGORIES_URL = "https://3bclam.github.io/books-manhwa-platform/library/v1/categories.json"
    const val AUTHORS_URL = "https://3bclam.github.io/books-manhwa-platform/library/v1/authors.json"
    const val USER_AGENT = "BooksManhwaPlatform/0.3 (+https://github.com/3bclam/books-manhwa-platform)"

    val ALLOWED_CATALOG_HOSTS = setOf(
        "3bclam.github.io",
        "openlibrary.org",
        "covers.openlibrary.org",
        "archive.org",
        "*.archive.org",
        "ar.wikisource.org",
        "ws-export.wmcloud.org",
        "gutendex.com",
        "www.gutenberg.org",
        "gutenberg.org",
        "*.gutenberg.org",
        "standardebooks.org",
        "www.googleapis.com",
        "api.mymemory.translated.net"
    )

    val DOWNLOAD_ALLOWED_DOMAINS = setOf(
        "archive.org",
        "*.archive.org",
        "gutenberg.org",
        "www.gutenberg.org",
        "*.gutenberg.org",
        "ws-export.wmcloud.org",
        "gutendex.com"
    )

    fun isAllowedHost(host: String): Boolean {
        val h = host.lowercase()
        return ALLOWED_CATALOG_HOSTS.any { pattern ->
            if (pattern.startsWith("*.")) {
                val suffix = pattern.removePrefix("*.")
                h == suffix || h.endsWith(".$suffix")
            } else {
                h == pattern
            }
        }
    }

    fun buildLegalLinks(
        title: String,
        author: String?,
        isbn: String?,
        openLibraryKey: String? = null,
        previewUrl: String? = null,
        lendingUrl: String? = null
    ): List<PurchaseLink> {
        val links = mutableListOf<PurchaseLink>()
        if (!previewUrl.isNullOrBlank()) {
            links.add(PurchaseLink("Google Books Preview", previewUrl, kind = "preview"))
        }
        if (!lendingUrl.isNullOrBlank()) {
            links.add(PurchaseLink("Open Library Lending", lendingUrl, kind = "lending"))
        }
        val queryRaw = listOfNotNull(title.takeIf { it.isNotBlank() }, author?.takeIf { it.isNotBlank() }).joinToString(" ")
        val encQuery = URLEncoder.encode(queryRaw, StandardCharsets.UTF_8.name())
        val cleanIsbn = isbn?.filter { it.isDigit() || it == 'X' || it == 'x' }?.takeIf { it.length == 10 || it.length == 13 }

        if (!openLibraryKey.isNullOrBlank()) {
            val path = if (openLibraryKey.startsWith("/")) openLibraryKey else "/$openLibraryKey"
            links.add(PurchaseLink("Open Library Page", "https://openlibrary.org$path", kind = "library"))
        }
        if (cleanIsbn != null) {
            links.add(PurchaseLink("WorldCat (Find in Library)", "https://search.worldcat.org/isbn/$cleanIsbn", kind = "library"))
            links.add(PurchaseLink("Bookshop.org", "https://bookshop.org/book/$cleanIsbn", kind = "buy"))
            links.add(PurchaseLink("Amazon", "https://www.amazon.com/s?k=$cleanIsbn", kind = "buy"))
        } else if (encQuery.isNotBlank()) {
            links.add(PurchaseLink("WorldCat (Find in Library)", "https://search.worldcat.org/search?q=$encQuery", kind = "library"))
            links.add(PurchaseLink("Bookshop.org", "https://bookshop.org/search?keywords=$encQuery", kind = "buy"))
        }
        links.add(PurchaseLink("Google Books", "https://books.google.com/books?q=${cleanIsbn ?: encQuery}", kind = "preview"))
        return links.distinctBy { it.url }
    }
}
