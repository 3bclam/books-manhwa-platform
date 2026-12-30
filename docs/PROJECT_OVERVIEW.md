# Project Overview — Books & Manhwa Platform

## 1. Purpose

**Books & Manhwa Platform** is an Android-only, offline-capable reading application supporting **online books, EPUB, PDF, manga, and manhwa** from both local user files and a **capability-sandboxed, cryptographically verified extension ecosystem**.

This document defines the product scope, supported content formats, collaborator governance model, verified technology baseline, and current Phase 0 workspace state so human developers and AI agents share an identical baseline.

---

## 2. Architecture

### 2.1 High-Level Platform Pillars

1. **Unified Multi-Format Reader Core:** Separate specialized rendering engines behind stable domain contracts (`:reader-epub`, `:reader-pdf`, `:reader-comics`, and online text reader in `:books`) unified under a shared locator/progress and bookmark model.
2. **Modular Clean Architecture:** Unidirectional dependency flow (`Presentation -> Domain -> Data`) across isolated Gradle modules so UI, domain logic, persistence, and extension execution evolve independently.
3. **Independent Extension Ecosystem:** Content sources live outside the core APK in signed repositories (official + user-added external repositories) and execute inside a host-mediated sandbox (`:extensions`) without unrestricted OS or host-app permissions.
4. **Offline-First Persistence & Background Sync:** Room + FTS4 local library index, DataStore preferences, and WorkManager download/update queues.
5. **Bilingual & Bidirectional First-Class UX:** Full Arabic (`ar`) and English (`en`) support with UI layout mirroring (RTL/LTR) decoupled from content reading direction (LTR, RTL, or vertical continuous webtoon).

### 2.2 Collaborator Operating Model

| Role | Responsibility |
| :--- | :--- |
| **Project Owner** | Final architecture decisions, licensing, official repository signing keys, release sign-off. |
| **Google Antigravity** | Implementation, Gradle/Android builds, testing execution, Git/GitHub operations, handoff maintenance. |
| **ChatGPT** | Independent architecture review, PR/code review, threat/QA review, roadmap validation. |
| **GitHub (Private Repo)** | Single source of truth for code, ADRs (`docs/DECISIONS.md`), issues, PRs, and `docs/AI_HANDOFF.md`. |

---

## 3. Interfaces

### 3.1 Core User-Facing Capabilities -> Module Ownership

| Feature | Owning Module(s) | Status (Phase 0) |
| :--- | :--- | :--- |
| Unified cross-source search & library | `:catalog`, `:database` | Specified |
| Book & series metadata / detail screens | `:catalog`, `:books`, `:manhwa` | Specified |
| Online book text reading | `:books` | Specified |
| EPUB reading engine | `:reader-epub` | Specified |
| PDF reading engine | `:reader-pdf` | Specified |
| Manga / manhwa image reading engine | `:reader-comics` | Specified |
| Progress tracking, bookmarks, favorites | `:database`, `:catalog` | Specified |
| Background download manager & offline playback | `:downloads` | Specified |
| Repository & extension manager + auto-updates | `:repository`, `:extensions` | Specified |
| Local backup/export & future sync ports | `:sync` | Specified |
| Bilingual EN/AR, RTL/LTR, Light/Dark UI | `:core`, `:app` | Specified |

### 3.2 Environment Verification Snapshot (2026-12-30)

Inspected directly on the development workstation:
- **OS:** Windows (`C:\Users\ahmed\AI-Command-Center\PROJECTS\Books-Manhwa-Platform`)
- **JDK:** OpenJDK Temurin `17.0.21.1` (`JAVA_HOME=C:\dev\jdk17`)
- **Android SDK:** `C:\dev\android-sdk` with `platforms/android-35`, `platforms/android-36`, `build-tools/36.0.0`, `cmdline-tools/latest`, `platform-tools` (`adb 37.0.3`), `cmake 3.22.1`, `ndk 28.2.13676358`
- **Git:** `git version 2.56.1.windows.2` (with Git Credential Manager `3.1.0`)
- **Gradle Wrapper Cache:** `gradle-9.5.0-all` present locally (no `gradlew` in repo yet — Phase 1 deliverable)
- **Missing / Unavailable in Phase 0:** Android Studio (not installed at standard paths), `gradle` not on `PATH`, GitHub CLI (`gh`) not installed, no GitHub auth configured, no `.gitconfig` (`user.name`/`user.email` unset).

---

## 4. Data Flow

1. **Discovery / Online Flow:** User query -> `:catalog` Search Coordinator -> enabled extensions in `:extensions` -> sandboxed HTTP via host capability broker (`OkHttp`) -> normalized `WorkSummary` -> displayed in Compose UI -> persisted to `:database` when bookmarked/added to library.
2. **Offline Download Flow:** User triggers chapter/book download -> `:downloads` schedules `WorkManager` job -> fetches chapter assets / EPUB / PDF via extension or direct verified URI -> stores encrypted/app-private files + Room metadata -> readers open local URIs seamlessly when offline.
3. **Extension Lifecycle Flow:** `:repository` fetches signed `repository.json` -> verifies Ed25519 signature + compatibility -> `:extensions` downloads `.bmext` bundle -> verifies SHA-256 + signature + permissions -> executes inside sandboxed runtime.

---

## 5. Dependencies

Verified library compatibility baseline (`minSdk = 24`, `compileSdk = 36`, `targetSdk = 36`):

| Library | Verified Version | License | Min SDK | Purpose | Notes |
| :--- | :--- | :--- | :--- | :--- | :--- |
| Kotlin | `2.4.20` (cached; `2.5.0` available) | Apache-2.0 | — | Primary language | Built-in AGP 9.x support |
| Android Gradle Plugin | `9.1.1` (Gradle `9.5.0` wrapper) | Apache-2.0 | — | Build system | Requires JDK 17+; built-in Kotlin enabled |
| Jetpack Compose BOM | `2025.12.00` (`material3 1.4.0`) | Apache-2.0 | 21+ | Declarative UI & Material 3 | Pinned for `compileSdk 36` (`2026.11.01` requires `compileSdk 37`) |
| Navigation Compose | `2.9.6` (type-safe `@Serializable`) | Apache-2.0 | 21+ | Compose navigation | Phase 1 safe default (`ADR-010`) |
| Room | `2.8.5` (+ KSP `2.3.6`) | Apache-2.0 | 21+ | SQLite ORM (`11` tables exported) | Phase 1 safe default (`ADR-008`) |
| DataStore | `1.2.1` | Apache-2.0 | 21+ | User preferences | Replaces `SharedPreferences` |
| WorkManager | `2.12.0` | Apache-2.0 | 24 | Downloads, health checks, auto-updates | Requires `minSdk >= 24` |
| OkHttp | `5.5.1` | Apache-2.0 | 21+ | HTTP/TLS client & caching | Shared single client via host broker |
| Coil 3 | `3.7.0` | Apache-2.0 | 24 | Image loading & disk/memory cache | `io.coil-kt.coil3:coil-compose` |
| Telephoto | `0.19.0` | Apache-2.0 | 21 | Sub-sampled zoomable Compose image | `zoomable-image-coil3` |
| Readium Kotlin Toolkit | `3.4.0` | BSD-3-Clause | 24 | EPUB (`shared`/`streamer`/`navigator`) | Requires `coreLibraryDesugaring` |
| PDF Engine (Pending Spike) | Readium PDFium `3.4.0` OR `androidx.pdf` `1.0.0-beta01` + `PdfRenderer` | BSD-3 / Apache-2.0 | 24 / 31+ | PDF rendering | `ADR-006` evaluates 16 KB alignment & API coverage |
| QuickJS Kotlin | `io.github.dokar3:quickjs-kt` `1.1.3`/`1.1.4` | Apache-2.0 + MIT | 21+ | Sandboxed JS extension runtime | `ADR-003` evaluates native ABI + 16 KB alignment |
| Kotlinx Serialization | `1.8.0` / `1.13.0` | Apache-2.0 | — | JSON/manifest parsing | Version matched to Kotlin toolchain |

---

## 6. Security Considerations

- **No Unrestricted Extension Code:** Dynamic `.dex` loading (`DexClassLoader`) is prohibited (`ADR-003`).
- **Cryptographic Provenance:** Official and external repositories require Ed25519 manifest and bundle signature verification (`docs/SECURITY_MODEL.md`).
- **Privacy & Secret Hygiene:** Repository remains `PRIVATE`; `.gitignore` blocks keystores, private keys, and credential files; no telemetry by default.
- **16 KB Native Page Alignment:** Because `targetSdk = 36` enforces Android 15/16 16 KB ELF page-size alignment for native `.so` files, native dependencies (`Pdfium`, `QuickJS`) must pass APK alignment verification in Phase 1.

---

## 7. Known Limitations

- **Phase 0 Scope Only:** Zero Kotlin source files or Gradle scripts exist yet; no compilation or runtime tests have been executed.
- **PDF Engine Trade-off:** `androidx.pdf` (`1.0.0-beta01`) is still Beta and targets API 31+ / SDK extensions, whereas `readium-adapter-pdfium` supports API 24+ but introduces native binary size and 16 KB alignment verification requirements (`ADR-006`).
- **Host Tooling Gaps:** GitHub CLI (`gh`) and GitHub authentication are absent on the current host, blocking remote private repo creation until connected.

---

## 8. Testing Requirements

Before transitioning from Phase 0 to Phase 1 implementation:
1. Validate all Markdown links, JSON Schemas (`official-repository/schemas/*.json`), and GitHub workflow YAML files.
2. Confirm owner resolution of open ADRs (`ADR-006`, `ADR-008`, `ADR-009`, `ADR-010`, `ADR-011`, `ADR-012`).
3. Complete independent ChatGPT architecture review against `docs/AI_HANDOFF.md`.
4. In Phase 1+, enforce unit, Room migration, WorkManager, RTL/LTR Compose UI, and security/SSRF tests defined in [docs/TESTING_STRATEGY.md](TESTING_STRATEGY.md).
