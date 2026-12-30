# UI/UX, Bilingual Localization, RTL/LTR & Reader Design Specification

## 1. Purpose

This document defines the Jetpack Compose Material 3 design system, Light/Dark/AMOLED themes, Arabic (`ar`) and English (`en`) localization rules, bidirectional (RTL/LTR) layout architecture, screen navigation map, and reading UX specifications for **Books & Manhwa Platform**.

---

## 2. Architecture

### 2.1 Theme System

- **Material 3 (`MaterialTheme`):** Dynamic color support (Android 12+ optional toggle) + curated default reading-friendly palette.
- **App Theme Modes:**
  - `SYSTEM` (follows OS dark mode)
  - `LIGHT` (warm paper-neutral surface `#FAF8F5` to reduce glare)
  - `DARK` (low-fatigue slate `#121316`)
  - `AMOLED_DARK` (true `#000000` background for OLED reading)
- **Independent Reader Surface Themes (EPUB & Online Text):** `LIGHT`, `SEPIA`, `DARK`, `AMOLED_DARK`.

### 2.2 Bidirectional (RTL/LTR) & Bilingual Architecture

1. **Decoupled Directionality Model (Critical Requirement):**
   - **App Chrome Direction** tracks the active UI locale (`ar` -> `LayoutDirection.Rtl`, `en` -> `LayoutDirection.Ltr`).
   - **Reader Content Direction** tracks the work's native reading direction (`LTR`, `RTL`, `VERTICAL_STRIP`) or user per-series override, wrapped inside an isolated `CompositionLocalProvider(LocalLayoutDirection provides ...)`.
2. **String & Plural Localization:**
   - Default English in `res/values/strings.xml`, Arabic in `res/values-ar/strings.xml`.
   - Use Android `<plurals>` properly (Arabic requires all 6 ICU plural categories: `zero`, `one`, `two`, `few`, `many`, `other` for chapter/page/download counts).
   - Numerals & formatting use `Locale` / `NumberFormat` cleanly without hardcoding string concatenation.
3. **Directional Iconography:**
   - Navigation arrows, reading progress bars, and list chevrons mirror automatically in RTL UI using `Icons.AutoMirrored.Filled.*`; directional page-turn tap zones in readers follow **reader direction**, not app UI locale.

### 2.3 Navigation Information Architecture

Top-level adaptive navigation (`NavigationBar` on phones `<600.dp`, `NavigationRail` on tablets/foldables `>=600.dp`) — updated per `ADR-013`:
1. **Home** — Search entry point, Categories (`Books`, `Manga`, `Manhwa`), Continue Reading, Recently Added, Recommended Books, Popular Manhwa, Recently Updated Series (honest empty states when no sources are connected).
2. **Discover** — Unified search box, persistent Search History, category chips (`All`, `Books`, `Manga`, `Manhwa`), language/sort/genre/source filters, CTA to Repositories & Extensions.
3. **Library** — `All`, `Books`, `Manga`, `Manhwa`, `Favorites`, `Reading`, `Completed`, and custom `Collections` (create/delete persisted in Room).
4. **Downloads** — `Active`, `Queued`, `Completed`, `Failed` queues, real device/app storage readout (`StatFs`), cancel/retry controls.
5. **Settings** — Appearance (`System`/`Warm Light`/`Obsidian Dark`/`AMOLED` + Dynamic Color), Language (`System`/`English`/`Arabic` with instant RTL/LTR switching), Reading defaults, **Repository Manager**, **Extension Manager**, Download settings (`Wi-Fi only`), Privacy (`Clear search history`), and About.

---

## 3. Interfaces

### 3.1 Reader Engines & User Controls

| Reader Module | Rendering Engine | Reading Modes | Reader Controls |
| :--- | :--- | :--- | :--- |
| **Online Text (`:books`)** | Compose `LazyColumn` + sanitized `AnnotatedString`/paragraphs | Continuous vertical scroll, paginated snap | Font family (Latin + Arabic Noto/IBM Plex), font size, line height, margins, TTS readiness hook, bookmark/progress |
| **EPUB (`:reader-epub`)** | Readium `EpubNavigatorFragment` embedded in Compose | Paginated (RTL/LTR) + Scroll | Readium `EpubPreferences` (font, spacing, margins, theme), TOC, in-book search, bookmarks, chapter scrubber |
| **PDF (`:reader-pdf`)** | Abstracted `PdfDocumentController` (`ADR-006`) | Continuous vertical scroll, Single-page snap, Horizontal LTR/RTL | Pinch-zoom/pan, outline/TOC, jump-to-page, optional night color-inversion filter, bookmarks |
| **Manga & Manhwa (`:reader-comics`)** | Coil 3 (`3.7.0`) + Telephoto (`0.19.0`) + Strip Slicer | **Vertical Webtoon** (zero-gap continuous strip), **Paged RTL (Manga)**, **Paged LTR (Comics)** | Preload next 3–5 pages, custom tap zones (left/center/right), brightness override, keep screen on, crop borders, double-page spread option |

### 3.2 Tall Webtoon Strip Handling (`:reader-comics`)

Because manhwa chapters frequently use ultra-tall strips (`1080 x 20000+ px`) exceeding Android's GPU `GL_MAX_TEXTURE_SIZE`:
- Downloaded/decoded tall images exceeding `2048 px` height are sliced via `BitmapRegionDecoder` (or streamed into bounded vertical tiles `<= 2048 px` high) inside `:reader-comics` and rendered in `LazyColumn` with stable keys (`"${chapterId}_${pageIndex}_${tileIndex}"`) and zero item spacing (`0.dp`).
- Single-page zoom gestures use `me.saket.telephoto:zoomable-image-coil3` (`minSdk 21`, Apache-2.0) cleanly integrated without View-interop nested scroll glitches.

---

## 4. Data Flow

1. User taps a work in Library/Discover -> `WorkDetailRoute(workId)` displays unified metadata, cover, format badges, favorite/collection toggles, and chapter list (with offline download badges).
2. Tapping a chapter or "Continue Reading" queries `ReadingProgressDao` for the latest `UnifiedLocator`, resolves `ReaderSource` (local offline file first if `downloadState == COMPLETED`, else extension stream), and opens the format-matched reader screen.
3. Readers stay immersive (hidden system bars on tap) and emit debounced `UnifiedLocator` updates back to `:database`.

---

## 5. Dependencies

- `androidx.compose.material3` (via Compose BOM `2026.11.01`)
- `androidx.navigation3:navigation3-runtime` & `navigation3-ui` (`1.2.2`, proposed `ADR-010`)
- `io.coil-kt.coil3:coil-compose` (`3.7.0`) + `me.saket.telephoto:zoomable-image-coil3` (`0.19.0`)
- `androidx.appcompat:appcompat` (`AppCompatDelegate.setApplicationLocales` for API 24–32 per-app language parity with API 33+)

---

## 6. Security Considerations

- **No Raw HTML Injection:** Online book text uses sanitized spans; Readium EPUB disables untrusted remote JS calls.
- **Permission Transparency UI:** Installing or updating an extension displays every requested domain and capability clearly in both Arabic and English before confirmation.
- **External Repository Trust Banner:** Unofficial repositories display persistent warning badges in the Extensions & Search UI.

---

## 7. Known Limitations

- **Readium Navigator Compose Interop:** Readium `3.4.0` `EpubNavigatorFragment` is Fragment-based, requiring `AndroidViewBinding` / `FragmentContainerView` hosting inside the Compose screen until pure Compose navigators mature.
- **Arabic Font Bundling Size:** Embedding high-quality Arabic + Latin variable fonts in APK increases binary size by ~1–3 MB; fonts should be subsetted or downloaded optionally where feasible.

---

## 8. Testing Requirements

1. **Bilingual & RTL Layout Tests:** Every screen in `:app`, `:catalog`, `:books`, `:manhwa`, `:downloads`, and `:repository` must pass Compose UI tests in both `en` (LTR) and `ar` (RTL) locales plus `fontScale = 1.5f` without text clipping or overlapping controls.
2. **Reader Direction Independence Tests:** Verify Arabic UI + LTR comic/PDF and English UI + RTL manga render correct page-turn arrows and swipe directions.
3. **Webtoon Memory & Scroll Tests:** Instrumented benchmark reading a synthetic `1080 x 30000 px` multi-tile strip chapter without `OutOfMemoryError` or frame drops above threshold.
4. **Accessibility Checks:** Minimum `48dp` touch targets, `contentDescription` on all icon buttons, and WCAG AA contrast validation in Light, Dark, and AMOLED themes.
