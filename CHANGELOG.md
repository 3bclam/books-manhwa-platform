# Changelog

All notable changes to **Books & Manhwa Platform** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html) once releases begin.

---

## [Unreleased]

### Current Status Snapshot (2027-01-02)

- **Version:** `v0.2.0-beta1` (`versionCode = 2`), `main` at **`4a275f19f63cd7ae469125190f9a0206e76488da`** (PRs `#1`–`#8` merged; post-merge Android CI `53288283157` and Docs CI `53288283071` passing).
- **Automated Verification (PR `#8` CI `53287862328`):** **`75/75` unit tests passed** (`0` failures, `0` errors, `0` skipped) · `:app:lintDebug` **`0` errors** (`41` warnings).
- **Physical Device Verification:** Tested live on **Samsung Galaxy A13 (`SM_A135F`, Android 14 / API 34)** across PR `#7` and PR `#8` debug APKs (Home EN/AR RTL, Library, live Gutendex search + covers, Details, Room shelf persistence, live WorkManager EPUB download to `Completed` without restart, and cleaned offline EPUB reading).
- **Still Unverified On-Device / Pending:** SAF `.pdf`/`.cbz` local import picker, live Arabic EPUB & online HTML reading, live external signed repository TOFU sync, storage-card auto-refresh on completion, optional QuickJS spike (`ADR-003`), low-RAM PSS profiling, `:sync`, and Compose instrumented UI tests.
- **GitHub Repository:** `https://github.com/3bclam/books-manhwa-platform` — **`PUBLIC`** (`isPrivate: false`, explicitly confirmed by Project Owner on 2027-01-01).

### Fixed — Live Device Findings: Room Singleton, Details Editions & EPUB Parsing (PR `#8`, Merge `4a275f1`) — 2027-01-02

- Made `BooksManhwaDatabase.create(context)` a thread-safe `@Volatile` double-checked singleton so `AppContainer` UI observers and `DownloadWorker` share one Room `InvalidationTracker`, enabling live `Downloads` updates (`Queued` → `Completed`) without app relaunch.
- Stacked edition title/format cleanly above a right-aligned `FlowRow` of `Read` / `Download` buttons in `DetailsScreen.kt` and replaced raw `ONLINE_TEXT` enum text with localized labels.
- Fixed `EpubBookParser.kt` to pass `parsedHtml.body().html()` instead of full XHTML to `HtmlSanitizer.toPlainText(...)` (skipping SVG-only cover pages and stopping `<head><title>` text from leaking into chapter bodies) and normalized multi-line chapter headings.
- Added unit tests `createReturnsSharedProcessSingletonInstance` (`BooksManhwaDatabaseTest`) and `skipsSvgCoverAndDoesNotLeakHeadTitleOrNewlines` (`EpubBookParserTest`).

### Fixed — Device Smoke Crash & Gutendex Timeout (PR `#7`, Merge `f28ed03`) — 2027-01-02

- Provided `LocalActivityResultRegistryOwner` and `LocalOnBackPressedDispatcherOwner` in `MainActivity.kt`, fixing the `IllegalStateException` crash when opening `Library`.
- Added trailing slashes to Gutendex URL templates (`https://gutendex.com/books/?search=...` and `/books/{id}/`), eliminating `>25s` timeouts (`248–740 ms` live `200 OK`).
- Opened cached `SearchResultItem` instantly inside `DetailsScreen` while syncing Room library/favorite state asynchronously.
- Polished search placeholder, Repositories button label, `Try “pride”` sample button, search-history chip alignment (`48dp` delete touch target), Downloads chip spacing, and `android:enableOnBackInvokedCallback="true"`.

### Added — Full App Integration (PR `#6`, Merge `8af743e`) — 2027-01-02

- Pinned `okhttp = "5.3.0"` and `coil = "3.3.0"` for `compileSdk = 36` (`platforms;android-37` unavailable on CI runner).
- Added `INTERNET` and `ACCESS_NETWORK_STATE` (`usesCleartextTraffic="false"`), SSRF-safe Coil 3 `SingletonImageLoader.Factory`, `AppContainer` wiring, `DetailsScreen`, live Gutendex search/filters in `Discover`, SAF local `.epub`/`.pdf`/`.cbz` import in `Library`, real cancel/retry/delete/Open Offline in `Downloads`, Ed25519 Verify & Sync + TOFU dialog in `Repositories`, built-in Gutendex toggle in `Extensions`, and `ReaderRoute` navigation (`v0.2.0-beta1`, `versionCode = 2`).

### Added — WorkManager Downloads, Room Migration 1→2 & Readers (PR `#5`, Merge `d0f419d`) — 2027-01-01

- Added `BoundedRedirectExecutor.executeToSink(...)` in `:core:network`.
- Added non-destructive Room `MIGRATION_1_2` on `downloads` (`sourceUrl`, `expectedSha256`, `mimeType`, `allowedDomainsCsv`, `suggestedFileName`) with `Migration1To2Test`.
- Added `:downloads` (`DownloadWorker` + `WorkManagerDownloadScheduler`), `:reader-pdf` (Android `PdfRenderer`), `:reader-comics` (Coil 3 + `CbzArchiveLoader`), and `:reader-epub` (pure-Kotlin EPUB 2/3 parser + Compose reader).

### Added — Security, Extension API/Runtime & Repository Sync (PR `#4`, Merge `605d756`) — 2027-01-01

- Added `:core:security` (RFC 8785 JCS, Tink `1.24.0` Ed25519, `StreamingSha256Digest`, `SafeArchiveExtractor`, `ManifestSchemaValidator`, Jsoup `1.24.1` `HtmlSanitizer`).
- Added `:extensions:api` (`AUTH_USER_COOKIE` deferred and removed from JSON schemas), `:extensions:runtime` (`HostCapabilityBroker`, `DeclarativePipelineRuntime`, built-in Gutendex descriptor), and `:repository` (`RepositorySyncService`).
- Added `app-debug-apk` artifact upload in `.github/workflows/android-ci.yml`.

### Added — Hardened `:core:network` Module (PR `#3`, Merge `3bbc3ad`) — 2027-01-01

- Added `IanaIpAddressPolicy`, `SafeHttpClientFactory` (no cookies/authenticators), and `BoundedRedirectExecutor` (manual redirects with origin-change header stripping).

### Added / Changed — Phase 1 Independent Review Alignment (PR `#2`, Merge `1ff686e`) — 2027-01-01

- Aligned Phase 1 docs, added `docs/audits/PHASE_1_AUDIT_REPORT.md` and `docs/PHASE_2_IMPLEMENTATION_PLAN.md`.

### Fixed / Added — Phase 1 Audit Fixes (PR `#1`, Merge `c13884f`) — 2026-12-31

- Added `.github/workflows/android-ci.yml`, fixed `InputValidators` `fc*`/`fd*` DNS bug and IPv6 global reachability checks, upgraded JVM unit tests (`25/25`), and fixed Room DAO tie-breaking and dialog submission guards.

### Added — Phase 0 & Phase 1 Foundation (`5b0e842`) — 2026-12-30

- Initialized repository structure, docs suite, JSON schemas, Gradle `9.5.0` wrapper, `:core:model`, `:core:common`, `:core:designsystem`, `:database` v1 (`11` tables), and `:app` shell.
