# `:app` — Android Application Shell

- **Status:** **Phase 1 Implemented** (Foundation, Theme, Navigation, EN/AR RTL, Settings, Repo/Extension local config UI, Room/DataStore wiring).
- **Contents:** `BooksManhwaApplication`, `AppContainer` (manual DI per `ADR-009`), `MainActivity` (reactive EN/AR locale & RTL/LTR), `AppViewModel`, type-safe Navigation (`Home`, `Discover`, `Library`, `Downloads`, `Settings`, `Repositories`, `Extensions`), HTTPS-only `network_security_config.xml`, and `AppUiStateTest`.
- **Not Yet Implemented:** Remote repository sync / sandboxed extension runtime (Phase 2), unified remote search (Phase 3), EPUB/PDF/comics readers (Phase 4), WorkManager download workers (Phase 6).
