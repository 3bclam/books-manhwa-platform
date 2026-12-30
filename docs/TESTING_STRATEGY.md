# Testing & Quality Verification Strategy — Books & Manhwa Platform

## 1. Purpose

This document establishes the testing pyramid, verification tooling, security/fuzz validation requirements, RTL/localization checks, and CI quality gates across all phases of **Books & Manhwa Platform**.

---

## 2. Architecture

### 2.1 Multi-Layer Testing Pyramid

1. **Pure JVM Unit Tests (~70%):** Domain use cases, Arabic/English search normalization, SemVer/API compatibility logic, RFC 8785 canonicalization, Ed25519 verification, SSRF IP filtering, Zip Slip path validation, QuickJS sandbox isolation (host JVM target if available or Robolectric/Android test).
2. **Integration & Persistence Tests (~20%):** Room schema migrations (`MigrationTestHelper`), FTS4 Arabic/English search queries, Tink encrypted DataStore round-trips, `WorkManagerTestInitHelper` workers, MockWebServer repository/download integration.
3. **Instrumented & Compose UI Tests (~10%):** Multi-locale (`en` LTR / `ar` RTL), multi-theme (Light / Dark / AMOLED), large font scaling, Readium EPUB opening, PDF rendering, and tall webtoon strip memory stress tests.

---

## 3. Interfaces

### 3.1 Test Fixtures & Fakes Contracts

- **`FakeClock` & `TestDispatcherProvider`:** Deterministic time and coroutine execution across download retries, debounced progress saving, and circuit-breaker cooldowns.
- **`InMemoryExtensionRuntime`:** Implements `ExtensionCatalogPort` for `:catalog`, `:books`, and `:manhwa` unit tests without spawning QuickJS VMs.
- **MockWebServer Repository Fixtures:** Signed valid `repository.json`, tampered signature fixture, permission-escalated update fixture, SSRF `302 -> 127.0.0.1` redirect fixture, and malformed `.bmext` zip-slip fixture.

### 3.2 CI Workflows

- **Phase 0 (Active):** `.github/workflows/docs-and-schema-check.yml` validates JSON syntax/schemas, YAML validity, presence of required docs, and scans against accidentally committed secret patterns.
- **Phase 1+ (Planned `android-ci.yml`):**
  - `./gradlew ktlintCheck detekt` (static analysis)
  - `./gradlew testDebugUnitTest` (unit + Room + WorkManager Robolectric tests)
  - `./gradlew assembleDebug` + `16 KB ELF alignment verification` on all packaged `.so` files
  - Instrumented UI & macrobenchmark suites run on GitHub/local emulator matrix (API 24 + API 35/36 16 KB image).

---

## 4. Data Flow

1. Developer/Antigravity writes module code alongside unit + contract tests.
2. Local verification runs all affected Gradle test tasks + lint + static checks.
3. Pull Request triggers CI pipeline -> CI results + test summary attached to PR and `docs/AI_HANDOFF.md`.
4. ChatGPT verifies test coverage gaps, edge cases, and assertion quality (no skipped or weakened tests).

---

## 5. Dependencies

- `junit` (`4.13.2` / JUnit 5 via `de.mannodermaus.android-junit5` if adopted), `kotlinx-coroutines-test`, `app.cash.turbine:turbine` (Flow testing)
- `com.squareup.okhttp3:mockwebserver` (`5.5.1`)
- `androidx.room:room-testing`, `androidx.work:work-testing`
- `androidx.compose.ui:ui-test-junit4`
- `io.mockk:mockk` (for JVM mocks alongside hand-written fakes)
- `detekt` & `ktlint` (code style and complexity enforcement)

---

## 6. Security Considerations

Mandatory security test suite (must never be skipped or relaxed):
- **SSRF Suite:** IPv4 loopback, private RFC1918, CGNAT `100.64.0.0/10`, link-local `169.254.0.0/16`, IPv6 `::1` & `fc00::/7`, HTTP cleartext downgrade, `file://`, and multi-hop redirect to private IP.
- **Archive Safety Suite:** `../` traversal, Windows `\..\` path traversal, symlink archive entries, decompression ratio zip bombs.
- **Sandbox Isolation Suite:** Infinite loop interruption within `15 s` timeout, memory exhaustion isolation, unauthorized `host.http.request` domain rejection, `AUTH_USER_COOKIE` non-leakage to JS return payload.
- **Crypto Suite:** RFC 8032 Ed25519 vectors, RFC 8785 JCS canonicalization vectors, key-rotation proof failure, and anti-rollback `versionCode` check.

---

## 7. Known Limitations

- **Emulator-Dependent Tests:** QuickJS JNI (`quickjs-kt`), Readium `EpubNavigatorFragment`, `PdfRenderer`, and `16 KB` native alignment verification require Android instrumented/emulator execution (cannot be verified purely in non-Android JVM unit tests unless desktop native libs are bundled).
- **Phase 0 Baseline:** No Gradle test suite exists yet; only static repository/schema/secret checks run in Phase 0.

---

## 8. Testing Requirements

Before any Phase 1+ PR merges:
1. New code MUST include unit tests for business logic and boundary error states.
2. UI changes MUST include Compose semantic/RTL verification for English and Arabic.
3. Database changes MUST include exported schema JSON and migration test coverage.
4. Reports MUST state exact test commands executed, total pass/fail counts, and any tests not run due to emulator unavailability.
