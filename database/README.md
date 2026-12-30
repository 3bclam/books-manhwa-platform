# `:database` — Local Persistence (Room + DataStore)

- **Status:** **Phase 1 Implemented** (`Room 2.8.5` + `KSP 2.3.6` + `DataStore 1.2.1`).
- **Implemented:** 11 normalized Room tables (`repositories`, `extensions`, `books`, `series`, `chapters`, `reading_progress`, `bookmarks`, `downloads`, `collections`, `collection_items`, `search_history`), DAOs, `EntityMappers` + unit test, `DataStoreSettingsRepository`, `RoomLibraryRepository`, and exported schema `schemas/com.booksmanhwa.platform.database.BooksManhwaDatabase/1.json`.
- **Planned (Phase 2–3+):** FTS4 search tables, Tink-encrypted DataStore for optional extension auth tokens, and explicit `Migration(1, 2)` tests.
