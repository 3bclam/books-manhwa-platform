# Project Architecture — Books & Manhwa Platform

## 1. Purpose

This document defines the modular Clean Architecture, Gradle module boundaries, dependency rules, dependency injection strategy, navigation architecture, reader abstraction layer, and bidirectional UI/reader layout separation for **Books & Manhwa Platform**.

---

## 2. Architecture

### 2.1 Layered Clean Architecture (Per Feature/Domain)

Every module adheres to strict unidirectional dependency rules:

- **Presentation Layer (Jetpack Compose + State Holders / ViewModels):** Renders immutable UI state (`StateFlow<UiState>`), forwards `UiEvent` intents, holds zero direct SQL/HTTP/file logic.
- **Domain Layer (Pure Kotlin Use Cases + Repository Interfaces + Domain Models):** Framework-agnostic business logic, validation, sorting/ranking, compatibility rules, and port interfaces (`WorkRepository`, `ExtensionEngine`, `ReaderProgressStore`).
- **Data Layer (`:database`, `:repository`, `:extensions`, `:downloads`, `:sync`):** Implements domain ports using Room, DataStore, OkHttp, QuickJS sandbox, Readium, and WorkManager.

### 2.2 Module Topology & Dependency Graph

```mermaid
flowchart TD
    APP[":app (Shell, DI Root, Nav3 Host)"]

    APP --> CATALOG[":catalog"]
    APP --> BOOKS[":books"]
    APP --> MANHWA[":manhwa"]
    APP --> REPO[":repository"]
    APP --> EXT[":extensions"]
    APP --> DL[":downloads"]
    APP --> SYNC[":sync"]
    APP --> REPUB[":reader-epub"]
    APP --> RPDF[":reader-pdf"]
    APP --> RCOMICS[":reader-comics"]

    CATALOG --> CORE[":core/*"]
    CATALOG --> DB[":database"]
    CATALOG --> EXT

    BOOKS --> CORE
    BOOKS --> DB
    BOOKS --> EXT

    MANHWA --> CORE
    MANHWA --> DB
    MANHWA --> EXT

    REPUB --> CORE
    REPUB --> DB
    RPDF --> CORE
    RPDF --> DB
    RCOMICS --> CORE
    RCOMICS --> DB

    REPO --> CORE
    REPO --> DB
    EXT --> CORE
    EXT --> DB
    EXT --> REPO

    DL --> CORE
    DL --> DB
    DL --> EXT

    SYNC --> CORE
    SYNC --> DB
    DB --> CORE
```

### 2.3 Justified Structural Refinements for Phase 1+

While preserving the top-level repository layout, Phase 1 Gradle configuration will refine two parent containers for build speed and strict encapsulation:

1. **`core/` Sub-modules:**
   - `core/model`: Pure Kotlin domain entities (`Work`, `Chapter`, `ContentKind`, `ReadingDirection`, `Locator`, `ExtensionDescriptor`).
   - `core/common`: Coroutine dispatchers, `AppResult<T, E>` error wrappers, Arabic/English text normalizers, date/hash utilities.
   - `core/network`: Configured `OkHttpClient` factory, TLS/certificate pinning hooks, SSRF IP/DNS guard.
   - `core/security`: Ed25519 signature verifier, SHA-256 streaming digest, Zip-Slip archive guard.
   - `core/designsystem`: Material 3 Light/Dark/AMOLED tokens, Arabic + Latin typography scales, shared Compose components, RTL-aware icons/scaffolds.
2. **`extensions/` Split:**
   - `extensions/api`: Pure Kotlin contract interfaces and serializable DTOs (`ExtensionApi`, `HostCapabilityBroker`, `ExtensionManifest`). Zero Android runtime dependencies.
   - `extensions/runtime`: QuickJS sandbox host, declarative JSON pipeline engine, timeout/memory guard, capability broker implementation.
3. **`build-logic/` (Phase 1 Addition):** Gradle convention plugins (`android.application`, `android.library`, `android.compose`, `kotlin.jvm`) to avoid duplicating SDK versions, desugaring, and Compose compiler config across 14+ modules.

### 2.4 Forbidden Module Edges

- Feature modules (`:catalog`, `:books`, `:manhwa`) MUST NOT depend on each other; cross-feature navigation routes flow only through `:app` using `:core:model` identifiers.
- Reader modules (`:reader-epub`, `:reader-pdf`, `:reader-comics`) MUST NOT depend on `:extensions` or `:repository` (readers consume normalized local URIs, pre-resolved chapter payloads, or `ReaderAssetSource` descriptors).
- `:core:model` MUST remain pure Kotlin/JVM with zero `android.*` imports.

---

## 3. Interfaces

### 3.1 Unified Reader Contract (`:core:model`)

All readers persist progress and bookmarks through a unified format-tagged locator payload:

```kotlin
enum class ContentKind { BOOK_TEXT, BOOK_EPUB, BOOK_PDF, MANGA, MANHWA }

enum class ReadingDirection { LTR, RTL, VERTICAL_STRIP }

sealed interface ReaderSource {
    data class LocalFile(val uriString: String, val mimeType: String) : ReaderSource
    data class OnlineText(val workId: String, val chapterId: String) : ReaderSource
    data class ComicPages(val workId: String, val chapterId: String, val pages: List<ComicPageSource>) : ReaderSource
}

@Serializable
data class UnifiedLocator(
    val format: ContentKind,
    val chapterId: String?,
    val positionJson: String, // Readium Locator JSON, PDF page/scroll, or comic page/offset
    val progressionPercent: Float
)
```

### 3.2 Extension Execution Port (`:extensions:api`)

- `ExtensionCatalogPort`: `search()`, `browseFeed()`, `getWorkDetails()`, `getChapters()`, `resolveChapterContent()`.
- `ExtensionRuntimePort`: `installBundle()`, `verifySignature()`, `enable()`, `disable()`, `checkCompatibility()`, `executeSandboxCall()`.

### 3.3 Navigation 3 Contract (`:app`, Proposed `ADR-010`)

Type-safe `@Serializable` routes owned by `:app`:
- `LibraryRoute`, `DiscoverRoute`, `SearchRoute(initialQuery: String?)`, `WorkDetailRoute(workId: String)`
- `ReaderRoute(workId: String, chapterId: String?, format: ContentKind)` — `:app` dispatches to `:reader-epub`, `:reader-pdf`, `:reader-comics`, or `:books` text reader.
- `DownloadsRoute`, `RepositoriesRoute`, `ExtensionsRoute`, `SettingsRoute`.

### 3.4 Dependency Injection (`ADR-009`)

Two production-grade candidates are documented for owner approval before Phase 1:
- **Option A — Hilt (`2.61`):** Compile-time graph validation, tight WorkManager (`@HiltWorker`) and Android Jetpack integration, AGP 9 compatible.
- **Option B — Koin (`4.2.2`):** Lighter build times (no annotation processor / minimal compiler plugin overhead), KMP-aligned if `:core:model` / `:extensions:api` later target non-Android JVM tooling.

---

## 4. Data Flow

### 4.1 Unified Search Flow

```text
User Query (EN/AR)
   │
   ├─► Local Library FTS4 (:database) ──► Instant offline results
   │
   └─► Enabled Extensions (:catalog -> :extensions:runtime)
          │  (concurrent bounded fan-out, per-extension timeout = 15s)
          ├─► Extension A (QuickJS Sandbox -> Host HTTP Broker -> Source A)
          └─► Extension B (Declarative Pipeline -> Host HTTP Broker -> Source B)
                 │
                 ▼
       Deduplicated / Grouped Result Stream (Flow<SearchSection>)
```

### 4.2 Independent UI Direction vs. Reader Direction

1. **App Chrome Layout Direction:** Driven solely by active locale (`ar` -> `LayoutDirection.Rtl`, `en` -> `LayoutDirection.Ltr`) via Compose `LocalLayoutDirection`.
2. **Reader Canvas Layout Direction:** Explicitly decoupled from UI chrome using `CompositionLocalProvider(LocalLayoutDirection provides readerDirection.toLayoutDirection())`.
   - Example: An Arabic UI user (`RTL` chrome) opening an English LTR PDF or a Korean vertical webtoon keeps RTL app menus while the reader canvas renders LTR pages or continuous top-to-bottom scrolling.

---

## 5. Dependencies

- **Cross-module minimum:** `:core:model` and `:extensions:api` target JVM 17 pure Kotlin; Android library modules configure `minSdk = 24`, `compileSdk = 36`, Java 17 target, and `coreLibraryDesugaring` where Readium (`3.4.0`) or `java.time` APIs are used.
- **Concurrency:** Kotlin Coroutines + `Flow` with injected `DispatcherProvider` (`Main`, `IO`, `Default`) for deterministic testing.
- **Serialization:** `kotlinx-serialization-json` across Room type converters, DataStore, Navigation 3 routes, and repository/extension manifests.

---

## 6. Security Considerations

- **Process & Runtime Isolation:** Readers never invoke extension code directly; `:extensions:runtime` mediates every network call through `:core:network`'s SSRF-protected `OkHttpClient`.
- **Single Source of Truth:** External inputs (extension HTML/JSON, downloaded archives) are sanitized and validated at the module boundary before entering `:database` or UI layers.
- **Clean Secret Boundary:** Per-source optional user cookies/tokens live only in Tink-encrypted DataStore inside `:database`, never logged and never exposed across extensions.

---

## 7. Known Limitations

- **Open Architectural Approvals (`ADR-006`, `ADR-008`, `ADR-009`, `ADR-010`):** DI framework (Hilt vs Koin), Room 2.8.5 vs Room 3.0.3, Navigation 3 vs Navigation 2, and PDF engine choice require Phase 1 confirmation before writing Gradle build files.
- **Multi-module Gradle Overhead:** 14+ modules require `build-logic` convention plugins and Gradle configuration cache discipline to keep incremental builds fast.

---

## 8. Testing Requirements

- **Architecture Fitness Tests (Phase 1+):** Enforce acyclic module dependency rules and verify `:core:model` + `:extensions:api` contain zero `android.*` imports.
- **Contract Tests:** Every domain port interface in `:core`, `:catalog`, `:extensions:api`, and `:database` must ship with fake implementations for fast JVM unit tests.
- **RTL/LTR Isolation Tests:** Compose UI tests verify that switching app locale to `ar` does not corrupt LTR/RTL page progression in `:reader-comics`, `:reader-epub`, and `:reader-pdf`.
