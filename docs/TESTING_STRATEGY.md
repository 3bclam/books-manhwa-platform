# Testing & Quality Verification Strategy — Books & Manhwa Platform

## 1. Purpose

This document establishes the testing pyramid, **actual current verification status (Phase 1)**, planned integration/security/UI test suites (Phases 2–7), and CI quality gates for **Books & Manhwa Platform**.

---

## 2. Architecture

### 2.1 Multi-Layer Testing Pyramid

1. **Pure JVM Unit Tests (Active in Phase 1):** Domain identity, Arabic/English search normalization, literal URL/filename validation, entity mapping & malformed-data fallbacks, and ViewModel state/validation behavior via in-memory fakes (`StandardTestDispatcher`).
2. **Integration, Security & Persistence Tests (Planned Phases 2–6):** Room SQLite DAO/constraint/migration tests (`MigrationTestHelper` / Robolectric), Tink encrypted DataStore round-trips, `WorkManagerTestInitHelper` download workers, OkHttp `MockWebServer` SSRF/DNS-rebinding/redirect tests, RFC 8032/8785 crypto vectors, Zip-Slip/zip-bomb tests, and QuickJS sandbox isolation tests.
3. **Instrumented & Compose UI Tests (Planned Phases 2–7):** Device/emulator launch smoke tests, multi-locale (`en` LTR / `ar` RTL), multi-theme (Light / Dark / AMOLED), large font scaling, Readium EPUB opening, PDF rendering, and tall webtoon strip memory benchmarks.

---

## 3. Interfaces

### 3.1 Implemented Phase 1 Test Suites (`25/25` Passing Locally & in Android CI)

| Module | Test Class | Count | Behavior Verified |
| :--- | :--- | ---: | :--- |
| `:core:model` | `ContentIdentityTest` | `8` | Deterministic SHA-256 hex IDs, source/type scoping, URL normalization, blank-input rejection |
| `:core:common` | `CoreCommonTest` | `7` | Arabic diacritic/tatweel/hamza normalization, FTS operator stripping, IPv4/IPv6 private & `fc*`/`fd*` DNS regression checks, safe filenames & `maxLength` |
| `:database` | `EntityMappersTest` | `4` | Entity round-trips (`Book`, `Repository`, `Extension`, `Series`, `Download`, `ReadingProgress`, `CollectionWithCount`, `SearchHistory`), corrupt JSON & unknown future enum fallbacks |
| `:app` | `AppUiStateTest` | `2` | Library & download queue state partitioning |
| `:app` | `AppViewModelTest` | `4` | Search history recording/dedup/clearing, collection validation/duplicate/delete, repo HTTPS validation & delete-block with installed extensions, download status transitions & clamped settings updates |

> **Scope Caveat:** `AppViewModelTest` tests ViewModel logic against in-memory fakes. It does **not** verify Room SQLite queries, WorkManager execution, online searching, repository manifest fetching, or extension runtime execution.

### 3.2 CI Workflows (Active)

1. **`Docs, Schema & Secrets Hygiene Check` (`.github/workflows/docs-and-schema-check.yml`):**
   - Validates required docs exist, Draft 2020-12 JSON Schemas, `.github` YAML syntax, and scans for committed private keys/keystores.
   - **Does NOT compile or test Android code.**
   - Latest runs: `main` (`c13884f`) run `52868090269` (`success`); PR `#2` (`e287e79`) run `53207937880` (`pass`, `14s`); earlier PR `#1` (`0278d60`) run `52771607845` (`pass`, `14s`).
2. **`Android CI (Build, Unit Tests & Lint)` (`.github/workflows/android-ci.yml`, added in PR `#1`):**
   - Uses `ubuntu-latest`, Temurin JDK `17`, preinstalled `sdkmanager` (`platforms;android-36`, `build-tools;36.0.0`), and Gradle `9.5.0` wrapper.
   - Runs `:core:model:test`, `:core:common:test`, `:database:testDebugUnitTest`, `:app:testDebugUnitTest`, `:app:assembleDebug`, and `:app:lintDebug`, uploading test & lint report artifacts.
   - Latest runs: `main` (`c13884f`) run `52868090166` (`success`); PR `#2` (`e287e79`) run `53207937998` (**`pass`, `3m 27s`**); earlier PR `#1` (`0278d60`) run `52771607630` (`pass`, `4m 49s`).
   - **PR `#2` CI Note:** PR `#2` targets `main` directly and passed both `Docs, Schema & Secrets Hygiene Check` (`53207937880`) and `Android CI` (`53207937998`) on `e287e79`; CI re-runs on the post-merge status-sync commit prior to merge.

### 3.3 Planned Phase 2+ Test Fixtures & Quality Gates

- **`FakeClock` & `TestDispatcherProvider`**, **`InMemoryExtensionRuntime`**, and **`MockWebServer` security fixtures** (valid/tampered manifests, DNS rebinding DNS stub, multi-hop redirects, permission-escalated updates, Zip-Slip `.bmext` archives) — detailed in [PHASE_2_IMPLEMENTATION_PLAN.md](PHASE_2_IMPLEMENTATION_PLAN.md).
- Static analyzers (`ktlintCheck`, `detekt`) and APK `16 KB` ELF alignment checks for native `.so` binaries (`quickjs-kt`, `Pdfium`).

---

## 4. Data Flow

1. Author writes module code alongside unit/contract tests on a feature branch.
2. Local verification executes relevant Gradle test tasks, `:app:assembleDebug`, and `:app:lintDebug`.
3. Opening/updating a Pull Request triggers both `Docs, Schema & Secrets Hygiene Check` and `Android CI`.
4. Exact commands, test counts, CI run IDs, and unexecuted test gaps are recorded in `docs/AI_HANDOFF.md` before requesting owner merge approval.

---

## 5. Dependencies

- **Currently Configured (Phase 1):** `junit:junit:4.13.2`, `org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2`.
- **Planned (Phases 2–6):** `com.squareup.okhttp3:mockwebserver:5.5.1`, `app.cash.turbine:turbine`, `androidx.room:room-testing`, `androidx.work:work-testing`, `androidx.compose.ui:ui-test-junit4`, `org.robolectric:robolectric` (if adopted for JVM SQLite/Compose tests), `detekt`, `ktlint`.

---

## 6. Security Considerations

Mandatory Phase 2 security suite (**planned verification — not yet executed**) before enabling any remote fetching or extensions (must never be skipped or relaxed):
- **SSRF, IANA Special-Purpose Registries, Ambient Credentials & DNS Rebinding Suite *(planned — not yet executed)*:** Grounded in the IANA IPv4 & IPv6 Special-Purpose Address Registries (RFC 6890 / RFC 8190; reviewed revision date recorded in test metadata, updated during minor releases & Phase 2/7 security audits; **default-deny** anything not confidently globally routable). Covers IPv4 special-purpose ranges (`0.0.0.0/8`, `10.0.0.0/8`, `100.64.0.0/10`, `127.0.0.0/8`, `169.254.0.0/16`, `172.16.0.0/12`, `192.0.0.0/24`, `192.0.2.0/24`, `192.88.99.0/24`, `192.168.0.0/16`, `198.18.0.0/15`, `198.51.100.0/24`, `203.0.113.0/24`, `224.0.0.0/4`, `240.0.0.0/4`, `255.255.255.255/32`), decimal/hex/octal IPv4 literals, IPv6 (`::`, `::1`, `::/96`, `::ffff:0:0/96`, `::ffff:0:0:0/96`, `64:ff9b::/96`, `64:ff9b:1::/48`, `100::/64`, Teredo `2001::/32`, `2001:2::/48`, `2001:10::/28`, `2001:20::/28`, `2001:db8::/32`, 6to4 `2002::/16`, `fc00::/7`, `fe80::/10`, `fec0::/10`, `ff00::/8`), HTTP downgrade, `file://`, pre-connect DNS/IP validation & DNS rebinding (public -> private flip & mixed records), automatic redirects disabled (`followRedirects = false`, `followSslRedirects = false`) with manual bounded redirect revalidation, `CookieJar.NO_COOKIES` / `Authenticator.NONE` / `proxyAuthenticator(Authenticator.NONE)` enforcement (no implicit auth on `401`/`407`, redirects, or retries), and credential header stripping (`Cookie`, `Cookie2`, `Authorization`, `Proxy-Authorization`) on **any** origin change (`scheme`, `host`, or `port`).
- **Low-RAM Android Memory & Concurrency Suite *(planned verification — not yet executed)*:** **Must be executed** in Phase 2+ on a **low-RAM Android profile (`2–3 GB` RAM / `isLowRamDevice()`)**, **not JVM heap measurements alone**, to record **total app PSS** (`dumpsys meminfo` / `Debug.getMemoryInfo`) and extension-related memory delta under concurrent workloads including **image/HTML parsing**, **network response buffering**, and active UI browsing. Keep `DECLARATIVE_PIPELINE` as the only default runtime (`<= 4 MiB` transient parse heap & `4 MiB` HTML cap, `onTrimMemory` cleanup); optional QuickJS remains gated (`max 1` VM, `<= 16 MiB` low-RAM JS heap cap, `16 KB` ELF alignment). No `isolatedProcess` is required per extension, and arbitrary `.dex` or external native code execution remains prohibited.
- **Archive Safety Suite:** `../` traversal, Windows `\..\` paths, symlinks, entry-count cap, and zip-bomb decompression ratio limits.
- **Crypto & Trust Suite:** RFC 8032 Ed25519 vectors, RFC 8785 JCS vectors, tampered manifest/bundle rejection, TOFU key-change blocking, cross-repo hijack rejection, and anti-rollback `versionCode` checks.
- **Sandbox & Permission Suite:** `DECLARATIVE_PIPELINE` undeclared-domain rejection, `4 MiB` HTML input cap, deferred `AUTH_USER_COOKIE` rejection in v1, permission-escalation auto-update halt, and (if optional QuickJS spike runs) infinite-loop timeout (`<= 15 s`) and heap-cap isolation.

---

## 7. Known Limitations (Honest Current Gaps)

- **No Room SQLite Runtime / Migration Tests Executed:** Foreign keys, `UNIQUE` constraints, and migrations have **not** been tested against an actual SQLite engine yet (mapper unit tests only).
- **No Emulator / Device Smoke Tests Executed:** App launch, Compose rendering, Arabic RTL mirroring, Dark/AMOLED themes, and Android 13+ `LocaleManager` behavior have **not** been verified on a device or emulator.
- **No Remote Network / Security / Sandbox Tests Executed:** `:core:network`, `:core:security`, `:repository`, and `:extensions` are not yet implemented; existing `InputValidators` checks cover literal URL strings only and do **not** perform DNS resolution or redirect revalidation.
- **No WorkManager Tests Executed:** Download cancel/retry tests only verify Room/ViewModel status updates.
- **No Low-RAM / PSS Memory Tests Executed:** Low-RAM Android profiling (`2–3 GB` RAM / `isLowRamDevice()`), total app PSS measurements (`dumpsys meminfo` / `Debug.getMemoryInfo`), and concurrent image/HTML parsing + network buffering benchmarks are **not yet executed** (planned verification for Phase 2+).
- **No `ktlint` / `detekt` Configured Yet:** Planned for Phase 2+.

---

## 8. Testing Requirements

Before any PR merges:
1. New code MUST include unit tests for business logic and boundary error states.
2. Reports MUST state exact test commands executed, total pass/fail counts, CI run IDs, and explicitly list unexecuted tests.
3. Database changes (Phase 2+) MUST include exported schema JSON and SQLite migration test coverage.
4. UI changes (Phase 2+) MUST include Compose semantic/RTL verification once instrumented/Robolectric harness is added.
