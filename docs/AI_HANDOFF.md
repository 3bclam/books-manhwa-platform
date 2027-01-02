# AI Collaboration Handoff — Books & Manhwa Platform

> **Purpose:** Self-contained engineering handoff enabling **ChatGPT** and the **Project Owner** to inspect and audit the project strictly from GitHub artifacts without access to prior chat transcripts.

---

## 1. Current Project Status (2027-01-02)

- **Version:** **`v0.2.0-beta1` (`versionCode = 2`)**
- **Authoritative `main` HEAD (code):** **`4a275f19f63cd7ae469125190f9a0206e76488da`** (PR `#8` merged)
- **GitHub Repository URL:** `https://github.com/3bclam/books-manhwa-platform`
- **Actual Repository Visibility (Verified Live):** **`PUBLIC`** (`isPrivate: false` — explicitly confirmed by the Project Owner on 2027-01-01).
- **Separate Private Mailbox Repo:** `3bclam/ai-command-center-mailbox` remains **`PRIVATE`** (`isPrivate: true`) and untouched.
- **Merged Pull Requests:**
  - PR `#1` (`audit/phase-1-fixes` → `c13884f`): Android CI, IPv6/Room audit fixes, dialog submission guards.
  - PR `#2` (`docs/phase-1-review-and-phase-2-plan` → `1ff686e`): Phase 1 audit report & Phase 2 implementation plan.
  - PR `#3` (`feat/core-network` → `3bbc3ad`): `:core:network` (IANA IP policy, no-cookie OkHttp factory, manual redirect executor).
  - PR `#4` (`feat/phase-2-core` → `605d756`): `:core:security`, `:extensions:api`, `:extensions:runtime`, `:repository`, APK artifact CI upload.
  - PR `#5` (`feat/downloads-and-readers` → `d0f419d`): `executeToSink`, Room `MIGRATION_1_2`, `:downloads`, `:reader-epub`, `:reader-pdf`, `:reader-comics`.
  - PR `#6` (`feat/app-integration` → `8af743e`): Full `:app` integration, `okhttp 5.3.0` / `coil 3.3.0` pin for `compileSdk 36`, `v0.2.0-beta1`.
  - PR `#7` (`fix/device-smoke-bugs` → `f28ed03`): `LocalActivityResultRegistryOwner`/`LocalOnBackPressedDispatcherOwner` crash fix, Gutendex trailing-slash timeout fix, instant Details, UI polish.
  - PR `#8` (`fix/room-singleton-and-epub-ui` → `4a275f1`): Process-wide `BooksManhwaDatabase` singleton, stacked `DetailsScreen` editions layout, `EpubBookParser` body-only sanitization & heading normalization.

---

## 2. Active Architecture & Modules

- **Toolchain:** Android-only (`minSdk = 24`, `compileSdk = 36`, `targetSdk = 36`), JDK `17`, Gradle `9.5.0`, `AGP 9.1.1`, Kotlin `2.4.20`, `KSP 2.3.6`, Compose BOM `2025.12.00`, Room `2.8.5` (schema v2), DataStore `1.2.1`, WorkManager `2.12.0`, OkHttp `5.3.0`, Coil `3.3.0`, Tink `1.24.0`, Jsoup `1.24.1`.
- **Active Modules (14):** `:core:model`, `:core:common`, `:core:designsystem`, `:core:network`, `:core:security`, `:database`, `:extensions:api`, `:extensions:runtime`, `:repository`, `:downloads`, `:reader-epub`, `:reader-pdf`, `:reader-comics`, `:app`.
- **Security Invariants Enforced:**
  - `usesCleartextTraffic="false"`, `allowBackup="false"`, zero telemetry SDKs.
  - `CookieJar.NO_COOKIES`, `Authenticator.NONE`, `proxyAuthenticator(Authenticator.NONE)` on untrusted HTTP clients.
  - Manual redirect handling with origin-change stripping of `Cookie`/`Authorization` and full DNS/IP revalidation per hop.
  - `DECLARATIVE_PIPELINE` is the only active runtime; `AUTH_USER_COOKIE` is deferred and removed from schemas; zero `.dex` / dynamic native code loading.

---

## 3. Exact Verification Evidence

### A. GitHub Actions CI
- **PR `#8` (`4bbef4c`):**
  - `Android CI (Build, Unit Tests & Lint)`: run **`53287862328`** — **`success`** (`BUILD SUCCESSFUL in 2m 21s`).
  - `Docs, Schema & Secrets Hygiene Check`: run **`53287862337`** — **`success`**.
- **Post-merge `main` (`4a275f1`):**
  - `Android CI (Build, Unit Tests & Lint)`: run **`53288283157`** — **`success`**.
  - `Docs, Schema & Secrets Hygiene Check`: run **`53288283071`** — **`success`**.
- **Unit Test XML Breakdown (Artifact `18460709221` from run `53287862328`):** **`75/75` passed** (`0` failures, `0` errors, `0` skipped):
  - `CoreCommonTest` (`8/8`), `ContentIdentityTest` (`9/9`), `BoundedRedirectExecutorTest` (`6/6`), `IpAddressPolicyTest` (`6/6`), `CoreSecurityTest` (`8/8`), `BooksManhwaDatabaseTest` (`11/11`), `EntityMappersTest` (`5/5`), `Migration1To2Test` (`1/1`), `DomainAllowlistAndCompatTest` (`3/3`), `ExtensionsRuntimeTest` (`3/3`), `CbzArchiveLoaderTest` (`2/2`), `EpubBookParserTest` (`2/2`), `RepositorySyncServiceTest` (`2/2`), `AppUiStateTest` (`3/3`), `AppViewModelTest` (`6/6`).
- **Android Lint (Artifact `18460529611` from run `53287862328`):** **`0` errors**, `41` warnings.

### B. Live Physical Device Verification (Samsung Galaxy A13 `SM_A135F`, Android 14 / API 34)
- **Tested on PR `#7` APK (`31b0823`):** EN Home & AR RTL Home, `Library` (no crash), `Settings` live EN→AR switch, live Gutendex search (`"pride"` → `Results (32)` with real covers), `Add to library` Room persistence.
- **Tested on PR `#8` APK (`4bbef4c`, CI `53287862328`, Artifact `18461651813`):**
  - Clean cold launch (`PID 31943`), live Gutendex search via `Try “pride”` (`Results (32)`).
  - `DetailsScreen` editions layout (`Plain Text Edition` single-line title, localized `Online` label, `Read` + `Download` cleanly aligned underneath).
  - Real `WorkManager` download of `Pride and Prejudice_1342.epub` (`583,157` bytes = `569.5 KB`) transitioning live to **`Completed`** in `Downloads` on the same process (`BEFORE_PID=31943`, `AFTER_PID=31943`, **no app relaunch**).
  - Offline EPUB reader opened `1 / 7` (SVG cover page skipped, no `"Cover"` duplicate, single-line normalized chapter titles in top bar & TOC, prose rendered cleanly, zero crashes).

### C. NOT Yet Verified On-Device / Remaining Backlog
1. **SAF local import picker for `.pdf` and `.cbz` files** (implemented and CBZ parser unit-tested, not exercised via Android picker on-device).
2. **Live Arabic EPUB and online HTML reading mode on-device.**
3. **External repository Ed25519 + TOFU sync** against a live signed test repository URL (unit-tested via `RepositorySyncServiceTest`).
4. **Downloads storage card (`App offline files`) auto-refresh** when a download finishes (currently updates on app launch or refresh icon tap).
5. **EPUB loading time on low-RAM `armeabi-v7a` device** — parsing the 583 KB Pride & Prejudice EPUB with Jsoup took ~6–10 seconds on the Galaxy A13; consider streaming/per-chapter lazy parsing in a future performance pass.
6. **Optional QuickJS sandbox spike (`ADR-003`), low-RAM total-PSS profiling, `:sync`, and Compose UI instrumented tests.**

---

## 4. Commit Identity & Git Transport Note

- All commits authored/committed as `3bclam <306449479+3bclam@users.noreply.github.com>`.
- Local Windows `git clone` encounters Schannel TLS errors; commits and PRs are submitted via GitHub CLI (`gh api` Git Data API) with verified blob/tree/commit SHAs.
