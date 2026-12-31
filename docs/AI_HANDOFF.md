# AI Collaboration Handoff — Books & Manhwa Platform

> **Purpose:** Self-contained engineering handoff enabling **ChatGPT** (and any new engineering session) to inspect, audit, and review this project strictly from GitHub repository artifacts without access to prior chat transcripts.

---

## 1. Purpose & Current Project Status

- **Current Phase:** **Phase 1 — Foundation Audit Fixes (Branch `audit/phase-1-fixes` — PR pending review; Phase 2 NOT started)**
- **Local Build Status:** **GREEN** (`.\gradlew.bat :core:model:test :core:common:test :database:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :app:lintDebug` passed with `0` errors).
- **GitHub Android CI Status:** `.github/workflows/android-ci.yml` added on branch `audit/phase-1-fixes` (runs unit tests, `:app:assembleDebug`, and `:app:lintDebug` on PR/push). Prior green GitHub Actions run (`52766819357`) ran **only** `Docs, Schema & Secrets Hygiene Check`, which does **NOT** compile or test Android code.
- **Debug APK (local only, gitignored):** `app/build/outputs/apk/debug/app-debug.apk` (`21,526,006` bytes).
- **Local Workspace Path:** `C:\Users\ahmed\AI-Command-Center\PROJECTS\Books-Manhwa-Platform`
- **GitHub Repository URL:** `https://github.com/3bclam/books-manhwa-platform`
- **Actual Repository Visibility (Verified Live):** **`PUBLIC`** (`isPrivate: false` — changed from `PRIVATE` to `PUBLIC` per an earlier explicit chat request). **Discrepancy / Action Needed:** The Phase 1 audit states the repository is intended to be `PRIVATE`; visibility was **NOT** changed silently during this audit and awaits explicit owner confirmation to switch back to `PRIVATE`.
- **Remote `main` Commit History (Authoritative):**
  - `5eabef119a61963ba2786b81de1f7f08fe7fcade` — `chore(init): bootstrap repository with README`
  - `5b0e842fd2c89d30123c99c128cd1e138929b875` — `feat(init): phase 0 architecture and phase 1 android foundation` (current `main` HEAD)
- **Local Git Divergence Note:** Pre-upload local commits on `main` (`a881453`, `f45c85a`) differ from remote GitHub `main` (`5eabef1` -> `5b0e842`) because initial upload used the GitHub Git Data API after `git push` hit Windows Schannel CRL revocation failure and missing Git Credential Manager login. Never force push; reconcile cleanly when configuring direct Git credentials.

---

## 2. Current Architecture, Interfaces & Data Flow

- **Platform & Toolchain (`ADR-013`):** Android-only (`minSdk = 24`, `compileSdk = 36`, `targetSdk = 36`), JDK `17`, Gradle `9.5.0` Wrapper, AGP `9.1.1` (built-in Kotlin), Kotlin `2.4.20`, KSP `2.3.6`, Compose BOM `2025.12.00` (`material3 1.4.0`), Navigation Compose `2.9.6`, Room `2.8.5`, DataStore `1.2.1`, WorkManager `2.12.0`, Coroutines `1.10.2`, Kotlinx Serialization `1.11.0`.
- **Active Phase 1 Gradle Modules:**
  - `:core:model` — Pure JVM domain models (`Book`, `Series`, `Chapter`, `RepositoryRecord`, `ExtensionRecord`, `ReadingProgress`, `Bookmark`, `DownloadItem`, `UserCollection`, `SearchHistoryItem`, `UnifiedLibraryItem`, `AppSettings`), `ContentIdentity`, `AppResult`/`AppError`.
  - `:core:common` — Pure JVM `DispatcherProvider`, `ArabicNormalizer` (diacritic + FTS operator sanitizer), `InputValidators` (HTTPS-only non-private repo URL validation, safe filenames).
  - `:core:designsystem` — Editorial Material 3 Warm Light, Obsidian Dark, and AMOLED Black themes, typography/shapes, reusable components.
  - `:database` — `BooksManhwaDatabase` v1 (`11` normalized tables exported to `database/schemas/com.booksmanhwa.platform.database.BooksManhwaDatabase/1.json`, `identityHash = 75ad2212241b66466e9de352c68a2fe2`), DAOs, `EntityMappers`, `DataStoreSettingsRepository`, `RoomLibraryRepository`.
  - `:app` — Manual `AppContainer` DI (`ADR-009`), edge-to-edge `MainActivity` (reactive EN/AR locale + RTL/LTR mirroring, Android 13+ `LocaleManager`), HTTPS-only `network_security_config.xml`, Android 12+ `data_extraction_rules.xml`, monochrome adaptive icon, responsive `NavigationBar`/`NavigationRail`, **5 main destinations** (`Home`, `Discover`, `Library`, `Downloads`, `Settings`) + `Repositories` & `Extensions` sub-screens, full English & Arabic strings (with 6 Arabic plural categories).
- **End-to-End Data Flow (Phase 1):** Compose UI -> `AppViewModel` -> `LibraryRepository` / `SettingsRepository` -> Room (`books_manhwa_platform.db`) & DataStore (`user_settings`) -> reactive `Flow` -> `StateFlow<AppUiState>`.
- **Deferred Modules (Architecture Charters Only):** `:core:network`, `:core:security`, `:repository`, `:extensions` (Phase 2), `:catalog`, `:books` (Phase 3), `:manhwa`, `:reader-epub`, `:reader-pdf`, `:reader-comics` (Phases 4–5), `:downloads` workers & `:sync` (Phase 6).

---

## 3. Completed Tasks

### Phase 0
- Environment inspection, dependency/license research, full `docs/*.md` specification suite, JSON schemas (`official-repository/schemas/`), `.github/` templates & CI schema check, `.gitignore`, `.gitattributes`, `LICENSE` (provisional Apache-2.0), `CONTRIBUTING.md`, `CHANGELOG.md`.

### Phase 1 — Foundation
- Bootstrapped Gradle Kotlin DSL + Gradle `9.5.0` Wrapper (`gradlew`, `gradlew.bat`, `gradle/wrapper/*`).
- Implemented `:core:model`, `:core:common`, `:core:designsystem`, `:database`, and `:app` with zero mock search data, zero fake downloads, and zero dead buttons.
- Fixed `compose-bom` alignment (`2025.12.00` for `compileSdk 36`; `2026.11.01` requires `compileSdk 37`), added `kotlin.compiler.execution.strategy=in-process` in `gradle.properties` to prevent Windows Kotlin daemon stalls, fixed deprecated `LibraryBooks` icon to `Icons.AutoMirrored.*`, disabled Play App Bundle language splitting, wired accessible Discover search icon button and Settings clear-history snackbar, added `data_extraction_rules.xml` and monochrome adaptive icon.
- Aligned `docs/DECISIONS.md` (`ADR-008`–`ADR-010`, `ADR-013`), `docs/DATABASE_SCHEMA.md`, `docs/UI_UX_SPEC.md`, `docs/PROJECT_OVERVIEW.md`, `CHANGELOG.md`, and module READMEs.

### Phase 1 Audit Fixes (`audit/phase-1-fixes`)
- Added real Android CI workflow `.github/workflows/android-ci.yml` running unit tests across all active modules, `:app:assembleDebug`, and `:app:lintDebug` with artifact uploads.
- Fixed bug in `InputValidators.isBlockedLiteralHost`: required `:` for IPv6 ULA prefix checks so valid public hostnames starting with `fc`/`fd` (e.g., `fcbooks.example.org`) are not falsely rejected; also blocked IPv4-mapped IPv6 (`::ffff:...`) private literals.
- Strengthened unit tests from `12` to `25` covering real behavior (`AppViewModelTest` with in-memory fakes and `StandardTestDispatcher`, expanded `EntityMappersTest` including corrupt JSON/unknown enum fallbacks, expanded `CoreCommonTest` IPv4/IPv6/tatweel checks, expanded `ContentIdentityTest` blank-input & hex format checks).
- Corrected outdated/contradictory status, visibility, commit SHA, and CI claims in `docs/AI_HANDOFF.md`.

---

## 4. Verification Results (Phase 1 Audit)

- **Local Unit Tests Executed (`25/25` passed, `0` failures, `0` errors, `0` skipped):**
  - `com.booksmanhwa.platform.core.model.ContentIdentityTest`: `8/8`
  - `com.booksmanhwa.platform.core.common.CoreCommonTest`: `7/7`
  - `com.booksmanhwa.platform.database.mapper.EntityMappersTest`: `4/4`
  - `com.booksmanhwa.platform.ui.AppUiStateTest`: `2/2`
  - `com.booksmanhwa.platform.ui.AppViewModelTest`: `4/4`
- **Local APK Assembly:** `:app:assembleDebug` succeeded (`app/build/outputs/apk/debug/app-debug.apk`, `21,526,006` bytes).
- **Local Android Lint:** `:app:lintDebug` passed with `0` errors (`20` warnings: `18` newer-version hints + `2` minSdk notices for `localeConfig` and `dataExtractionRules`).
- **Room Schema Export:** `database/schemas/com.booksmanhwa.platform.database.BooksManhwaDatabase/1.json` generated cleanly (`11` tables).
- **GitHub Actions History:**
  - `Docs, Schema & Secrets Hygiene Check` (`52766819357` on `main` `5b0e842`): `success` — **docs/JSON/YAML/secrets only, NOT an Android build**.
  - `Android CI (Build, Unit Tests & Lint)`: added in `.github/workflows/android-ci.yml`; inspect PR checks for live GitHub Actions result.
- **NOT Executed:** Room SQLite query/DAO/migration tests (no Robolectric/`room-testing`/emulator configured yet), Compose UI RTL instrumented tests, and device launch smoke test.

---

## 5. Pending Tasks, Blockers & Open Approvals

### External Setup Status
1. GitHub repository `https://github.com/3bclam/books-manhwa-platform` exists and is currently **`PUBLIC`** (`isPrivate: false`). **Awaiting explicit owner confirmation before changing visibility back to `PRIVATE`.**
2. Local repo `user.name` (`3bclam`) and `user.email` (`306449479+3bclam@users.noreply.github.com`) are configured locally inside the project.
3. Optional: Configure local Git Credential Manager login + `http.schannelCheckRevoke=false` (if your network blocks Windows Schannel CRL checks) for direct `git pull`/`git push`.
4. Review and merge PR from `audit/phase-1-fixes` into `main` once `Android CI` is green.

### Open ADRs (`docs/DECISIONS.md`)
- **`ADR-006`:** PDF engine choice (`readium-adapter-pdfium` 16 KB `.so` spike vs `androidx.pdf` + `PdfRenderer`).
- **`ADR-009`:** Confirm keeping manual `AppContainer` DI vs migrating to Hilt `2.61` or Koin `4.2.2`.
- **`ADR-010`:** Confirm keeping Navigation Compose `2.9.6` vs upgrading to Navigation 3 (`1.2.2`).
- **`ADR-011`:** Confirm provisional Apache License 2.0 in `LICENSE`.
- **`ADR-012`:** Confirm local backup/restore first before choosing a cloud sync backend.

### Next Phase — Phase 2 (Repository System & Secure Extension Runtime)
- Implement `:core:network` (OkHttp `5.5.1`, HTTPS-only SSRF DNS/redirect guard), `:core:security` (Ed25519 + RFC 8785 JCS + `SafeArchiveExtractor` + HTML sanitizer), `:repository`, `:extensions:api`, and `:extensions:runtime` (`quickjs-kt` sandbox + declarative pipeline + permission-escalation update block + 16 KB ELF alignment check).
- Wire remote manifest fetching, signature verification, and repository health checks into `RepositoriesScreen` and `ExtensionsScreen`.

---

## 6. Known Issues & Limitations

- `RepositoriesScreen` registers HTTPS-validated local `RepositoryEntity` rows only; remote index sync, Ed25519 verification, and extension install/update arrive in Phase 2.
- `DiscoverScreen` records/filters local search history and filter chips only; online extension search arrives in Phases 2–3.
- `DownloadsScreen` displays real storage stats and Room queue filters; WorkManager download execution arrives in Phase 6.
- No emulator/instrumented tests executed yet (JVM unit tests + static lint + APK build only).
- `compose-bom:2026.11.01` requires `compileSdk 37`; local SDK provides `android-35` and `android-36`, so Phase 1 pins `compose-bom:2025.12.00`.

---

## 7. Dependencies & Security Considerations

- **Runtime Hygiene:** Zero telemetry SDKs, `usesCleartextTraffic="false"`, `allowBackup="false"`, `dataExtractionRules` excluding cloud/transfer backups, `local.properties` and build outputs excluded by `.gitignore`.
- **No Untrusted Code Execution:** Arbitrary `.dex` loading remains forbidden across all phases.

---

## 8. Testing Requirements & ChatGPT Review Instructions

When reviewing Phase 1, ChatGPT should audit:
1. Room schema `database/schemas/com.booksmanhwa.platform.database.BooksManhwaDatabase/1.json` (foreign keys, `chapterKey` null-safe unique indices, polymorphic `parentItemId` trade-offs).
2. `InputValidators.validateRepositoryUrl()` and `ArabicNormalizer.sanitizeSearchTokens()` edge cases in `:core:common`.
3. `MainActivity.kt` locale/RTL handling (`createConfigurationContext` + `LocaleManager` on API 33+ and `LocalLayoutDirection`).
4. Empty-state honesty & button wiring across all 5 main screens + `Repositories` / `Extensions`.
5. Readiness to start Phase 2 (`:core:network`, `:core:security`, `:repository`, `:extensions`).
