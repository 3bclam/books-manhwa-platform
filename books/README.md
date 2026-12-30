# `:books` — Books Domain & Online Text Reader

- **Phase 0 Status:** Architecture Charter Only (Planned for **Phase 3**).
- **Responsibility:** Book-specific metadata/chapter ordering, local EPUB/PDF import via Android Storage Access Framework (SAF), and the sanitized Compose online book text reader (`ChapterPayload.TextDocument`) with EN/AR typography themes and `UnifiedLocator` progress sync.
- **Allowed Dependencies:** `:core:*`, `:database`, `:extensions:api`. Must NOT depend on `:manhwa` or `:catalog`.
- **Specs:** [Project Architecture](../docs/PROJECT_ARCHITECTURE.md), [UI/UX Spec](../docs/UI_UX_SPEC.md), [Security Model](../docs/SECURITY_MODEL.md).
