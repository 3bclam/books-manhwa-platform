# `:manhwa` — Manga & Manhwa Domain

- **Phase 0 Status:** Architecture Charter Only (Planned for **Phase 4**).
- **Responsibility:** Series/chapter list domain logic, multi-group scanlation filtering, reading direction defaults (`VERTICAL_STRIP` for manhwa vs `RTL` for manga vs `LTR` for comics), and chapter completion tracking.
- **Allowed Dependencies:** `:core:*`, `:database`, `:extensions:api`. Must NOT depend on `:books` or `:catalog`.
- **Specs:** [Project Architecture](../docs/PROJECT_ARCHITECTURE.md), [UI/UX Spec](../docs/UI_UX_SPEC.md).
