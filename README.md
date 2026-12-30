# Books & Manhwa Platform

> **Project Phase:** **Phase 1 — Foundation Complete (PR `#1` open; awaiting owner merge approval)**  
> **Phase 2 Status:** **Planned only — NOT implemented** (awaits owner + ChatGPT sign-off on [Phase 2 Technical Implementation Plan](docs/PHASE_2_IMPLEMENTATION_PLAN.md))  
> **Target Platform:** Android (`minSdk = 24`, `compileSdk = 36`, `targetSdk = 36`)  
> **Repository Visibility (Verified Live):** `PUBLIC` (`isPrivate: false`) — *discrepancy noted; awaiting explicit owner confirmation before changing back to `PRIVATE`*

A modular, offline-capable Android reading platform for **online books, EPUB, PDF, manga, and manhwa**, designed around a **capability-sandboxed, cryptographically verified extension ecosystem**.

---

## Implementation Status (Implemented vs. Planned)

### Implemented in Phase 1 (`:core:model`, `:core:common`, `:core:designsystem`, `:database`, `:app`)
- Gradle Kotlin DSL + Gradle `9.5.0` Wrapper (`AGP 9.1.1`, built-in Kotlin `2.4.20`, `KSP 2.3.6`).
- Pure Kotlin domain models, `ContentIdentity`, `ArabicNormalizer`, and literal URL/filename validators (`InputValidators` with `fc*`/`fd*` DNS fix in PR `#1`).
- Editorial Material 3 theme (`Warm Light`, `Obsidian Dark`, `AMOLED Black`, Android 12+ dynamic color).
- Room `2.8.5` schema v1 (`11` normalized tables exported to `database/schemas/.../1.json`) and DataStore `1.2.1` preferences.
- Adaptive `NavigationBar` / `NavigationRail` shell with **5 destinations** (`Home`, `Discover`, `Library`, `Downloads`, `Settings`) plus `Repositories` and `Extensions` sub-screens.
- Bilingual **Arabic (`ar` RTL)** and **English (`en` LTR)** resources (including all 6 Arabic plural categories) with reactive in-app switching.
- Real Android CI workflow (`.github/workflows/android-ci.yml` on PR `#1`) running unit tests (`25/25` passing), `:app:assembleDebug`, and `:app:lintDebug` (`0` errors).

### Planned / Not Yet Implemented (Phases 2–7)
- **Not functional yet — do not assume implemented:**
  - **Online search:** `Discover` currently records search history locally in Room; **it does not search online sources.**
  - **Downloads:** `Downloads` displays storage stats (`StatFs`) and updates Room status on cancel/retry only; **no WorkManager scheduling, cancellation, or file downloading is connected.**
  - **Repository verification:** `Repositories` stores HTTPS-validated URLs locally in Room only; **no manifest fetching, schema validation, or Ed25519 signature verification exists.**
  - **Extensions:** **No extension installation, sandbox runtime, or execution exists.**
  - **Reader engines:** EPUB (`Readium`), PDF, manga/manhwa image reader, and online text reader are **not implemented**.
  - **Device/emulator verification:** No Android emulator/device smoke tests, Room SQLite DAO/migration tests, or Compose RTL UI instrumented tests have been executed.
  - **Network SSRF hardening:** Full DNS resolution checks and redirect revalidation (`:core:network`) must be built **before** any remote fetching is enabled (Phase 2).

---

## Collaboration Model

This repository is the shared engineering source of truth for:

1. **Project Owner** — Final product, visibility, licensing, security, and architectural approvals (including PR merges).
2. **Google Antigravity** — Implementation, tooling, build verification, and execution.
3. **ChatGPT** — Independent architecture review, code review, QA planning, and verification.

See [docs/AI_HANDOFF.md](docs/AI_HANDOFF.md), [docs/audits/PHASE_1_AUDIT_REPORT.md](docs/audits/PHASE_1_AUDIT_REPORT.md), and [CONTRIBUTING.md](CONTRIBUTING.md).

---

## Technology Baseline (Active Phase 1 vs. Candidate Future Phases)

| Layer | Library / Tool | Version | License | Status |
| :--- | :--- | :--- | :--- | :--- |
| Build Toolchain | AGP / Gradle / JDK | AGP `9.1.1` / Gradle `9.5.0` / JDK `17` | Apache-2.0 | **Active (Phase 1)** |
| Language & UI | Kotlin + Compose BOM | Kotlin `2.4.20` / BOM `2025.12.00` (`material3 1.4.0`) | Apache-2.0 | **Active (Phase 1)** — pinned for `compileSdk 36` |
| Navigation | Navigation Compose | `2.9.6` (type-safe `@Serializable`) | Apache-2.0 | **Active (Phase 1 safe default, `ADR-010`)** |
| Persistence | Room + KSP + DataStore | Room `2.8.5` / KSP `2.3.6` / DataStore `1.2.1` | Apache-2.0 | **Active (Phase 1, `ADR-008`)** |
| DI | Manual `AppContainer` | — | — | **Active (Phase 1 safe default, `ADR-009`)** |
| Background | WorkManager | `2.12.0` (dependency declared; workers pending Phase 6) | Apache-2.0 | **Declared only (Phase 6)** |
| Networking | OkHttp + MockWebServer | `5.5.1` | Apache-2.0 | **Planned (Phase 2)** |
| Crypto / Security | Google Tink + Jsoup | Tink (Apache-2.0) / Jsoup (MIT) | Apache-2.0 / MIT | **Planned (Phase 2)** |
| Extension Sandbox | `quickjs-kt` (+ Declarative JSON) | `1.1.3` / `1.1.4` | Apache-2.0 + MIT | **Planned (Phase 2 spike, `ADR-003`)** |
| Images & Zoom | Coil 3 + Telephoto | `3.7.0` / `0.19.0` | Apache-2.0 | **Planned (Phase 4)** |
| EPUB Engine | Readium Kotlin Toolkit | `3.4.0` | BSD-3-Clause | **Planned (Phase 4/5, `ADR-005`)** |
| PDF Engine | Readium PDFium / `androidx.pdf` + `PdfRenderer` | `3.4.0` / `1.0.0-beta01` | BSD-3 / Apache-2.0 | **Planned (Spike needed, `ADR-006`)** |

> **Note:** `compose-bom:2026.11.01` requires `compileSdk 37`; the current build targets `compileSdk = 36` (`ADR-013`).

---

## Repository Structure

```text
Books-Manhwa-Platform/
├── README.md
├── LICENSE
├── CONTRIBUTING.md
├── CHANGELOG.md
├── .gitignore
├── .gitattributes
├── settings.gradle.kts / build.gradle.kts / gradle.properties / gradlew(.bat)
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
├── .github/
│   ├── ISSUE_TEMPLATE/
│   ├── pull_request_template.md
│   └── workflows/
│       ├── docs-and-schema-check.yml   # Docs, JSON schemas, YAML & secret scan
│       └── android-ci.yml              # Unit tests, assembleDebug & lintDebug (PR #1)
├── docs/
│   ├── PROJECT_OVERVIEW.md
│   ├── PROJECT_ARCHITECTURE.md
│   ├── DATABASE_SCHEMA.md
│   ├── EXTENSION_API_SPEC.md
│   ├── REPOSITORY_SPEC.md
│   ├── SECURITY_MODEL.md
│   ├── UI_UX_SPEC.md
│   ├── DEVELOPMENT_ROADMAP.md
│   ├── TESTING_STRATEGY.md
│   ├── DECISIONS.md
│   ├── AI_HANDOFF.md
│   ├── PHASE_2_IMPLEMENTATION_PLAN.md
│   └── audits/
│       └── PHASE_1_AUDIT_REPORT.md
├── app/                     # Active (Phase 1): shell, navigation, 5 screens, EN/AR
├── core/                    # Active (Phase 1): model, common, designsystem (network/security Phase 2)
├── database/                # Active (Phase 1): Room v1 (11 tables), DAOs, DataStore
├── repository/              # Charter only (Phase 2)
├── extensions/              # Charter only (Phase 2)
├── catalog/                 # Charter only (Phase 3)
├── books/                   # Charter only (Phase 3)
├── manhwa/                  # Charter only (Phase 4)
├── reader-epub/             # Charter only (Phase 4/5)
├── reader-pdf/              # Charter only (Phase 4/5)
├── reader-comics/           # Charter only (Phase 4/5)
├── downloads/               # Charter only (Phase 6)
├── sync/                    # Charter only (Phase 6)
└── official-repository/     # Schemas only (no bundles or private keys)
```

---

## Documentation Index

| Document | Scope |
| :--- | :--- |
| [AI Handoff](docs/AI_HANDOFF.md) | Live status, commits, CI checks, limitations, review checklist |
| [Phase 1 Audit Report](docs/audits/PHASE_1_AUDIT_REPORT.md) | Independent review record, PR `#1` fixes, limitations, exit gate |
| [Phase 2 Implementation Plan](docs/PHASE_2_IMPLEMENTATION_PLAN.md) | Technical plan for secure HTTP, repos, Extension API, sandbox & tests |
| [Project Overview](docs/PROJECT_OVERVIEW.md) | Vision, collaborator workflow, environment & dependency matrix |
| [Project Architecture](docs/PROJECT_ARCHITECTURE.md) | Module boundaries, Clean Architecture layers, DI, RTL/LTR model |
| [Database Schema](docs/DATABASE_SCHEMA.md) | Implemented Room v1 schema (`11` tables) & future FTS/Tink plans |
| [Extension API Spec](docs/EXTENSION_API_SPEC.md) | Sandboxed runtime, `ExtensionApi` contracts, host broker, `.bmext` format |
| [Repository Spec](docs/REPOSITORY_SPEC.md) | Official & external repos, manifests, compatibility, auto-updates |
| [Security Model](docs/SECURITY_MODEL.md) | Threat model, Ed25519 trust chain, SSRF/Zip-Slip defense, isolation |
| [UI/UX Spec](docs/UI_UX_SPEC.md) | Material 3 themes, EN/AR RTL/LTR layout rules, planned reader UX |
| [Development Roadmap](docs/DEVELOPMENT_ROADMAP.md) | Phase 0 through Phase 7 execution plan & review gates |
| [Testing Strategy](docs/TESTING_STRATEGY.md) | Current Phase 1 unit tests vs. planned integration/security/UI tests |
| [Architecture Decisions](docs/DECISIONS.md) | Formal ADR log (`ADR-001` through `ADR-013`) & open decisions |

---

## License

Provisional **Apache License 2.0** (see [LICENSE](LICENSE)) pending final owner sign-off (`ADR-011`). Repository visibility is currently **`PUBLIC`** (`isPrivate: false`); awaiting explicit owner confirmation regarding switching back to **`PRIVATE`**.
