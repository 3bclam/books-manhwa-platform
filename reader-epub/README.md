# `:reader-epub` — EPUB Reader Engine

- **Phase 0 Status:** Architecture Charter Only (Planned for **Phase 5**).
- **Responsibility:** Readium Kotlin Toolkit (`3.4.0`, BSD-3-Clause) integration (`readium-shared`, `readium-streamer`, `readium-navigator`), Compose wrapper around `EpubNavigatorFragment`, EPUB preferences (font, RTL/LTR, themes), TOC/in-book search, and `UnifiedLocator` serialization.
- **Allowed Dependencies:** `:core:*`, `:database`. Must NOT depend on `:extensions` or `:repository`.
- **Specs:** [Project Overview](../docs/PROJECT_OVERVIEW.md), [UI/UX Spec](../docs/UI_UX_SPEC.md), [Decisions (`ADR-005`)](../docs/DECISIONS.md).
