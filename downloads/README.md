# `:downloads` — Download Manager & Offline Storage

- **Phase 0 Status:** Architecture Charter Only (Planned for **Phase 6**).
- **Responsibility:** `WorkManager` (`2.12.0`) download workers, priority queue, pause/resume/retry, Wi-Fi/metered constraints, SHA-256 verification, safe archive handling (`SafeArchiveExtractor`), offline storage quota management, and local asset URI resolution for readers.
- **Allowed Dependencies:** `:core:*`, `:database`, `:extensions:api`.
- **Specs:** [Database Schema](../docs/DATABASE_SCHEMA.md), [Development Roadmap](../docs/DEVELOPMENT_ROADMAP.md).
