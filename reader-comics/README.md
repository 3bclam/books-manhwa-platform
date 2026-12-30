# `:reader-comics` — Manga & Manhwa Image Reader Engine

- **Phase 0 Status:** Architecture Charter Only (Planned for **Phase 4**).
- **Responsibility:** Dedicated image reader built on Coil 3 (`3.7.0`), Telephoto (`0.19.0`), and `BitmapRegionDecoder` vertical strip slicing/tiling for oversized webtoon panels, supporting Vertical Webtoon, Paged RTL, and Paged LTR modes, page preloading, brightness override, and custom tap zones.
- **Allowed Dependencies:** `:core:*`, `:database`. Must NOT depend on `:extensions` or `:repository`.
- **Specs:** [UI/UX Spec](../docs/UI_UX_SPEC.md), [Decisions (`ADR-007`)](../docs/DECISIONS.md).
