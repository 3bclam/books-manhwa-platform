# `:reader-pdf` — PDF Reader Engine

- **Phase 0 Status:** Architecture Charter Only (Planned for **Phase 5**; Phase 1 alignment spike required per `ADR-006`).
- **Responsibility:** `PdfDocumentController` abstraction and Compose PDF reader UI supporting continuous scroll, single-page snap, zoom/pan, outline/bookmarks, and optional night color inversion. Evaluates `readium-adapter-pdfium` (`3.4.0`, pending 16 KB `.so` check) vs `androidx.pdf` (`1.0.0-beta01`, API 31+) + platform `PdfRenderer`.
- **Allowed Dependencies:** `:core:*`, `:database`. Must NOT depend on `:extensions` or `:repository`.
- **Specs:** [Decisions (`ADR-006`)](../docs/DECISIONS.md), [UI/UX Spec](../docs/UI_UX_SPEC.md).
