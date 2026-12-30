# Books & Manhwa Platform

> **Project Phase:** Phase 0 — Initialization, Architecture, and Specification  
> **Application Code Status:** Not yet implemented (Phase 1 awaits architecture review and owner sign-off)  
> **Target Platform:** Android (`minSdk = 24`, `compileSdk = 36`, `targetSdk = 36`)

A modular, offline-capable Android reading platform for **online books, EPUB, PDF, manga, and manhwa**, powered by a **capability-sandboxed, cryptographically verified extension ecosystem**.

---

## Core Capabilities (Planned)

- **Multi-Format Reading:**
  - **EPUB Books:** Reflowable and fixed-layout EPUB via Readium Kotlin Toolkit (`3.4.0`).
  - **PDF Books:** Paginated/continuous PDF reading via abstracted PDF engine (`readium-adapter-pdfium` vs `androidx.pdf` + `PdfRenderer` pending Phase 1 verification).
  - **Manga & Manhwa:** Dedicated image reader built on Coil 3 (`3.7.0`), Telephoto (`0.19.0`), and tiled strip decoding supporting RTL manga, LTR comics, and continuous vertical webtoon strips.
  - **Online Books:** Clean chaptered text/HTML reading with typography and theme controls.
- **Unified Library & Discovery:**
  - Cross-source unified search, work/series detail screens, favorites, custom collections, bookmarks, and per-format reading progress tracking.
- **Offline & Background Jobs:**
  - WorkManager-backed download queue, offline bundle playback, local library FTS search, and automated extension update checks.
- **Independent Extension Ecosystem:**
  - Official repository + user-added external repositories.
  - Ed25519 signature verification, version compatibility checks, repository health probes, per-extension permission declarations, and isolated runtime execution (no arbitrary `.dex` loading).
- **Internationalization & Accessibility:**
  - First-class **Arabic (`ar`)** and **English (`en`)** localization.
  - Independent UI layout direction (**RTL/LTR mirroring**) decoupled from content reading direction.
  - Material 3 Light, Dark, and reading-surface themes.

---

## Collaboration Model

This repository is the shared engineering source of truth for:

1. **Project Owner** — Final product, licensing, security, and architectural approvals.
2. **Google Antigravity** — Implementation, tooling, build verification, and execution.
3. **ChatGPT** — Independent architecture review, code review, QA planning, and verification.

See [docs/AI_HANDOFF.md](docs/AI_HANDOFF.md) and [CONTRIBUTING.md](CONTRIBUTING.md) for collaboration rules and review workflows.

---

## Verified Technology Baseline

| Layer | Candidate / Choice | Verified Version | License | Min SDK | Status |
| :--- | :--- | :--- | :--- | :--- | :--- |
| Language & UI | Kotlin + Jetpack Compose | Kotlin `2.5.x` / Compose BOM `2026.11.01` | Apache-2.0 | 21+ | Baseline |
| Build Toolchain | AGP + Gradle + JDK | AGP `9.1+` / Gradle `9.5.0` / JDK `17` | Apache-2.0 | — | Baseline |
| Navigation | Jetpack Navigation 3 | `1.2.2` | Apache-2.0 | 24 | Proposed (ADR-010) |
| Persistence | Room + DataStore | Room `2.8.5` (or `3.0.3`) / DataStore `1.3.0` | Apache-2.0 | 21–24 | Pending ADR-008 |
| Background | WorkManager | `2.12.0` | Apache-2.0 | 24 | Baseline |
| Networking | OkHttp | `5.5.1` | Apache-2.0 | 21+ | Baseline |
| Images & Zoom | Coil 3 + Telephoto | Coil `3.7.0` / Telephoto `0.19.0` | Apache-2.0 | 24 / 21 | Baseline |
| EPUB Engine | Readium Kotlin Toolkit | `3.4.0` | BSD-3-Clause | 24 | Accepted (ADR-005) |
| PDF Engine | Readium PDFium / `androidx.pdf` + `PdfRenderer` | `3.4.0` / `1.0.0-beta01` | BSD-3 / Apache-2.0 | 24 / 31+ | Spike Required (ADR-006) |
| Extension Sandbox | `quickjs-kt` (+ Declarative JSON) | `1.1.3` / `1.1.4` | Apache-2.0 + MIT | 21+ | Proposed (ADR-003) |
| DI | Hilt vs Koin | Hilt `2.61` / Koin `4.2.2` | Apache-2.0 | 21+ | Needs Approval (ADR-009) |

> **Note:** Dependency compatibility and 16 KB native page-size compliance (`Pdfium`, `QuickJS`) will be verified in Phase 1 before locking production dependencies.

---

## Repository Structure

```text
Books-Manhwa-Platform/
├── README.md
├── LICENSE
├── CONTRIBUTING.md
├── CHANGELOG.md
├── .gitignore
├── .github/
│   ├── ISSUE_TEMPLATE/
│   ├── pull_request_template.md
│   └── workflows/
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
│   └── AI_HANDOFF.md
├── app/                     # Android application entry point & navigation host
├── core/                    # Shared models, design system, security, network primitives
├── database/                # Room database, FTS indices, DAOs, DataStore preferences
├── repository/              # Source repository registry, manifest sync, health checks
├── extensions/              # Extension API contracts & sandboxed capability runtime
├── catalog/                 # Unified search, discovery, work details, bookmarks
├── books/                   # Books domain & online text/novel flows
├── manhwa/                  # Manga & manhwa series/chapter domain flows
├── reader-epub/             # Readium EPUB adapter & Compose reader UI
├── reader-pdf/              # PDF engine abstraction & Compose PDF reader UI
├── reader-comics/           # Manga/manhwa image tiling & RTL/LTR/Webtoon reader UI
├── downloads/               # WorkManager download queue & offline package manager
├── sync/                    # Offline-first backup/export/import & future sync ports
└── official-repository/     # Official repository JSON schemas & index governance
```

---

## Documentation Index

| Document | Scope |
| :--- | :--- |
| [Project Overview](docs/PROJECT_OVERVIEW.md) | Vision, requirements, collaborator workflow, environment & stack matrix |
| [Project Architecture](docs/PROJECT_ARCHITECTURE.md) | Module boundaries, Clean Architecture layers, DI, Navigation 3, RTL/LTR model |
| [Database Schema](docs/DATABASE_SCHEMA.md) | Room entities, FTS4 search, DataStore schemas, migrations |
| [Extension API Spec](docs/EXTENSION_API_SPEC.md) | Sandboxed runtime, `ExtensionApi` contracts, host broker, `.bmext` bundle format |
| [Repository Spec](docs/REPOSITORY_SPEC.md) | Official & external repos, manifests, versioning, compatibility, auto-updates |
| [Security Model](docs/SECURITY_MODEL.md) | Threat model, Ed25519 trust chain, SSRF/Zip-Slip defense, content isolation |
| [UI/UX Spec](docs/UI_UX_SPEC.md) | Material 3 themes, EN/AR bilingual RTL/LTR layout rules, reader UX |
| [Development Roadmap](docs/DEVELOPMENT_ROADMAP.md) | Phase 0 through Phase 7 execution plan & ChatGPT review gates |
| [Testing Strategy](docs/TESTING_STRATEGY.md) | Unit, Room migration, WorkManager, RTL Compose UI, reader & security tests |
| [Architecture Decisions](docs/DECISIONS.md) | Formal ADR log (`ADR-001` through `ADR-012`) & open questions |
| [AI Handoff](docs/AI_HANDOFF.md) | Live status, latest commit state, pending approvals, ChatGPT review instructions |

---

## License

Provisional **Apache License 2.0** (see [LICENSE](LICENSE)) pending final owner sign-off (tracked in `ADR-011`). Repository visibility must remain **PRIVATE** unless explicitly approved by the owner.
