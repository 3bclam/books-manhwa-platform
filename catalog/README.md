# `:catalog` — Unified Search, Discovery & Work Details

- **Phase 0 Status:** Architecture Charter Only (Planned for **Phase 3**).
- **Responsibility:** Unified local + cross-extension search orchestrator, format filtering (`BOOK_TEXT`, `BOOK_EPUB`, `BOOK_PDF`, `MANGA`, `MANHWA`), work/series detail coordination, library shelf management, favorites, collections, and bookmarks UI.
- **Allowed Dependencies:** `:core:*`, `:database`, `:extensions:api`. Must NOT depend directly on `:books`, `:manhwa`, or `:reader-*`.
- **Specs:** [Project Architecture](../docs/PROJECT_ARCHITECTURE.md), [UI/UX Spec](../docs/UI_UX_SPEC.md).
