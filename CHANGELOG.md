# Changelog

All notable changes to **Books & Manhwa Platform** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html) once releases begin.

---

## [Unreleased]

### Current Status Snapshot (2027-01-02)

- **Active Phase:** Phase 1 — Foundation complete and merged into `main` (PR `#1`, commit `bdb955e` → merge `c13884f`, passing Android CI + Docs CI on `main`); PR `#2` docs alignment finalized for merge.
- **Phase 2:** Planning only (`docs/PHASE_2_IMPLEMENTATION_PLAN.md`); **not implemented** until owner and ChatGPT approve the plan.
- **GitHub Repository:** `https://github.com/3bclam/books-manhwa-platform` — **`PUBLIC`** (`isPrivate: false`, explicitly confirmed by Project Owner on 2027-01-01).
- **Not Yet Implemented:** Online search execution, WorkManager download scheduling/cancellation, repository manifest fetching/Ed25519 verification, extension install/execution, reader engines, Room SQLite DAO/migration tests, and emulator/device smoke tests.

### Added / Changed — Phase 1 Independent Review Alignment (Branch `docs/phase-1-review-and-phase-2-plan`) — 2026-12-30

- Aligned `README.md`, `docs/AI_HANDOFF.md`, `CHANGELOG.md`, and `docs/TESTING_STRATEGY.md` to report identical Phase 1 status, CI results, and functional limitations.
- Added `docs/audits/PHASE_1_AUDIT_REPORT.md` recording ChatGPT independent review findings, PR `#1` verification, and tracked limitations.
- Added `docs/PHASE_2_IMPLEMENTATION_PLAN.md` detailing Workstreams A–F (secure HTTP/SSRF core, manifest/signature verification, official & external repo management, Extension API & permission model, sandboxed runtime/broker, and security tests) plus unresolved architectural decisions. No Phase 2 code implemented.

### Fixed / Added — Phase 1 Audit Fixes (PR `#1`, Branch `audit/phase-1-fixes`, Commit `0278d60`) — 2026-12-30

- Added real Android CI workflow `.github/workflows/android-ci.yml` using preinstalled `sdkmanager` (after `android-actions/setup-android@v3` failed looking for deprecated `tools` package) running unit tests across all active modules, `:app:assembleDebug`, and `:app:lintDebug`.
- Verified PR `#1` CI checks on GitHub Actions: `android-build-test-lint` (`52771607630`, `pass` in `4m 49s`) and `validate-docs-and-schemas` (`52771607845`, `pass` in `14s`).
- Fixed `InputValidators.isBlockedLiteralHost` bug where public DNS hostnames starting with `fc`/`fd` were falsely rejected as IPv6 ULAs; added IPv4-mapped IPv6 (`::ffff:...`) private address blocking.
- Strengthened JVM unit tests from `12` to `25` (`AppViewModelTest`, expanded `EntityMappersTest`, `CoreCommonTest`, `ContentIdentityTest`), all passing locally (`25/25`, `0` failures, `0` errors).
- Reconciled `docs/AI_HANDOFF.md` with verified live repository state, commit SHAs, and CI separation.

### Added — Phase 1 (Foundation, on `main` at `5b0e842`) — 2026-12-30

- Bootstrapped Gradle Kotlin DSL (`settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`) and **Gradle `9.5.0` Wrapper**.
- Pinned `AGP 9.1.1` (built-in Kotlin), `Kotlin 2.4.20`, `KSP 2.3.6`, `compose-bom:2025.12.00` (`compileSdk = 36`), `Room 2.8.5`, `DataStore 1.2.1`, `WorkManager 2.12.0` (dependency only; no workers implemented yet), `Navigation Compose 2.9.6`, `Coroutines 1.10.2`, `Kotlinx Serialization 1.11.0` (`ADR-013`).
- Implemented `:core:model`, `:core:common`, `:core:designsystem`, `:database` (`11` Room tables exported to `database/schemas/com.booksmanhwa.platform.database.BooksManhwaDatabase/1.json`, DataStore settings), and `:app` shell (`Home`, `Discover`, `Library`, `Downloads`, `Settings`, `Repositories`, `Extensions` UI, EN/AR RTL/LTR resources, Warm Light/Obsidian Dark/AMOLED themes).
- Updated `docs/DECISIONS.md` (`ADR-008`–`ADR-010`, `ADR-013`), `docs/DATABASE_SCHEMA.md`, `docs/UI_UX_SPEC.md`, and module READMEs.

### Added — Phase 0 (Initialization & Architecture, on `main` at `5b0e842`) — 2026-12-30

- Created workspace structure, module charters, root governance files (`README.md`, `LICENSE` provisional Apache-2.0, `CONTRIBUTING.md`, `CHANGELOG.md`, `.gitignore`, `.gitattributes`), `docs/*.md` specification suite, `official-repository/schemas/*.json`, `.github/ISSUE_TEMPLATE/`, `.github/pull_request_template.md`, and `.github/workflows/docs-and-schema-check.yml`.

### Pending / Open Decisions

- PR `#1` (`audit/phase-1-fixes`) merged into `main` (`c13884f`, 2026-12-31). PR `#2` (`docs/phase-1-review-and-phase-2-plan`) updated for post-merge accuracy and CI verified green prior to merge (`2027-01-02`).
- Repository visibility (`GOV-01`): confirmed **`PUBLIC`** by Project Owner (`2027-01-01`).
- Owner + ChatGPT approval of [Phase 2 Technical Implementation Plan](docs/PHASE_2_IMPLEMENTATION_PLAN.md) before writing Phase 2 code.
- Open ADRs: `ADR-003`, `ADR-004`, `ADR-006`, `ADR-009`, `ADR-010`, `ADR-011`, `ADR-012` (see `docs/DECISIONS.md` and `docs/PHASE_2_IMPLEMENTATION_PLAN.md`).
