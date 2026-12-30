# Development Roadmap — Books & Manhwa Platform

## 1. Purpose

This roadmap breaks delivery of **Books & Manhwa Platform** into bounded, verifiable phases from Phase 0 initialization through release readiness, defining explicit entry/exit gates and ChatGPT review checkpoints.

---

## 2. Architecture

### 2.1 Phased Delivery Model

```text
Phase 0 (Architecture & Specs)
   └─[Gate: Owner ADR Approval + Private GitHub Repo + ChatGPT Review]─►
Phase 1 (Gradle Build, Core, Database, Bilingual Shell)
   └─► Phase 2 (Repository Sync + Secure QuickJS Extension Runtime)
   └─► Phase 3 (Unified Catalog, Search, Bookmarks, Online Books)
   └─► Phase 4 (Manga/Manhwa Domain & Comics Image Engine)
   └─► Phase 5 (EPUB Readium + PDF Engine Readers)
   └─► Phase 6 (WorkManager Downloads, Offline Mode, Local Backup/Sync)
   └─► Phase 7 (Official Repo Bootstrap, Security Audit, Performance & Release)
```

---

## 3. Interfaces & Phase Specifications

### Phase 0 — Project Initialization & Architecture (CURRENT)
- **Deliverables:** Repository structure, root governance docs, `official-repository/schemas/*.json`, all `docs/*.md` specifications, GitHub templates/CI schema check, `docs/AI_HANDOFF.md`, private GitHub repo initialization.
- **Exit Criteria:** All generated docs validated; open ADRs reviewed by Owner and ChatGPT; remote private repo created and pushed.

### Phase 1 — Gradle Foundation, Core, Database & Bilingual App Shell
- **Modules:** `build-logic/`, `:core/*`, `:database`, `:app`.
- **Scope:** Resolve `ADR-006`/`008`/`009`/`010`, bootstrap Gradle `9.5` + AGP `9.x` + Kotlin `2.5` + Compose BOM, implement Room schema v1 + FTS4 + DataStore + Tink encryption, bilingual `en`/`ar` RTL/LTR Material 3 theme shell, Navigation 3 skeleton, and Android Gradle CI (`android-ci.yml`).
- **Exit Criteria:** `./gradlew testDebugUnitTest lintDebug` green; APK 16 KB alignment baseline check passes; RTL + Dark/Light UI smoke tests pass.

### Phase 2 — Repository System & Sandboxed Extension Runtime
- **Modules:** `:repository`, `:extensions:api`, `:extensions:runtime`.
- **Scope:** RFC 8785 JCS + Ed25519 signature verifier, SSRF-safe `OkHttpClient`, `SafeArchiveExtractor`, repository health checker, QuickJS (`quickjs-kt`) sandbox + declarative pipeline engine + capability broker + circuit breaker + test fixture repo/mock extension.
- **Exit Criteria:** Red-team SSRF/Zip-Slip/timeout/permission-escalation tests pass 100%; mock extension executes search & chapters inside sandbox.

### Phase 3 — Unified Catalog, Favorites, Bookmarks & Online Books
- **Modules:** `:catalog`, `:books`.
- **Scope:** Cross-extension federated search + local FTS merge, unified work detail screens, favorites & collections, bookmarks, online sanitized HTML/text book reader with Arabic/English typography presets.
- **Exit Criteria:** End-to-end mocked discovery -> detail -> online read -> progress/bookmark persistence tests pass.

### Phase 4 — Manga & Manhwa Domain + Image Reader Engine
- **Modules:** `:manhwa`, `:reader-comics`.
- **Scope:** Series/chapter list sorting & scanlation group handling, Coil 3 + Telephoto reader supporting Vertical Webtoon (with `BitmapRegionDecoder` tiling), Paged RTL, and Paged LTR, preloading, and brightness/tap-zone controls.
- **Exit Criteria:** Large strip memory benchmark (`>20,000 px` height) passes without OOM; RTL/LTR/Webtoon UI tests pass.

### Phase 5 — EPUB & PDF Reader Engines
- **Modules:** `:reader-epub`, `:reader-pdf`.
- **Scope:** Local file import via Android Storage Access Framework (SAF), Readium `3.4.0` EPUB navigator + preferences + TOC/search/bookmarks, abstracted PDF engine (per Phase 1 ADR-006 spike decision) + page/outline/dark-inversion controls.
- **Exit Criteria:** Sample EN & AR RTL EPUBs and multi-page PDFs open, bookmark, search, and resume exact `UnifiedLocator` positions.

### Phase 6 — Download Manager, Offline Reading, Auto-Updates & Local Backup
- **Modules:** `:downloads`, `:sync`.
- **Scope:** `WorkManager` download queue with pause/resume/retry & Wi-Fi constraints, offline-first reader source routing, automatic extension updates (blocking silent permission expansion), and portable JSON/archive library backup & restore.
- **Exit Criteria:** Offline airplane-mode reading verification across all 4 formats; WorkManager tests & backup/restore round-trip tests pass.

### Phase 7 — Official Repository Setup, Security Hardening & Release Readiness
- **Modules:** `official-repository/`, full workspace.
- **Scope:** Official repository signing workflow (offline signing keys kept outside repo), full security & accessibility audit, Baseline Profiles & R8 shrinking verification, 16 KB page-size emulator test, ChatGPT final pre-release QA audit.
- **Exit Criteria:** Zero critical/high security findings; release APK passes R8 + 16 KB alignment + full test suite.

---

## 4. Data Flow

Each phase feeds directly into the next:
1. Implementation branch created from `main` referencing an open GitHub Issue.
2. Code + tests implemented -> Gradle & CI checks executed -> `CHANGELOG.md`, `DECISIONS.md`, and `AI_HANDOFF.md` updated.
3. Pull Request reviewed by ChatGPT and approved by Project Owner before merging to `main`.

---

## 5. Dependencies

- Phase 1 depends strictly on Owner sign-off for `ADR-006` (PDF spike plan), `ADR-008` (Room 2 vs 3), `ADR-009` (Hilt vs Koin), and `ADR-010` (Navigation 3).
- Phase 3+ depends on Phase 2's `:extensions:api` contract stability.

---

## 6. Security Considerations

- Security primitives (`:core:security`, SSRF guard, Ed25519 verification, sandbox boundaries) are built in Phases 1–2 **before** any real content extensions or readers are wired in Phases 3–5, avoiding bolted-on security later.

---

## 7. Known Limitations

- Timelines depend on resolving Phase 0 GitHub authentication and running a short Phase 1 native-library 16 KB alignment spike (`Pdfium` & `quickjs-kt`).

---

## 8. Testing Requirements

No phase is marked complete until:
1. All new code has passing automated unit/integration/UI tests per [TESTING_STRATEGY.md](TESTING_STRATEGY.md).
2. `docs/AI_HANDOFF.md` records the exact commands executed and commit hash for independent ChatGPT audit.
