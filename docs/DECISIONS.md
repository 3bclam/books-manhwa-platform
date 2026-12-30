# Architectural Decision Records (DECISIONS)

## 1. Purpose

This document tracks all binding and proposed architectural decisions (`ADR-001` through `ADR-012`) for **Books & Manhwa Platform**. No approved decision may be altered silently; changes require a superseding ADR reviewed by ChatGPT and approved by the Project Owner.

---

## 2. Architecture & ADR Summary Matrix

| ADR | Topic | Decision / Candidate | Status |
| :--- | :--- | :--- | :--- |
| `ADR-001` | Platform & Architecture | Android-only, Kotlin, Jetpack Compose, Modular Clean Architecture | **ACCEPTED** (User Requirement) |
| `ADR-002` | SDK & Toolchain Baseline | `minSdk = 24`, `compileSdk = 36`, `targetSdk = 36`, JDK 17, AGP 9.x, Desugaring | **PROPOSED** |
| `ADR-003` | Extension Runtime Security | `DECLARATIVE_PIPELINE` default/first shippable; `QUICKJS_SANDBOX` optional & gated (PSS, stability, 16 KB alignment); no mandatory `isolatedProcess` per extension; forbid `.dex` loading | **DIRECTION CONFIRMED (PR `#2` Review) — QuickJS Spike Pending** |
| `ADR-004` | Trust & Signing Model | Ed25519 + RFC 8785 JCS; Pinned Official Key + External TOFU + Permission-Escalation Halt; `AUTH_USER_COOKIE` deferred from v1 | **PROPOSED — Needs Final Sign-Off** |
| `ADR-005` | EPUB Engine | Readium Kotlin Toolkit `3.4.0` (BSD-3-Clause) | **ACCEPTED** (Subject to Phase 1 build check) |
| `ADR-006` | PDF Engine Strategy | Abstract `:reader-pdf` port; evaluate `readium-adapter-pdfium` vs `androidx.pdf` + `PdfRenderer` | **NEEDS OWNER APPROVAL / PHASE 1 SPIKE** |
| `ADR-007` | Manga/Manhwa Image Engine | Coil 3 (`3.7.0`) + Telephoto (`0.19.0`) + `BitmapRegionDecoder` strip tiling | **PROPOSED** |
| `ADR-008` | Room Persistence Generation | Room `2.8.5` (stable AndroidX) + DataStore `1.2.1` | **SAFE DEFAULT ADOPTED (Phase 1)** — Owner can revisit |
| `ADR-009` | Dependency Injection | Manual `AppContainer` constructor DI (vs Hilt `2.61` / Koin `4.2.2`) | **SAFE DEFAULT ADOPTED (Phase 1)** — Owner approval open |
| `ADR-010` | Compose Navigation | Navigation Compose `2.9.6` type-safe `@Serializable` routes (vs Nav3 `1.2.2`) | **SAFE DEFAULT ADOPTED (Phase 1)** — Owner approval open |
| `ADR-011` | Repository License | Provisional Apache License 2.0 | **NEEDS OWNER APPROVAL** |
| `ADR-012` | Cloud Sync Scope | Local JSON/archive export/import in `:sync` first; remote cloud sync deferred | **DEFERRED / NEEDS OWNER APPROVAL** |
| `ADR-013` | Master Prompt Alignment | 5 main destinations (`Home`, `Discover`, `Library`, `Downloads`, `Settings`) + split `BookEntity` / `SeriesEntity` + `compose-bom:2025.12.00` for `compileSdk 36` | **ACCEPTED (Phase 1 Implementation)** |

---

## 3. Interfaces & Detailed Decision Records

### ADR-002: SDK & Toolchain Baseline (`PROPOSED`)
- **Context:** Readium `3.4.0`, WorkManager `2.12.0`, Coil `3.7.0`, and Navigation 3 `1.2.2` all require `minSdk >= 24`. Local SDK has `android-35` and `android-36` installed with JDK `17.0.21.1` and `gradle-9.5.0` cached.
- **Decision:** Set `minSdk = 24`, `compileSdk = 36`, `targetSdk = 36`, `JavaVersion.VERSION_17`, and `isCoreLibraryDesugaringEnabled = true`.

### ADR-003: Sandboxed Extension Runtime (`DIRECTION CONFIRMED — QuickJS Spike Pending`)
- **Context:** Legacy `.dex` extensions (`DexClassLoader`) inherit all app permissions, Room DB access, and filesystem visibility, violating security constraints. Per-extension `isolatedProcess` adds ~15–25 MB PSS overhead unsuitable as a universal requirement on modest Android devices.
- **Direction (Updated per PR `#2` Review):**
  1. **Default & First Shippable Runtime:** **`DECLARATIVE_PIPELINE`** (zero-code JSON executed natively in Kotlin, zero native `.so`, `<= 4 MiB` transient parse heap budget).
  2. **Optional / Gated Runtime:** **`QUICKJS_SANDBOX`** (`quickjs-kt`) only after measured low-RAM PSS benchmarks, stability verification, and `16 KB` ELF alignment checks pass for `targetSdk = 36` (fallback: stay on `DECLARATIVE_PIPELINE` or evaluate pure-JVM Wasm `Chicory`/`Endive`).
  3. **Process Isolation:** Do **NOT** require `android:isolatedProcess="true"` for every extension; keep it strictly optional/future via `SandboxExecutor`.

### ADR-004: Cryptographic Trust & Update Policy (`PROPOSED — Needs Final Sign-Off`)
- **Decision:** Ed25519 signatures over RFC 8785 canonical JSON (`repository.json`) and `.bmext` bundle hashes via Tink. Official repo key pinned in app; external repos use TOFU pinning. Updates expanding `permissions` pause auto-update and demand user re-consent. **`AUTH_USER_COOKIE` is deferred from v1** until a dedicated credential-isolation design and explicit user consent model are approved.

### ADR-006: PDF Engine Abstraction & Selection (`NEEDS OWNER APPROVAL / PHASE 1 SPIKE`)
- **Context:**
  - `readium-adapter-pdfium` (`3.4.0`, BSD-3-Clause) works on API 24+ with unified Readium `Locator`/search/TOC, but bundles native Pdfium `.so` libraries (~10–15 MB/ABI) that must pass Google Play 16 KB page-size alignment on `targetSdk 36`.
  - `androidx.pdf` (`1.0.0-beta01`, Apache-2.0) uses native `PdfRenderer` + `SandboxedPdfLoader`, zero binary bloat, Apache-2.0, **but is Beta and targets API 31+ / SDK extensions**, requiring fallback to bare platform `PdfRenderer` (lacking text selection/search) on API 24–30.
- **Recommendation:** Keep `:reader-pdf` behind an internal `PdfDocumentController` interface and run a short Phase 1 APK-Analyzer spike on `readium-adapter-pdfium` `3.4.0` to verify 16 KB alignment and APK size impact before finalizing.

### ADR-008: Room `2.8.5` vs Room `3.0.3` (`NEEDS OWNER APPROVAL`)
- **Context:** Room `2.8.5` is battle-tested AndroidX SQLite (`androidx.room`), while Room `3.0.3` (`androidx.room3`) shifts to a KMP-first API. Since this platform is Android-only, `Room 2.8.5` minimizes ecosystem friction with Hilt/Paging/FTS4 while remaining modern; `Room 3.0.3` is viable if KMP expansion is desired later.

### ADR-009: Hilt `2.61` vs Koin `4.2.2` (`NEEDS OWNER APPROVAL`)
- **Context:** Hilt provides strict compile-time graph checks and `@HiltWorker` integration across Android modules. Koin `4.2.2` offers faster clean builds and pure-Kotlin module ergonomics with Koin Compiler Plugin. Owner preference needed before Phase 1 Gradle setup.

### ADR-010: Navigation 3 (`1.2.2`) vs Navigation 2 (`NEEDS OWNER APPROVAL`)
- **Context:** Jetpack Navigation 3 (`1.2.2`) is stable, Compose-first, and exposes user-owned `SnapshotStateList` back stacks ideal for decoupled multi-format readers and adaptive tablet/foldable layouts.

### ADR-011: Repository License (`NEEDS OWNER APPROVAL`)
- **Context:** All selected core libraries (`Apache-2.0`, `BSD-3-Clause`, `MIT`) are permissive and compatible with either **Apache License 2.0** (currently placed provisionally in `LICENSE`) or a private proprietary license while the repo remains private. Owner must confirm whether to keep Apache-2.0 or switch before any external collaboration/release.

### ADR-012: Cloud Sync Strategy (`DEFERRED / NEEDS OWNER APPROVAL`)
- **Decision:** Implement offline-first local backup/export/restore (encrypted archive/JSON) in `:sync` first; defer cloud backend (e.g., WebDAV, Google Drive appData, or self-hosted server) until Owner specifies sync infrastructure requirements.

### ADR-013: Master Development Prompt Alignment & SDK Compatibility (`ACCEPTED — Phase 1`)
- **Context:** Phase 1 implementation revealed two explicit alignment updates from the Master Development Prompt plus one SDK metadata constraint:
  1. Main navigation uses **5 destinations**: `Home`, `Discover`, `Library`, `Downloads`, `Settings` (with Repository Manager and Extension Manager nested inside `Settings`).
  2. Room schema separates **`BookEntity`** (`books`) and **`SeriesEntity`** (`series`) alongside `RepositoryEntity`, `ExtensionEntity`, `ChapterEntity`, `ReadingProgressEntity`, `BookmarkEntity`, `DownloadEntity`, `CollectionEntity` (+ `CollectionItemCrossRef`), and `SearchHistoryEntity` instead of a single merged `works` table, keeping book-specific fields (ISBN, publisher, formats) distinct from manga/manhwa fields (artist, alternative titles, publication status, direction).
  3. `compose-bom:2026.11.01` requires `compileSdk 37`, whereas the local SDK hosts `android-35` and `android-36`; Phase 1 pins **`compose-bom:2025.12.00`** (`material3 1.4.0`), `AGP 9.1.1` (built-in Kotlin), `Kotlin 2.4.20`, `KSP 2.3.6`, `Room 2.8.5`, `DataStore 1.2.1`, `WorkManager 2.12.0`, and `Navigation Compose 2.9.6`.
- **Reversibility:** Upgrading to `compileSdk 37` + `compose-bom:2026.11.01+`, migrating to Hilt/Koin (`ADR-009`), or switching to Navigation 3 (`ADR-010`) remains cleanly isolated behind `AppContainer` and `AppNavigation.kt`.

---

## 4. Data Flow

Decision updates follow: `Proposal in ADR -> Review by ChatGPT -> Owner Decision -> Status updated to ACCEPTED / SUPERSEDED -> Downstream specs updated in same PR`.

---

## 5. Dependencies

All dependency selections tracked here match verified Maven/ecosystem data documented in [PROJECT_OVERVIEW.md](PROJECT_OVERVIEW.md).

---

## 6. Security Considerations

`ADR-003`, `ADR-004`, and `ADR-006` directly govern execution sandboxing, cryptographic verification, and native parser surface area. No security-weakening change may bypass formal ADR review.

---

## 7. Known Limitations

Six decisions (`ADR-006`, `ADR-008`, `ADR-009`, `ADR-010`, `ADR-011`, `ADR-012`) remain intentionally open for Owner + ChatGPT confirmation rather than silently guessed in Phase 0.

---

## 8. Testing Requirements

Each accepted ADR must map to explicit verification checks in [TESTING_STRATEGY.md](TESTING_STRATEGY.md) (e.g., Phase 1 16 KB alignment verification for `ADR-003`/`ADR-006`; Room migration tests for `ADR-008`; Hilt/Koin DI graph test for `ADR-009`).
