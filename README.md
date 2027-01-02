# Books & Manhwa Platform

> **Current Version / Phase:** **`v0.2.0-beta1` (`versionCode = 2`) — Core Platform, Downloads, Readers & App Integration Merged (`main` at `4a275f1`)**  
> **Unit Tests & Lint (PR `#8` CI `53287862328`):** **`75/75` passed** (`0` failures, `0` errors, `0` skipped) · `:app:lintDebug`: **`0` errors** (`41` warnings)  
> **Physical Device Smoke Verification:** **Executed on Samsung Galaxy A13 (`SM_A135F`, Android 14 / API 34)** — *see verified vs. unverified matrix in [docs/AI_HANDOFF.md](docs/AI_HANDOFF.md)*  
> **Target Platform:** Android (`minSdk = 24`, `compileSdk = 36`, `targetSdk = 36`)  
> **Repository Visibility (Verified Live):** `PUBLIC` (`isPrivate: false`) — *explicitly confirmed by Project Owner on 2027-01-01*

A modular, offline-capable Android reading platform for **online books, EPUB, PDF, manga, and manhwa**, designed around a **capability-sandboxed, cryptographically verified extension ecosystem**.

---

## Implementation Status (Verified vs. Not Yet Verified On-Device / Planned)

### Implemented & Merged (`PR #1`–`PR #8`)
- **Build & Core (`:core:model`, `:core:common`, `:core:designsystem`):** Gradle `9.5.0` Wrapper, `AGP 9.1.1`, Kotlin `2.4.20`, `KSP 2.3.6`, `compose-bom:2025.12.00` (`compileSdk = 36`), Material 3 themes (`Warm Light`, `Obsidian Dark`, `AMOLED Black`), bilingual **Arabic (`ar` RTL)** / **English (`en` LTR)** resources, `ContentIdentity`, `ArabicNormalizer`, and IANA-anchored IPv4/IPv6 validation.
- **Hardened Networking (`:core:network`, PR `#3` + PR `#5`):** `OkHttp 5.3.0`, `IanaIpAddressPolicy` (default-deny special-purpose/transition ranges), `SafeHttpClientFactory` (`CookieJar.NO_COOKIES`, `Authenticator.NONE`, `proxyAuthenticator(Authenticator.NONE)`), and `BoundedRedirectExecutor` (manual redirects, DNS/IP revalidation, origin-change header stripping, streaming `executeToSink(...)`).
- **Security & Sandboxed Extensions (`:core:security`, `:extensions:api`, `:extensions:runtime`, `:repository`, PR `#4` + PR `#7`):** RFC 8785 JCS `JsonCanonicalizer`, Tink `1.24.0` `Ed25519SignatureVerifier`, `StreamingSha256Digest`, `SafeArchiveExtractor` (zip-slip, central-directory symlink, duplicate, ratio & byte caps), `ManifestSchemaValidator`, Jsoup `1.24.1` `HtmlSanitizer`, `DECLARATIVE_PIPELINE` default runtime (`AUTH_USER_COOKIE` deferred), built-in open-access **Gutendex** descriptor (trailing `/` fix in PR `#7`), and `RepositorySyncService` (ETag, official pinned keys, external TOFU confirmation, anti-rollback).
- **Persistence (`:database`, PR `#1` + PR `#5` + PR `#8`):** Room `2.8.5` schema v2 (`11` tables, non-destructive `MIGRATION_1_2` adding nullable download metadata columns, `Migration1To2Test`), DataStore `1.2.1`, and thread-safe process-wide `@Volatile` singleton in `BooksManhwaDatabase.create(context)` (PR `#8`) so UI observers and `DownloadWorker` share one `InvalidationTracker`.
- **Downloads & Readers (`:downloads`, `:reader-epub`, `:reader-pdf`, `:reader-comics`, PR `#5` + PR `#8`):**
  - `WorkManager 2.12.0` `DownloadWorker` + `WorkManagerDownloadScheduler` (app-private `files/offline/`, atomic `.part` rename, SHA-256 verification, cooperative cancellation/retry/delete).
  - Pure-Kotlin EPUB 2/3 reader (`EpubBookParser` + Compose reader, TOC, Light/Sepia/Dark/AMOLED, Arabic RTL auto-detection, font/line-spacing controls; PR `#8` skips SVG-only cover pages, prevents `<head><title>` leakage into body, and normalizes multi-line headings).
  - Android `PdfRenderer` PDF reader (`:reader-pdf`) with pinch-zoom, invert mode, and page slider.
  - Coil `3.3.0` + `CbzArchiveLoader` comic/manga/manhwa reader (`:reader-comics`) with natural page sort and `VERTICAL_STRIP` / `RTL` / `LTR` modes.
- **Full App Shell (`:app`, PR `#6` + PR `#7` + PR `#8`):** `INTERNET` + `ACCESS_NETWORK_STATE` (`usesCleartextTraffic="false"`), SSRF-safe Coil 3 image loader, `Home`, `Discover` (live Gutendex search + language/sort filters), `DetailsScreen` (instant open from cached search item, clean stacked editions layout), `Library` (Room persistence + SAF local `.epub`/`.pdf`/`.cbz` import), `Downloads` (live Room Flow updates without relaunch + storage card), `Settings` (reactive EN/AR RTL switch), `Repositories` (Ed25519 verify/sync + TOFU dialog), and `Extensions` (built-in Gutendex toggle).

### Physically Tested on Device vs. Not Yet Exercised On-Device
- **Verified live on Samsung Galaxy A13 (`SM_A135F`, Android 14 / API 34, PR `#8` APK):**
  - App cold launch (`Home` EN LTR & AR RTL), `Library` (crash fixed in PR `#7`), `Settings` live EN→AR locale switch.
  - Live Gutendex search (`"pride"` → `Results (32)` with real book covers via SSRF-safe Coil 3).
  - Instant `DetailsScreen`, clean stacked `Plain Text Edition` layout, and `Add to library` persistence in Room.
  - Real `WorkManager` download of `Pride and Prejudice_1342.epub` (`583,157` bytes = `569.5 KB`) with **live transition to `Completed` in `Downloads` on the same process (`PID 31943`, zero relaunch)**!
  - Offline EPUB reader rendering (`1 / 7`, SVG cover skipped, clean single-line normalized TOC & prose, zero crashes).
- **Not yet exercised on a physical device / still pending:**
  - Local SAF file picker import for `.pdf` and `.cbz` archives (code implemented; `CbzArchiveLoaderTest` passes on JVM).
  - Live Arabic EPUB reading and online HTML reading mode on-device.
  - External repository Ed25519/TOFU sync against a live signed test endpoint (unit-tested via `RepositorySyncServiceTest`).
  - `Downloads` storage card (`App offline files`) auto-refresh on completion (currently refreshes on launch or tapping the refresh button).
  - Optional QuickJS sandbox spike (`ADR-003`), low-RAM total-PSS profiling, cloud sync (`:sync`), and Compose instrumented UI tests.

---

## Collaboration Model

This repository is the shared engineering source of truth for:

1. **Project Owner** — Final product, visibility, licensing, security, and architectural approvals.
2. **Google Antigravity** — Implementation, tooling, build verification, device smoke tests, and execution.
3. **ChatGPT** — Independent architecture review, code review, QA planning, and verification.

See [docs/AI_HANDOFF.md](docs/AI_HANDOFF.md), [CHANGELOG.md](CHANGELOG.md), and [docs/audits/PHASE_1_AUDIT_REPORT.md](docs/audits/PHASE_1_AUDIT_REPORT.md).

---

## Technology Baseline (Active `v0.2.0-beta1`)

| Layer | Library / Tool | Version | License | Status |
| :--- | :--- | :--- | :--- | :--- |
| Build Toolchain | AGP / Gradle / JDK | AGP `9.1.1` / Gradle `9.5.0` / JDK `17` | Apache-2.0 | **Active** |
| Language & UI | Kotlin + Compose BOM | Kotlin `2.4.20` / BOM `2025.12.00` (`material3 1.4.0`) | Apache-2.0 | **Active** — pinned for `compileSdk 36` |
| Navigation | Navigation Compose | `2.9.6` (type-safe `@Serializable`) | Apache-2.0 | **Active** (`ADR-010`) |
| Persistence | Room + KSP + DataStore | Room `2.8.5` (schema v2) / KSP `2.3.6` / DataStore `1.2.1` | Apache-2.0 | **Active** (process singleton) |
| DI | Manual `AppContainer` | — | — | **Active** (`ADR-009`) |
| Background | WorkManager | `2.12.0` | Apache-2.0 | **Active** (`:downloads`) |
| Networking | OkHttp | `5.3.0` | Apache-2.0 | **Active** — pinned for `compileSdk 36` |
| Crypto / HTML | Google Tink + Jsoup | Tink `1.24.0` / Jsoup `1.24.1` | Apache-2.0 / MIT | **Active** (`:core:security`, `:reader-epub`) |
| Images | Coil 3 | `3.3.0` | Apache-2.0 | **Active** — pinned for `compileSdk 36` |
| EPUB Engine | Pure-Kotlin EPUB 2/3 parser + Compose | Built-in (`:reader-epub`) | Apache-2.0 | **Active** |
| PDF Engine | Android `PdfRenderer` + Compose | Built-in (`:reader-pdf`) | Apache-2.0 | **Active** |
| Comics Engine | Coil 3 + `CbzArchiveLoader` | Built-in (`:reader-comics`) | Apache-2.0 | **Active** |
| Optional Sandbox | `quickjs-kt` | Pending spike | Apache-2.0 + MIT | **Planned / optional (`ADR-003`)** |

---

## Repository Structure

```text
Books-Manhwa-Platform/
├── app/                     # Active: shell, nav, 5 tabs, Details, Repositories, Extensions, EN/AR
├── core/                    # Active: model, common, designsystem, network, security
├── database/                # Active: Room v2 (11 tables, MIGRATION_1_2, singleton), DataStore
├── repository/              # Active: RepositorySyncService (ETag, Ed25519, TOFU, anti-rollback)
├── extensions/              # Active: api (v1 contracts) & runtime (DeclarativePipeline + Gutendex)
├── downloads/               # Active: WorkManager DownloadWorker & scheduler
├── reader-epub/             # Active: pure-Kotlin EPUB 2/3 parser & Compose reader
├── reader-pdf/              # Active: Android PdfRenderer Compose reader
├── reader-comics/           # Active: Coil 3 + CBZ archive reader
├── official-repository/     # JSON schemas (AUTH_USER_COOKIE removed)
├── catalog/, books/, manhwa/, sync/  # Charter placeholders
└── docs/                    # Architecture, specs, audit report & AI handoff
```

---

## License

Provisional **Apache License 2.0** (see [LICENSE](LICENSE)) pending final owner sign-off (`ADR-011`). Repository visibility is **`PUBLIC`** (`isPrivate: false`), explicitly confirmed by the Project Owner on 2027-01-01.
