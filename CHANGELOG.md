# Changelog

All notable changes to **Books & Manhwa Platform** will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html) once releases begin.

---

## [Unreleased]

### Added — Phase 1 (Foundation) — 2026-12-30

- Bootstrapped Gradle Kotlin DSL (`settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`) and authentic **Gradle `9.5.0` Wrapper** (`gradlew`, `gradlew.bat`, `gradle/wrapper/*`).
- Pinned `AGP 9.1.1` (built-in Kotlin), `Kotlin 2.4.20`, `KSP 2.3.6`, `compose-bom:2025.12.00` (targeting locally installed `compileSdk = 36`), `Room 2.8.5`, `DataStore 1.2.1`, `WorkManager 2.12.0`, `Navigation Compose 2.9.6`, `Coroutines 1.10.2`, `Kotlinx Serialization 1.11.0` (`ADR-013`).
- Implemented `:core:model` (pure JVM domain models, enums, `ContentIdentity` SHA-256 scoping, `AppResult`/`AppError` + unit tests).
- Implemented `:core:common` (`DispatcherProvider`, `ArabicNormalizer` with diacritic/FTS token sanitization, `InputValidators` enforcing HTTPS-only non-private repo URLs & safe filenames + unit tests).
- Implemented `:core:designsystem` (editorial Material 3 Warm Light, Obsidian Dark, and AMOLED Black themes, typography/shapes, `EditorialSectionHeader`, `EmptyStateCard`, `StatusPill`).
- Implemented `:database` with all 10 requested normalized Room entities + `CollectionItemCrossRef` (`11` tables exported to `database/schemas/com.booksmanhwa.platform.database.BooksManhwaDatabase/1.json`), DAOs, `EntityMappers` + unit test, `DataStoreSettingsRepository`, and `RoomLibraryRepository`.
- Implemented `:app` with manual `AppContainer` DI, edge-to-edge `MainActivity` with reactive EN/AR locale & RTL/LTR mirroring, HTTPS-only `network_security_config.xml`, Android 12+ `data_extraction_rules.xml`, adaptive monochrome launcher icon, responsive `NavigationBar`/`NavigationRail`, type-safe Navigation routes for **Home, Discover, Library, Downloads, Settings**, plus **Repository Manager** and **Extension Manager** sub-screens, full English & Arabic strings (with 6 Arabic plural categories), and `AppUiStateTest`.
- Updated `docs/DECISIONS.md` (`ADR-008`–`ADR-010`, `ADR-013`), `docs/DATABASE_SCHEMA.md`, `docs/UI_UX_SPEC.md`, and module READMEs.

### Added — Phase 0 (Initialization & Architecture) — 2026-12-30

- Initialized project workspace structure at `Books-Manhwa-Platform/` with module charters (`app/`, `core/`, `database/`, `repository/`, `extensions/`, `catalog/`, `books/`, `manhwa/`, `reader-epub/`, `reader-pdf/`, `reader-comics/`, `downloads/`, `sync/`, `official-repository/`).
- Added root governance files: `README.md`, `LICENSE` (provisional Apache-2.0), `CONTRIBUTING.md`, `CHANGELOG.md`, and `.gitignore`.
- Authored core architecture and specification suite under `docs/`:
  - `PROJECT_OVERVIEW.md`
  - `PROJECT_ARCHITECTURE.md`
  - `DATABASE_SCHEMA.md`
  - `EXTENSION_API_SPEC.md`
  - `REPOSITORY_SPEC.md`
  - `SECURITY_MODEL.md`
  - `UI_UX_SPEC.md`
  - `DEVELOPMENT_ROADMAP.md`
  - `TESTING_STRATEGY.md`
  - `DECISIONS.md` (`ADR-001` through `ADR-012`)
  - `AI_HANDOFF.md`
- Added JSON Schema definitions for repository and extension manifests under `official-repository/schemas/`.
- Added `.github/ISSUE_TEMPLATE/`, `.github/pull_request_template.md`, and `.github/workflows/docs-and-schema-check.yml`.

### Pending (Phase 0 External / Phase 1 Gate)

- Owner approval of open ADRs (`ADR-006`, `ADR-008`, `ADR-009`, `ADR-010`, `ADR-011`, `ADR-012`).
- Private GitHub repository creation and initial push (pending GitHub authentication & Git author configuration).
- Independent architecture review by ChatGPT prior to Phase 1 Gradle/Kotlin implementation.
