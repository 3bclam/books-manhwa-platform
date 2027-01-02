# Open Knowledge Library — Architecture, Provider Research & Reader Tools

## 1. Architecture Overview
The **Open Knowledge Library** is a centralized digital book index and multi-provider client built directly into `:core:model` and `:repository` (`com.booksmanhwa.platform.repository.catalog`), operating **independently** of third-party extension repositories while coexisting inside the app's tabbed **Discover** screen (`Open Library` | `Extensions`).

- **Static Curated Index (Free GitHub Pages Hosting):**
  `https://3bclam.github.io/books-manhwa-platform/library/v1/catalog.json`
- **Live Multi-Provider Client:** `DigitalLibraryService` queries the static index plus real HTTPS APIs through `BoundedRedirectExecutor` (`IanaIpAddressPolicy`, `CookieJar.NO_COOKIES`, bounded response bytes, TTL cache, pagination, and ISBN/normalized-title deduplication).
- **Explicit Legal Availability Model (`BookAvailability`):**
  - `FULL_READABLE` — legally distributable EPUB/PDF/online text with declared open license.
  - `PREVIEW_ONLY` — external preview / verified web download link only; **no unauthorized direct file download**.
  - `LEGAL_LENDING` — Controlled Digital Lending (e.g., Open Library `borrowable`/`printdisabled` listings).
  - `PURCHASE_REQUIRED` — commercial book metadata only (e.g., *Atomic Habits*) with legal buy/library links (**never shows a misleading Read button**).
  - `USER_IMPORTED` — user-owned EPUB/PDF/CBZ imported from device storage.
- **Schema & Legal Gate:** `CatalogSchemaValidator` rejects any `FULL_READABLE` book lacking an open/public-domain license, rejects any `downloadUrl` on `PREVIEW_ONLY`, `LEGAL_LENDING`, or `PURCHASE_REQUIRED` records, and enforces HTTPS-only URLs and 64-hex SHA-256 format.

## 2. Investigated & Verified Book Providers (Probed Live on 2027-01-02)

| Provider | API / Feed | Status | Licensing & Rights | Formats | Languages | Rate Limits / Restrictions |
|---|---|---|---|---|---|---|
| **Curated Static Index** | `3bclam.github.io/.../library/v1/catalog.json` | **Live (`200 OK`)** | Public-domain full books + metadata-only commercial entries | EPUB, Online RTL | EN, AR | Free GitHub Pages static CDN |
| **Open Library** | `/search.json`, `/subjects/*.json`, `/works/*.json` | **Live (`200 OK`)** | Metadata open; lending via Controlled Digital Lending (`borrowable`/`printdisabled`) | Metadata, CDL links, covers | Multi (`en`, `ar`, etc.) | Non-profit; descriptive `User-Agent`, cache responses, avoid bulk scraping |
| **Project Gutenberg** | Direct EPUB3 (`gutenberg.org/ebooks/{id}.epub3.images`) & Gutendex | **Live (`200 OK`)** | US Public Domain (check local jurisdiction) | EPUB3, HTML, TXT | Mostly EN | Gutendex occasionally slow/flaky; paired with Archive.org mirror |
| **Internet Archive** | `/advancedsearch.php`, `/metadata/{id}`, `/download/{id}/...` | **Live (`200 OK`)** | Strictly filtered to `collection:gutenberg` or `licenseurl:*publicdomain* -collection:inlibrary -collection:printdisabled` | EPUB, PDF, TXT | EN, AR, Multi | Respect CDL; never bypass borrowing or print-disabled gates |
| **Arabic Wikisource** | `ar.wikisource.org/w/api.php` + `ws-export.wmcloud.org` | **Live (`200 OK`)** | Public Domain / CC-BY-SA 4.0 (attribution required) | Online RTL Text, EPUB | AR | Descriptive `User-Agent` required; `%7C` URL-encoded pipe |
| **Standard Ebooks** | `/feeds/atom/new-releases` | **Metadata only (`200 OK`)** | CC0 1.0 formatting / US Public Domain text | Atom metadata + official web link | EN | OPDS returns `401` (patron login); direct EPUB URLs redirect to `/human-verifications/new` — **never bypassed** |
| **Google Books API** | `/books/v1/volumes` | **Rate-limited (`429`)** without API key | Metadata & legal preview/buy links only | Metadata, preview links | Multi | Shared IP quota exhausted without key; handled gracefully as `RATE_LIMITED` |
| **DOAB / OAPEN REST** | `/rest/search` | **Blocked (`403 Forbidden`)** | Open-access academic books | N/A | Multi | Returned `403` even with descriptive `User-Agent`; excluded honestly |

## 3. Advanced Reader Tools (`Quotes` · `Translate` · `Note`)
- **EPUB & Online Text (`EpubOrTextReaderScreen`):**
  - Uses native Android `TextView` (`setTextIsSelectable(true)`) with **`ActionMode.Callback2` (`TYPE_FLOATING`)** adding **`Quotes`**, **`Translate`**, and **`Note`** directly to the contextual selection bar without clobbering the clipboard.
  - Supports **Arabic RTL & English LTR**, exact character offsets (`ReaderTextAnchor`), **saved in-text highlight spans** (amber for quotes, teal for notes), and **anchor scroll jump** from **My Highlights**.
- **PDF (`PdfReaderScreen`):**
  - **Honest limitation:** Android's built-in `PdfRenderer` on API < 35 renders raster `Bitmap`s with **no selectable text layer**. Instead of simulating selection, `PdfReaderScreen` provides an honest **Page Quotes & Notes** toolbar sheet anchored to `currentPage`.
- **Translation (`AndroidTranslationManager`):**
  - **On-device offline translation:** Google ML Kit Translate (`com.google.mlkit:translate:17.0.3`, free, downloadable AR ↔ EN ~30 MB models, no API key).
  - **Consent-gated online fallback:** `MyMemoryOnlineTranslator` (`api.mymemory.translated.net`) — **never invoked without explicit user consent**.
  - **Known 16 KB alignment note:** ML Kit `17.0.3` bundles `libtranslate_jni.so`; verify Play Console 16 KB ELF page-size compliance before Android 15+ store releases.
- **Persistence (Room v2 → v3):**
  - Non-destructive `MIGRATION_2_3` adds `quotes` (unique index on `(itemId, normalizedHash)` to prevent duplicates) and `reader_notes` without cascading deletes, so highlights survive book deletion/replacement.
  - **My Highlights** screen offers separate **Quotes** and **Notes** tabs, search, book filters, date sorting, **Open in book**, edit/copy/share/delete, and **Markdown / JSON Export & Backup**.
