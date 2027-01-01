# AI Collaboration Handoff — Books & Manhwa Platform

> **Purpose:** Self-contained engineering handoff enabling **ChatGPT** and the **Project Owner** to inspect and audit the project strictly from GitHub artifacts without access to prior chat transcripts.

---

## 1. Purpose & Current Project Status

- **Current Phase:** **Phase 1 — Foundation Complete & Merged (PR `#1` merged into `main` as `c13884f` on 2026-12-31; Phase 2 planning ONLY — NO Phase 2 implementation started)**
- **Independent Review Status:** ChatGPT Phase 1 review completed — PR `#1` (`bdb955e`) passed Android CI (`52860756741`) and Docs CI (`52860756705`) and was merged into `main` (`c13884f`; post-merge `main` runs `52868090166` and `52868090269` passed).
- **Documentation Branch (PR `#2`):** `docs/phase-1-review-and-phase-2-plan` (targeting `main`) holds aligned docs, [PHASE_1_AUDIT_REPORT.md](audits/PHASE_1_AUDIT_REPORT.md), and the revised [PHASE_2_IMPLEMENTATION_PLAN.md](PHASE_2_IMPLEMENTATION_PLAN.md). Both CI workflows passed on `e287e79` (`Docs CI` `53207937880`, `Android CI` `53207937998`) and re-run on the final status-sync commit prior to owner-approved merge.
- **Local Workspace Path:** `C:\Users\ahmed\AI-Command-Center\PROJECTS\Books-Manhwa-Platform`
- **GitHub Repository URL:** `https://github.com/3bclam/books-manhwa-platform`
- **Actual Repository Visibility (Verified Live):** **`PUBLIC`** (`isPrivate: false` — explicitly confirmed by the Project Owner on 2027-01-01).
- **Authoritative GitHub Branch / Commit History:**
  - `main`: `5eabef119a61963ba2786b81de1f7f08fe7fcade` → `5b0e842fd2c89d30123c99c128cd1e138929b875` → `c13884f8758b27f73d2eb3a0d9459dd1e05b23a6` (PR `#1` merged 2026-12-31)
  - `audit/phase-1-fixes` (PR `#1`, **merged**): `41075b8` → `0278d60` → `bdb955e451662219b2eb76d7b782cc3288715d5a` (Android CI, audit fixes, IPv6 & Room DB fixes, dialog guard fix)
- **Local Git Divergence Note:** Pre-upload local `main` commits (`a881453`, `f45c85a`) differ from remote GitHub `main` (`5eabef1`, `5b0e842`) because initial upload used the GitHub Git Data API after Windows Schannel CRL failure and missing Git Credential Manager login. Never force push; reconcile cleanly once direct Git auth is configured.

---

## 2. Current Architecture, Interfaces & Data Flow

### Implemented (Phase 1 Foundation)
- **Toolchain (`ADR-013`):** Android-only (`minSdk = 24`, `compileSdk = 36`, `targetSdk = 36`), JDK `17`, Gradle `9.5.0` Wrapper, AGP `9.1.1` (built-in Kotlin), Kotlin `2.4.20`, KSP `2.3.6`, Compose BOM `2025.12.00` (`material3 1.4.0`), Navigation Compose `2.9.6`, Room `2.8.5`, DataStore `1.2.1`, Coroutines `1.10.2`, Kotlinx Serialization `1.11.0`. (`WorkManager 2.12.0` is declared as a dependency, **not yet wired to workers**.)
- **Active Modules:**
  - `:core:model` — Pure JVM domain models, enums, `ContentIdentity`, `AppResult`/`AppError`.
  - `:core:common` — Pure JVM `DispatcherProvider`, `ArabicNormalizer`, `InputValidators` (literal URL & filename validation only).
  - `:core:designsystem` — Editorial Material 3 `Warm Light`, `Obsidian Dark`, and `AMOLED Black` themes and shared components.
  - `:database` — `BooksManhwaDatabase` v1 (`11` tables exported to `database/schemas/com.booksmanhwa.platform.database.BooksManhwaDatabase/1.json`, `identityHash = 75ad2212241b66466e9de352c68a2fe2`), DAOs, `EntityMappers`, `DataStoreSettingsRepository`, `RoomLibraryRepository`.
  - `:app` — Manual `AppContainer` DI (`ADR-009`), edge-to-edge `MainActivity` (reactive EN/AR locale + RTL/LTR mirroring, Android 13+ `LocaleManager`), HTTPS-only `network_security_config.xml`, Android 12+ `data_extraction_rules.xml`, monochrome adaptive icon, responsive `NavigationBar`/`NavigationRail`, **5 main destinations** (`Home`, `Discover`, `Library`, `Downloads`, `Settings`) + `Repositories` & `Extensions` sub-screens.
- **Actual Phase 1 Data Flow:** Compose UI → `AppViewModel` → `RoomLibraryRepository` / `DataStoreSettingsRepository` → local Room DB (`books_manhwa_platform.db`) & DataStore (`user_settings`) → `Flow` → `StateFlow<AppUiState>`.

### Planned / NOT Yet Implemented (Phases 2–7)
- **Phase 2 (Plan ready, NOT started):** `:core:network` (OkHttp + DNS-rebinding/redirect SSRF defense), `:core:security` (Ed25519 + RFC 8785 JCS + `SafeArchiveExtractor` + HTML sanitizer), `:repository` (manifest fetching, signature checks, health checks), `:extensions:api`, `:extensions:runtime` (QuickJS/declarative sandbox + capability broker).
- **Phases 3–6:** `:catalog`, `:books`, `:manhwa`, `:reader-epub` (Readium), `:reader-pdf`, `:reader-comics`, `:downloads` (`WorkManager` execution), `:sync`.

---

## 3. Completed Tasks

- **Phase 0:** Docs suite, JSON schemas (`official-repository/schemas/`), `.github/` templates, `docs-and-schema-check.yml`, `.gitignore`, `.gitattributes`, `LICENSE` (provisional Apache-2.0).
- **Phase 1 (on `main` `5b0e842`):** Gradle `9.5.0` wrapper, `:core:model`, `:core:common`, `:core:designsystem`, `:database` (`11` tables), `:app` (`5` destinations, EN/AR RTL, themes, local storage/history/collection/repo CRUD UI).
- **Phase 1 Audit Fixes (PR `#1`, `0278d60`):** Real `.github/workflows/android-ci.yml`, `InputValidators` `fc*`/`fd*` DNS bug fix + `::ffff:` IPv4-mapped IPv6 blocking, unit tests upgraded from `12` to `25`, initial handoff reconciliation.
- **Independent Review Alignment (`docs/phase-1-review-and-phase-2-plan`):** Reconciled `README.md`, `AI_HANDOFF.md`, `CHANGELOG.md`, `TESTING_STRATEGY.md`; authored [PHASE_1_AUDIT_REPORT.md](audits/PHASE_1_AUDIT_REPORT.md) and [PHASE_2_IMPLEMENTATION_PLAN.md](PHASE_2_IMPLEMENTATION_PLAN.md). **Zero Phase 2 code written.**

---

## 4. Verification Results (Exact & Separated)

- **Local Gradle Verification (on `audit/phase-1-fixes`):** `.\gradlew.bat :core:model:test :core:common:test :database:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --no-daemon --console=plain` → **`BUILD SUCCESSFUL` (`3m 2s`)**.
  - **Unit Tests:** **`25/25` passed** (`ContentIdentityTest 8/8`, `CoreCommonTest 7/7`, `EntityMappersTest 4/4`, `AppUiStateTest 2/2`, `AppViewModelTest 4/4`).
  - **Debug APK (local, gitignored):** `app/build/outputs/apk/debug/app-debug.apk` (`21,526,006` bytes).
  - **Lint:** `0` errors, `20` warnings (`18` newer-version hints + `2` minSdk notices).
- **GitHub Actions on PR `#1` (initial audit `0278d60`; final merge `c13884f` passed `52868090166` Android CI + `52868090269` Docs CI):**
  - `Android CI (Build, Unit Tests & Lint)` (`52771607630`): **`pass` (`4m 49s`)**.
  - `Docs, Schema & Secrets Hygiene Check` (`52771607845`): **`pass` (`14s`)** — *docs/JSON/YAML/secrets ONLY, NOT an Android build*.
- **NOT Executed:** Room SQLite DAO/constraint/migration tests, WorkManager worker tests, Compose UI RTL instrumented tests, device/emulator smoke tests, network SSRF/DNS-rebinding tests, and crypto/sandbox tests.

---

## 5. Known Functional Limitations (Tracked from Independent Review)

1. **Search is local-history only:** `Discover` records queries in Room; it **does not search online sources**.
2. **Downloads are DB-status only:** Cancel/retry update `DownloadEntity.status` in Room only; **no WorkManager scheduling, cancellation, or file downloading is connected**.
3. **Repositories are local URL records only:** Adding an external repository validates URL syntax and stores the URL in Room; **no manifest fetching, schema validation, or Ed25519 verification exists**.
4. **Extensions are unimplemented:** Extension installation, signature checking, sandboxing, and execution **do not exist**.
5. **No emulator/device smoke tests executed:** Runtime launch, Compose rendering, RTL mirroring, and `LocaleManager` behavior are unverified on Android hardware/emulators.
6. **Incomplete SSRF defense:** `InputValidators` checks literal strings only; **DNS resolution checks (anti-DNS-rebinding) and redirect revalidation MUST be implemented in `:core:network` before remote fetching is enabled.**

---

## 6. Confirmed Decisions vs. Unresolved ADRs & Pending Approvals

### Confirmed / Baseline Decisions
- **`ADR-001` (Confirmed):** Android-only, Kotlin, Jetpack Compose, Modular Clean Architecture.
- **`ADR-005` (Accepted baseline):** Readium Kotlin Toolkit `3.4.0` for EPUB (Phase 4/5).
- **`ADR-013` (Accepted Phase 1 baseline):** 5 main destinations (`Home`, `Discover`, `Library`, `Downloads`, `Settings`), split `BookEntity`/`SeriesEntity`, `compose-bom:2025.12.00` pinned for `compileSdk 36`.
- **PR `#2` Review Directives (Confirmed):** `DECLARATIVE_PIPELINE` is the only default/first shippable runtime; QuickJS is optional and gated by low-RAM total-PSS/stability/16 KB checks on an Android low-RAM profile (including image/HTML parsing and response buffering); no mandatory `isolatedProcess` per extension; `AUTH_USER_COOKIE` is deferred from v1; untrusted HTTP clients enforce `CookieJar.NO_COOKIES`, `Authenticator.NONE`, and `proxyAuthenticator(Authenticator.NONE)` with zero implicit credentials on redirects or retries; redirect credential stripping on any origin change (scheme, host, port); IANA-anchored default-deny non-global-unicast/special-purpose IPv4/IPv6 + transition policy with documented registry review cadence.

### Pending Approvals & Unresolved ADRs ([DECISIONS.md](DECISIONS.md))
1. **Merge Status:** PR `#1` merged into `main` (`c13884f`, 2026-12-31). PR `#2` updated and owner-approved to merge into `main` once re-run CI passes (`2027-01-02`).
2. **Repository Visibility (`GOV-01`):** Resolved — confirmed **`PUBLIC`** (`isPrivate: false`) by Project Owner on `2027-01-01`.
3. **Phase 2 Plan Approval:** Owner + ChatGPT approval of revised [PHASE_2_IMPLEMENTATION_PLAN.md](PHASE_2_IMPLEMENTATION_PLAN.md) before any Phase 2 code starts.
4. **Unresolved ADRs & Decisions:**
   - `ADR-003` — Formalize low-RAM PSS thresholds for optional QuickJS spike and `Chicory`/`Endive` Wasm contingency.
   - `ADR-004` — Finalize Ed25519 + RFC 8785 JCS + Tink trust chain & TOFU key rotation policy.
   - `OFF-KEY` — Official repository hosting URL & offline Ed25519 signing-key custody process.
   - `TEST-SQL` — Confirm `Robolectric` + `androidx.room:room-testing` in CI vs. emulator-only SQLite tests.
   - `ADR-006` — PDF engine (`readium-adapter-pdfium` 16 KB spike vs. `androidx.pdf` + `PdfRenderer`, Phase 4/5).
   - `ADR-009` — Keep manual `AppContainer` DI vs. migrate to Hilt `2.61` or Koin `4.2.2`.
   - `ADR-010` — Keep Navigation Compose `2.9.6` vs. migrate to Navigation 3 (`1.2.2`).
   - `ADR-011` — Final license choice (provisional Apache-2.0 in `LICENSE`).
   - `ADR-012` — Local backup/restore first vs. specific cloud sync provider (Phase 6).

---

## 7. Dependencies & Security Considerations

- Zero telemetry SDKs; `usesCleartextTraffic="false"`; `allowBackup="false"`; `dataExtractionRules` excludes cloud/device backups; `local.properties`, keystores, and build outputs excluded by `.gitignore`.
- Non-negotiable invariant: **never load arbitrary `.dex` code**, never grant unrestricted network/filesystem access to extensions, and never add fake search results or placeholder downloads.

---

## 8. Testing Requirements & ChatGPT Review Instructions

For the next review gate, ChatGPT should review:
1. Consistency across `README.md`, `docs/AI_HANDOFF.md`, `CHANGELOG.md`, and `docs/TESTING_STRATEGY.md`.
2. Completeness and accuracy of [PHASE_1_AUDIT_REPORT.md](audits/PHASE_1_AUDIT_REPORT.md).
3. Security rigor, DNS-rebinding/redirect handling, module boundaries, PR slicing (`PR-2A`..`PR-2F`), and test matrix in [PHASE_2_IMPLEMENTATION_PLAN.md](PHASE_2_IMPLEMENTATION_PLAN.md).
4. Explicit sign-off on unresolved ADRs (`ADR-003`, `ADR-004`, `ADR-009`, `ADR-010`, `ADR-011`) and official repository key custody before Phase 2 starts.
