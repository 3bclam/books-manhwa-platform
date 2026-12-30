# Phase 1 Independent Audit Report — Books & Manhwa Platform

> **Review Date:** 2026-12-30  
> **Repository:** `https://github.com/3bclam/books-manhwa-platform`  
> **Audited Pull Request:** PR `#1` (`audit/phase-1-fixes` commit `0278d60b1c9be760dcbdef3c566d0488db80168d` → `main` `5b0e842fd2c89d30123c99c128cd1e138929b875`)  
> **Merge Gate:** **DO NOT MERGE AUTOMATICALLY** — awaiting Project Owner approval.  
> **Phase 2 Gate:** **BLOCKED** pending Owner + ChatGPT approval of [PHASE_2_IMPLEMENTATION_PLAN.md](../PHASE_2_IMPLEMENTATION_PLAN.md).

---

## 1. Purpose

This document provides the permanent, auditable record of the independent ChatGPT Phase 1 review, the technical fixes verified in PR `#1`, the exact CI and local test evidence, every known functional limitation, and all open decisions that must be resolved before Phase 2 implementation begins.

---

## 2. Architecture & Audit Scope

Audited areas:
- Gradle Kotlin DSL build graph (`settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`, `gradle.properties`, Gradle `9.5.0` Wrapper).
- Active Phase 1 modules: `:core:model`, `:core:common`, `:core:designsystem`, `:database`, `:app`.
- Exported Room schema: `database/schemas/com.booksmanhwa.platform.database.BooksManhwaDatabase/1.json` (`11` tables, `identityHash = 75ad2212241b66466e9de352c68a2fe2`).
- CI workflows: `.github/workflows/docs-and-schema-check.yml` and `.github/workflows/android-ci.yml`.
- Repository metadata (visibility, branches, commits, PR state) and documentation consistency (`README.md`, `docs/AI_HANDOFF.md`, `CHANGELOG.md`, `docs/TESTING_STRATEGY.md`).

---

## 3. Interfaces & Findings Summary

### 3.1 Findings Resolved in PR `#1` (`audit/phase-1-fixes`)

| Finding ID | Severity | Issue Found | Resolution & Verification |
| :--- | :--- | :--- | :--- |
| `AUD-01` | High | No real Android CI workflow existed; only docs/JSON/YAML/secrets checks ran on `main`. | Added `.github/workflows/android-ci.yml` running unit tests for all active modules, `:app:assembleDebug`, and `:app:lintDebug`. Initial run `52771394586` failed because `android-actions/setup-android@v3` requested deprecated `tools` package; fixed in `0278d60` using preinstalled `sdkmanager`. Re-run `52771607630` **passed** (`4m 49s`). |
| `AUD-02` | Medium | `InputValidators.isBlockedLiteralHost` checked `fc`/`fd` prefixes without confirming an IPv6 colon (`:`), falsely rejecting public DNS domains like `fcbooks.example.org`, and did not inspect `::ffff:` IPv4-mapped IPv6 private literals. | Fixed in `InputValidators.kt` to require `:` for IPv6 checks and validate `::ffff:` suffixes via `isBlockedIpv4Literal`. Regression tests added in `CoreCommonTest`. |
| `AUD-03` | Medium | Phase 1 test suite had `12` tests; `EntityMappersTest` covered only `Book` (`1` test) and `AppUiStateTest` tested only computed data-class getters without exercising `AppViewModel`. | Expanded to **`25` real behavioral tests** (`AppViewModelTest`, expanded `EntityMappersTest` with corrupt JSON & unknown enum fallbacks, expanded `CoreCommonTest`, expanded `ContentIdentityTest`). Initial run caught an incorrect expected Arabic normalization string (`ئ -> ي`), corrected to `مانهوا رايعه`. All `25/25` pass locally and in CI. |
| `AUD-04` | Medium | `docs/AI_HANDOFF.md` contained stale `BLOCKED` text, wrong visibility (`PRIVATE` vs. live `PUBLIC`), missing remote commit SHAs, and did not separate Docs CI from Android CI. | Updated in PR `#1`; further synchronized across `README.md`, `CHANGELOG.md`, `docs/TESTING_STRATEGY.md`, and `docs/AI_HANDOFF.md` in this docs branch. |

### 3.2 Tracked Functional Limitations (Accepted for Phase 1 Foundation — Do Not Mask)

| ID | Area | Current Actual Behavior | Planned Resolution |
| :--- | :--- | :--- | :--- |
| `LIM-01` | Search | `Discover` records search queries in Room `search_history` only; **it does not search online sources.** | Phases 2–3 (`:extensions`, `:catalog`) |
| `LIM-02` | Downloads | Cancel/retry actions update `DownloadEntity.status` in Room only; **no WorkManager scheduling, cancellation, or file downloading is connected.** | Phase 6 (`:downloads`) |
| `LIM-03` | Repositories | Adding an external repository validates URL syntax and inserts a local `RepositoryEntity` row only; **no manifest fetching, schema validation, or Ed25519 verification exists.** | Phase 2 (`:core:network`, `:core:security`, `:repository`) |
| `LIM-04` | Extensions | **Extension installation, sandboxing, and execution are not implemented.** `ExtensionsScreen` renders the Room empty state and security policy banner only. | Phase 2 (`:extensions:api`, `:extensions:runtime`) |
| `LIM-05` | Runtime Verification | **No Android emulator or physical device smoke tests** (nor Room SQLite DAO/migration tests or Compose RTL UI tests) have been executed yet. | Phase 2 test-harness PR + Phases 3–7 |
| `LIM-06` | SSRF Protection | `InputValidators` checks **literal URL strings only**. **DNS resolution checks (anti-DNS-rebinding) and redirect revalidation do not exist yet** and MUST ship before any remote fetching is enabled. | Phase 2 Workstream A (`:core:network`) |

### 3.3 Repository Governance & Discrepancies

- **Visibility Discrepancy (`GOV-01`, Open):** Live repository visibility on GitHub is currently **`PUBLIC`** (`isPrivate: false`), switched earlier per an explicit chat request (`"خلى المستودع عام"`). The subsequent audit states the repository is intended to remain **`PRIVATE`**. No silent change was performed; awaiting explicit Project Owner confirmation before running `gh repo edit --visibility private --accept-visibility-change-consequences`.
- **Git History Divergence (`GOV-02`, Open):** Local pre-upload `main` commits (`a881453`, `f45c85a`) differ from remote GitHub `main` (`5eabef1`, `5b0e842`) because the initial upload used the GitHub Git Data API after Windows Schannel CRL revocation failure and absent Git Credential Manager login. **Never force push.** Reconcile cleanly when configuring local Git credentials.
- **Documentation Alignment (`GOV-03`, Resolved in Docs Branch):** `README.md`, `CHANGELOG.md`, and `docs/TESTING_STRATEGY.md` previously lagged at Phase 0 descriptions; now aligned with `docs/AI_HANDOFF.md`.

---

## 4. Data Flow (Verified Phase 1 Scope)

The **only** live data flow implemented today is local-only persistence:
`Compose UI (5 destinations + Repos/Extensions sub-screens) -> AppViewModel -> RoomLibraryRepository / DataStoreSettingsRepository -> Room (books_manhwa_platform.db) & DataStore (user_settings) -> Flow -> StateFlow<AppUiState>`.
No outbound HTTP requests, repository syncs, extension invocations, reader renders, or WorkManager download jobs execute in Phase 1.

---

## 5. Dependencies & Verification Evidence

### Verified Local & CI Evidence (PR `#1`, Commit `0278d60`)
- **Local Gradle Command:** `.\gradlew.bat :core:model:test :core:common:test :database:testDebugUnitTest :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --no-daemon --console=plain` → **`BUILD SUCCESSFUL` (`3m 2s`)**.
- **Unit Tests:** **`25/25` passed** (`ContentIdentityTest 8/8`, `CoreCommonTest 7/7`, `EntityMappersTest 4/4`, `AppUiStateTest 2/2`, `AppViewModelTest 4/4`).
- **Debug APK (local, gitignored):** `app/build/outputs/apk/debug/app-debug.apk` (`21,526,006` bytes).
- **Android Lint:** **`0` errors**, `20` warnings (`18` newer-version hints + `2` minSdk notices for `localeConfig` API 33+ and `dataExtractionRules` API 31+).
- **GitHub Actions (PR `#1`):**
  - `Android CI (Build, Unit Tests & Lint)` (`52771607630`): **`pass` (`4m 49s`)**
  - `Docs, Schema & Secrets Hygiene Check` (`52771607845`): **`pass` (`14s`)** *(docs/JSON/YAML/secrets only — NOT an Android build)*

---

## 6. Security Considerations

- Verified clean: `usesCleartextTraffic="false"`, `allowBackup="false"`, `dataExtractionRules` excluding cloud/transfer backups, zero telemetry SDKs, zero `.dex` loading code, zero committed keystores/private keys/`local.properties`, and `InputValidators` regression fix verified.
- Mandatory pre-remote gate: **No outbound HTTP fetching may be wired until `:core:network` implements DNS resolution IP checks (blocking DNS rebinding) and per-hop redirect revalidation (`LIM-06`).**

---

## 7. Known Limitations

See Section 3.2 (`LIM-01` through `LIM-06`) and Section 3.3 (`GOV-01`, `GOV-02`). Additionally, `compose-bom:2026.11.01` requires `compileSdk 37`; the build currently pins `compose-bom:2025.12.00` for `compileSdk = 36` (`ADR-013`).

---

## 8. Testing Requirements & Phase 1 Exit Checklist

- [x] Real Android CI workflow passing on PR `#1` (`52771607630`).
- [x] Behavioral unit tests passing (`25/25`).
- [x] `README.md`, `AI_HANDOFF.md`, `CHANGELOG.md`, and `TESTING_STRATEGY.md` aligned.
- [x] Phase 1 Audit Report and Phase 2 Implementation Plan committed on a review branch.
- [ ] **Owner Action:** Confirm repository visibility (`PUBLIC` vs. returning to `PRIVATE`).
- [ ] **Owner Action:** Approve and merge PR `#1` (`audit/phase-1-fixes`) and the stacked docs PR.
- [ ] **Owner + ChatGPT Action:** Approve [PHASE_2_IMPLEMENTATION_PLAN.md](../PHASE_2_IMPLEMENTATION_PLAN.md) and resolve blocking ADRs before starting Phase 2.
