# `:sync` — Offline-First Backup, Export & Sync Ports

- **Phase 0 Status:** Architecture Charter Only (Planned for **Phase 6**; cloud provider deferred per `ADR-012`).
- **Responsibility:** Portable library/progress/bookmark/repository backup export & import (`SyncProvider` port + local JSON/archive implementation first, leveraging `sync_tombstones` in `:database`). Cloud backends remain deferred until owner approval.
- **Allowed Dependencies:** `:core:*`, `:database`.
- **Specs:** [Database Schema](../docs/DATABASE_SCHEMA.md), [Decisions (`ADR-012`)](../docs/DECISIONS.md).
