# Database & Local Storage Schema — Books & Manhwa Platform

## 1. Purpose

This document specifies the Room SQLite relational schema, SQLite FTS4 full-text search index, DataStore preference schemas, Tink-encrypted credential storage, and schema migration rules inside the `:database` module.

---

## 2. Architecture

### 2.1 Persistence Split

1. **Structured Relational Data (`Room`):** Repositories, installed extensions, works, chapters, reading progress, bookmarks, custom collections, download tasks, and offline FTS4 search.
2. **Typed User Settings (`Preferences DataStore`):** Theme mode, app locale, default reader presets, download network rules, and extension auto-update policy.
3. **Sensitive Extension Auth State (`DataStore + Tink AEAD`):** Optional per-extension session cookies or user-provided source tokens encrypted with Android Keystore-backed Tink keys.
4. **Large Binary Assets (App-Private File Store):** Downloaded EPUBs, PDFs, comic chapter pages, cover thumbnails, and `.bmext` bundles stored under `context.filesDir` / `context.noBackupFilesDir`, referenced by URI/relative path in Room (`localAssetUri`) rather than stored as SQLite BLOBs.

### 2.2 Entity-Relationship Diagram

```mermaid
erDiagram
    REPOSITORIES ||--o{ EXTENSIONS : hosts
    EXTENSIONS ||--o{ WORKS : provides
    WORKS ||--o{ CHAPTERS : contains
    WORKS ||--o{ READING_PROGRESS : tracks
    CHAPTERS ||--o{ READING_PROGRESS : targets
    WORKS ||--o{ BOOKMARKS : has
    CHAPTERS ||--o{ BOOKMARKS : anchors
    WORKS ||--o{ WORK_COLLECTIONS : belongs_to
    COLLECTIONS ||--o{ WORK_COLLECTIONS : groups
    CHAPTERS ||--o{ DOWNLOAD_TASKS : queues

    REPOSITORIES {
        string repoId PK
        string name
        string baseUrl
        string signingPublicKeyBase64
        string trustTier
        boolean isEnabled
        string healthStatus
        long lastCheckedAtEpochMs
    }
    EXTENSIONS {
        string extensionId PK
        string repoId FK
        string versionName
        int versionCode
        int apiVersion
        string runtimeType
        string sha256
        string permissionsJson
        boolean isEnabled
        boolean autoUpdate
        int consecutiveFailures
    }
    WORKS {
        string workId PK
        string extensionId FK
        string externalId
        string title
        string normalizedTitle
        string contentKind
        string defaultReadingDirection
        boolean isInLibrary
        boolean isFavorite
        long updatedAtEpochMs
    }
    CHAPTERS {
        string chapterId PK
        string workId FK
        string externalId
        float chapterNumber
        string title
        string downloadState
        string localAssetPath
        long sizeBytes
    }
```

---

## 3. Interfaces

### 3.1 Implemented Room Tables (Schema Version 1 — `ADR-013`)

Exported schema committed at: `database/schemas/com.booksmanhwa.platform.database.BooksManhwaDatabase/1.json` (`identityHash = 75ad2212241b66466e9de352c68a2fe2`).

| Table | Entity Class | Primary Key | Foreign Keys / Cascade | Key Columns & Constraints |
| :--- | :--- | :--- | :--- | :--- |
| `repositories` | `RepositoryEntity` | `repoId` | — | `manifestUrl` (`UNIQUE`), `tier`, `signingKeyId`, `signingPublicKeyBase64`, `isEnabled`, `health`, `lastError`, `lastCheckedAtEpochMs`, `addedAtEpochMs` |
| `extensions` | `ExtensionEntity` | `extensionId` | `repoId -> repositories(repoId)` (`RESTRICT`) | `name`, `description`, `author`, `versionName`, `versionCode`, `apiVersion`, `runtimeType`, `supportedTypesJson`, `supportedLanguagesJson`, `requiredPermissionsJson`, `sha256`, `localBundlePath`, `isEnabled`, `autoUpdate`, `consecutiveFailures` |
| `books` | `BookEntity` | `id` | `extensionId -> extensions(extensionId)` (`SET_NULL`) | `(sourceId, externalId)` (`UNIQUE`), `title`, `normalizedTitle`, `author`, `description`, `coverUrl`, `localCoverPath`, `languageTag`, `genresJson`, `publisher`, `publicationDate`, `isbn`, `availableFormatsJson`, `isInLibrary`, `isFavorite`, `readingStatus` |
| `series` | `SeriesEntity` | `id` | `extensionId -> extensions(extensionId)` (`SET_NULL`) | `(contentType, sourceId, externalId)` (`UNIQUE`), `title`, `alternativeTitlesJson`, `normalizedTitle`, `author`, `artist`, `genresJson`, `status`, `languageTag`, `defaultReadingDirection`, `isInLibrary`, `isFavorite`, `readingStatus` |
| `chapters` | `ChapterEntity` | `id` | Polymorphic `(contentType, parentItemId)` | `(contentType, parentItemId, externalId)` (`UNIQUE`), `title`, `chapterNumber`, `volumeNumber`, `translatorGroup`, `languageTag`, `publishedAtEpochMs`, `pageCount`, `sourceUrl`, `downloadPermitted`, `isRead` |
| `reading_progress` | `ReadingProgressEntity` | `progressId` | Polymorphic `(contentType, itemId)` | `(contentType, itemId, chapterKey)` (`UNIQUE`), `chapterId`, `locatorJson`, `percentComplete`, `isCompleted`, `updatedAtEpochMs` |
| `bookmarks` | `BookmarkEntity` | `bookmarkId` | Polymorphic `(contentType, itemId)` | `chapterId`, `title`, `note`, `locatorJson`, `createdAtEpochMs` |
| `downloads` | `DownloadEntity` | `downloadId` | Polymorphic `(contentType, itemId)` | `(contentType, itemId, chapterKey)` (`UNIQUE`), `status`, `bytesDownloaded`, `totalBytes`, `progressPercent`, `localRelativePath`, `errorMessage`, `retryCount`, `workManagerId` |
| `collections` | `CollectionEntity` | `collectionId` | — | `name` (`UNIQUE`), `sortOrder`, `createdAtEpochMs` |
| `collection_items` | `CollectionItemCrossRef` | `(collectionId, contentType, itemId)` | `collectionId -> collections(collectionId)` (`CASCADE`) | `addedAtEpochMs` |
| `search_history` | `SearchHistoryEntity` | `id` (`autoGenerate`) | — | `normalizedQuery` (`UNIQUE`), `query`, `categoryFilter`, `searchedAtEpochMs` |

> **Deferred to Phase 3+:** SQLite FTS4 virtual tables (`books_fts` / `series_fts`) and Tink-encrypted session credential DataStore will be added via explicit Room Migration `1 -> 2` alongside catalog/extension auth implementation.

### 3.2 DataStore Preferences Keys

- `app_theme_mode`: `SYSTEM` | `LIGHT` | `DARK` | `AMOLED_DARK`
- `app_locale`: `SYSTEM` | `en` | `ar`
- `reader_epub_prefs_json`: font family, font size, line height, margins, theme (`LIGHT`, `SEPIA`, `DARK`, `AMOLED`), scroll mode
- `reader_pdf_prefs_json`: continuous vs paginated, night color inversion, fit mode
- `reader_comics_prefs_json`: default mode (`WEBTOON`, `MANGA_RTL`, `COMIC_LTR`), preload count (`3..6`), tap zones, keep-screen-on
- `download_wifi_only`: `Boolean` (default `true`)
- `extension_auto_update`: `Boolean` (default `true`)
- `extension_isolated_process`: `Boolean` (default `true` for external repos)

---

## 4. Data Flow

1. **Local Search Flow:** Search query -> `ArabicNormalizer.normalize()` (strips Arabic diacritics `\u064B-\u065F`, normalizes `أ/إ/آ -> ا`, `ى -> ي`, `ة -> ه`) -> Room `MATCH` query against `works_fts` -> returns ranked `List<WorkEntity>` in <20 ms.
2. **Reading Progress Write Flow:** Reader emits throttled `UnifiedLocator` (every page turn, 3 s debounce during continuous scroll, and `onPause`/`onDispose`) -> `ReadingProgressDao.upsert()` atomically updates `reading_progress` and `works.updatedAt`.
3. **Offline Asset Integrity Flow:** `:downloads` writes completed asset under `filesDir/offline/<workId>/<chapterId>/`, computes SHA-256, then atomically updates `chapters.downloadState = COMPLETED` + `localAssetPath` + `assetSha256` inside a single Room transaction.

---

## 5. Dependencies

- **Room:** Evaluates `2.8.5` (mature AndroidX SQLite) vs `3.0.3` (KMP-first `androidx.room3` — see `ADR-008`). Configured with `room.schemaLocation` exporting JSON schema files into `database/schemas/`.
- **DataStore + Tink:** `androidx.datastore:datastore-preferences:1.3.0` + Google Tink Android (`com.google.crypto.tink:tink-android`) for encrypted cookie/token preferences.
- **Kotlinx Serialization:** `1.8.0+` for JSON-serialized locators, permission arrays, and tags.

---

## 6. Security Considerations

- **Parameterized Queries Only:** All DAOs use Room compile-time verified `@Query` bindings; raw SQL string concatenation is forbidden, preventing SQL injection from extension-supplied IDs or search queries.
- **FTS Query Sanitization:** User input passed to `works_fts MATCH` is escaped/tokenized to strip FTS operators (`*`, `NEAR`, `OR`, `-`, `:`) before query binding.
- **No Unencrypted Secrets in SQLite:** Source authentication cookies or tokens are stored exclusively in Tink-encrypted DataStore, never in plain Room tables.
- **Orphan & Corruption Protection:** Deleting a downloaded chapter triggers file cleanup in a background worker; deleting an extension uses `ON DELETE SET NULL` on `works` so the user's library history, bookmarks, and offline local downloads remain intact.

---

## 7. Known Limitations

- **Room 2.8.5 vs Room 3.0.3 Decision Pending (`ADR-008`):** Room 3 changes package names to `androidx.room3` and alters SQLite driver APIs; final selection requires owner review in Phase 1.
- **SQLite FTS4 Tokenization:** Standard SQLite `unicode61` handles basic Unicode, so Arabic diacritic-insensitive matching requires storing `normalizedTitle` explicitly alongside raw `title` in `works_fts`.
- **Single-Device Sync Metadata:** `sync_tombstones` prepares for backup/restore and future sync, but multi-device conflict merging is deferred (`ADR-012`).

---

## 8. Testing Requirements

1. **Schema Export & Migration Tests:** Every Room schema bump must commit `database/schemas/<version>.json` and pass `MigrationTestHelper` tests validating zero data loss.
2. **FTS Arabic & English Tests:** Verify queries with and without Arabic tashkeel (`الكتب` vs `اَلْكُتُب`), alef variants, and FTS special characters (`"test:1*"`) never crash and return expected hits.
3. **Cascade & Deletion Tests:** Verify uninstalling an extension preserves user library bookmarks and downloaded offline chapters while removing active extension metadata.
4. **Encrypted DataStore Tests:** Verify Tink-encrypted preferences round-trip properly and fail closed on corrupted ciphertext.
