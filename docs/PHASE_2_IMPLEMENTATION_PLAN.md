# Phase 2 Technical Implementation Plan — Repository System & Secure Extension Runtime

> **Status:** **PLAN ONLY — NOT APPROVED / NOT IMPLEMENTED**  
> **Gate:** Zero Phase 2 source code may be written until the **Project Owner** and **ChatGPT** approve this plan and resolve the blocking decisions in Section 8.  
> **Pre-requisites:** PR `#1` (`audit/phase-1-fixes`) reviewed and merged into `main`.

---

## 1. Purpose

This document defines the exact module design, public interfaces, security controls, data flow, dependency choices, database compatibility strategy, PR slicing, and verification test matrix for **Phase 2: Secure Networking, Repository Verification, Official/External Repository Management, Extension API, and Sandboxed Extension Runtime**.

---

## 2. Architecture & Workstreams (A–F)

### Module Additions (Preserving All Existing Phase 1 Code)

```text
:core:model        (existing — add manifest/capability/health DTOs only if shared)
:core:common       (existing — keep InputValidators & ArabicNormalizer intact)
:core:network      (NEW, Android Library — Workstream A)
:core:security     (NEW, pure JVM or Android Library w/ Tink — Workstream B)
:repository        (NEW, Android Library — Workstreams B & C)
:extensions:api    (NEW, pure Kotlin/JVM, ZERO android.* imports — Workstream D)
:extensions:runtime(NEW, Android Library — Workstream E)
:database          (existing — additive non-destructive Room migration only if needed!)
:app               (existing — wire Repository/Extension UI & AppContainer only in final PR)
```

Strict boundary invariants:
- `:extensions:api` has **zero** `android.*`, OkHttp, QuickJS, or Room imports.
- Readers (`:reader-*`) and UI never talk to OkHttp directly for extension traffic; every extension request traverses `HostCapabilityBroker` -> `:core:network`.
- Arbitrary `.dex` loading (`DexClassLoader`, `InMemoryDexClassLoader`, reflection over downloaded jars) is **strictly forbidden**.

---

### Workstream A — Network Core & Secure HTTP Client (`:core:network`)

**Goal:** Build a single hardened `OkHttp` (`5.5.1`) transport layer **before** any repository fetch or extension request is enabled (`LIM-06`).

**Components:**
1. **`IpAddressPolicy` (pure JVM testable):**
   - Inspects every `java.net.InetAddress` (IPv4 & IPv6) and blocks:
     - Loopback (`127.0.0.0/8`, `::1`), unspecified (`0.0.0.0/8`, `::`), multicast (`224.0.0.0/4`, `ff00::/8`).
     - Private RFC1918 (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`).
     - Link-local (`169.254.0.0/16`, `fe80::/10`) — blocks cloud/device metadata endpoints.
     - CGNAT (`100.64.0.0/10`), documentation/test nets if appropriate (`192.0.2.0/24`), benchmarking (`198.18.0.0/15`).
     - IPv6 ULA (`fc00::/7`), site-local (`fec0::/10`), and **IPv4-mapped IPv6 (`::ffff:x.y.z.w`)** unpacked and checked against the IPv4 rules.
2. **`SsrfSafeDns(delegate: Dns, policy: IpAddressPolicy)`:**
   - Resolves hostname **once** per connect attempt.
   - Rejects the entire resolution (`UnknownHostException` / typed `SecurityException`) if **any** returned IP violates `IpAddressPolicy` (prevents mixed public+private DNS responses).
   - Returns **only** the verified `List<InetAddress>` so OkHttp connects directly to those checked IPs — eliminating the TOCTOU **DNS rebinding** window between check and socket connect!
   - Disables DNS caching across untrusted redirects or enforces short TTL validation per request.
3. **`SafeHttpClientFactory`:**
   - Forces `ConnectionSpec.MODERN_TLS` (HTTPS only; `cleartext` disabled).
   - Configures **`followRedirects(false)`** and **`followSslRedirects(false)`**!
   - Uses an explicit **`BoundedRedirectExecutor`** (max `5` hops) that, on EVERY `301/302/303/307/308`:
     1. Rejects downgrade from `https://` to `http://` or non-HTTPS schemes (`file://`, `content://`, `data://`).
     2. Rejects embedded userinfo credentials (`user:pass@`).
     3. Re-checks the redirect hostname against the active `DomainAllowlist` (for extensions, cross-domain redirects to undeclared domains are **rejected**).
     4. Re-resolves and verifies the target IPs via `SsrfSafeDns`.
     5. Strips sensitive headers (`Cookie`, `Authorization`) if host changes across subdomains.
   - Enforces hard timeouts (`connectTimeout = 10s`, `readTimeout = 15s`, `callTimeout = 30s`).
   - Enforces **streaming byte limits** (`CountingBoundedResponseBody`, never reading unbounded `response.body.bytes()` into RAM):
     - Repository manifest (`repository.json`): max **`5 MiB`**.
     - Extension bundle (`.bmext`): max **`10 MiB`**.
     - Extension API HTTP calls: max **`8 MiB`**.
   - Supports conditional requests (`If-None-Match` / `ETag`) and per-domain token-bucket rate limiting (`maxRequestsPerMinute`, `maxConcurrentRequests`).

---

### Workstream B — Repository Manifest Fetching, Schema Validation & Signature Verification (`:core:security` + `:repository`)

**Goal:** Guarantee cryptographic integrity, strict schema conformance, and zip safety for every remote manifest and `.bmext` bundle.

**Components (`:core:security`):**
1. **`JsonCanonicalizer` (RFC 8785 JCS):**
   - Deterministic canonical serialization for JSON objects (UTF-16 code-unit key sorting, exact ECMAScript number formatting, minimal string escaping) verified against official **RFC 8785 test vectors**.
   - Produces the exact byte array signed/verified with `signature` field removed.
2. **`Ed25519SignatureVerifier` (via Google Tink, Apache-2.0):**
   - Uses Tink `PublicKeyVerify` (`Ed25519Verify`) for full API 24–36 compatibility without relying on API 33+ JCA Ed25519.
   - Verifies both:
     - `repository.json` canonical payload against `signing.publicKeyBase64` / pinned key.
     - Per-entry `.bmext` bundle `sha256` + canonical entry metadata against `bundleSignatureBase64`.
   - Verifies `previousKeyRotationProof` (signed by the *previously pinned* key) before accepting any key rotation.
3. **`StreamingSha256Digest`:** Computes lowercase hex SHA-256 while streaming downloaded bytes to a temp file; deletes temp file immediately on mismatch.
4. **`SafeArchiveExtractor` (`.bmext` Zip Security):**
   - Rejects entry names containing `..`, leading `/`, Windows `\`, or drive prefixes.
   - Validates `targetFile.canonicalPath.startsWith(destDir.canonicalPath + File.separator)`.
   - Rejects symlinks, duplicate entry paths, entries `> 128`, total uncompressed bytes `> 32 MiB`, and compression ratio `> 20:1` (anti-zip-bomb).
5. **`ManifestSchemaValidator`:**
   - Strict deserialization (`ignoreUnknownKeys = false` for `schemaVersion == 1` security-critical fields) enforcing every constraint mirrored in `official-repository/schemas/repository-manifest.schema.json` and `extension-manifest.schema.json`:
     - `schemaVersion == 1`, `manifestVersion == 1`
     - Reverse-DNS extension IDs, SemVer `versionName`, integer `versionCode >= 1`
     - `https://` URLs only
     - `networkDomains`: exact host or `*.subdomain.tld` (rejects `*`, `*.tld`, IPs, empty strings)
     - `capabilities` restricted to allowlisted enum (`NETWORK_HTTPS`, `HTML_PARSE_HOST`, `EXTENSION_KV_STORE`, `AUTH_USER_COOKIE`)
     - `sizeBytes` `1..10_485_760`, `sha256` exact 64 lowercase hex chars
     - Cross-check: inner `extension.json` inside `.bmext` MUST match repository index entry semantically (`id`, `versionCode`, `apiVersion`, `runtimeType`, `permissions`).
6. **`HtmlSanitizer` (Jsoup Safelist, MIT):**
   - Prepares safe HTML/text sanitization helper (reused by Phase 3 online book reader and host parsing).

---

### Workstream C — Official & External Repository Management (`:repository` + `:app` UI Wiring)

**Goal:** Replace Phase 1 local-only repository storage behavior with real HTTPS sync, trust pinning, health probes, and safe update planning.

**Trust & Lifecycle Rules:**
1. **Official Repository (`RepositoryTier.OFFICIAL`):**
   - Pinned Ed25519 public key compiled into `:core:security` (no private key ever in repo!).
   - Reserved extension ID namespace: `org.booksmanhwa.ext.*`. External repositories are **hard-blocked** from declaring or updating IDs under that prefix.
   - Supports key rotation **only** when `previousKeyRotationProof` verifies under the currently pinned key.
2. **External Repositories (`RepositoryTier.EXTERNAL`):**
   - Added strictly over HTTPS via user confirmation showing: name, publisher, URL, SHA-256 fingerprint of `signing.publicKeyBase64`, and non-dismissible warning badge (*"External — Not verified by platform owner"*).
   - **TOFU Pinning:** On first successful verified fetch, pin `signingKeyId` and `signingPublicKeyBase64` into `RepositoryEntity`.
   - On subsequent fetches: if key changes without valid `previousKeyRotationProof`, mark `health = SIGNATURE_MISMATCH`, block **all** installs/updates from that repo, and alert the user!
3. **Repository Health Checks:**
   - Computes `RepositoryHealth`: `HEALTHY` (HTTP 200, valid signature, fresh `generatedAt <= 30d`), `DEGRADED` (latency `> 3000ms` or stale index `> 30d`), `UNREACHABLE` (timeout/DNS/TLS/HTTP error), `SIGNATURE_MISMATCH`, `INCOMPATIBLE` (`schemaVersion` unsupported or `minAppVersionCode > BuildConfig.VERSION_CODE`).
4. **Anti-Rollback & Permission-Escalation Protection:**
   - Rejects updates unless `new.versionCode > installed.versionCode` **and** originating `repoId` matches the installed extension's `repoId` (no cross-repo hijacking).
   - Computes `addedDomains` and `addedCapabilities` diff:
     - **Unchanged or narrowed permissions:** Eligible for normal update.
     - **Any expanded domain or capability:** **HALT silent auto-update**, persist `PendingPermissionApproval` status, and require explicit user re-consent displaying exact newly requested domains/capabilities in EN & AR.
5. **UI Wiring (`RepositoriesScreen` / `ExtensionsScreen`):**
   - Refresh button + health status pills + trust fingerprint display + last-checked timestamp + error banner.
   - Browse available extensions from verified manifests, inspect declared permissions before install, install/uninstall/enable/disable actions.
   - Remove Phase 1 placeholder text (*"Phase 2 sync pending"*) **only** once real verified sync works end-to-end.

**Database Impact (Non-Destructive):**
- Inspect existing `RepositoryEntity` and `ExtensionEntity` (`v1`): they already include `signingKeyId`, `signingPublicKeyBase64`, `health`, `lastError`, `lastCheckedAtEpochMs`, `requiredPermissionsJson`, `sha256`, `localBundlePath`, `consecutiveFailures`!
- If new columns are needed (e.g., `etag`, `pendingUpdateJson` for permission-escalation approval, `disabledReason`), add them via an explicit **additive `Migration(1, 2)`** (nullable columns or columns with defaults), export `2.json`, and test migration `1 -> 2` against SQLite! **Zero destructive fallback migrations.**

---

### Workstream D — Extension API Contracts & Permission Model (`:extensions:api`)

**Pure Kotlin/JVM module (`zero` Android imports):**
- `const val CURRENT_EXTENSION_API_VERSION = 1`
- `const val MIN_SUPPORTED_EXTENSION_API_VERSION = 1`
- `ExtensionPlugin` interface (`descriptor`, `getCatalogFeed`, `search`, `getWorkDetails`, `getChapters`, `resolveChapterContent`).
- Typed DTOs matching Phase 0 specs: `ExtensionDescriptor`, `CatalogFeed`, `SearchQuery`, `PagedResult<T>`, `WorkSummary`, `WorkDetails`, `ChapterSummary`, `ChapterPayload` (`ImagePageList`, `TextDocument`, `BinaryAssetDescriptor`).
- `ExtensionCapability` enum (`NETWORK_HTTPS`, `HTML_PARSE_HOST`, `EXTENSION_KV_STORE`, `AUTH_USER_COOKIE`).
- `DomainAllowlist` matcher (exact host match or single-level/multi-level `*.example.org` matching subdomains only — rejecting bare `*`, `evil-example.org` suffix spoofing, and trailing-dot tricks).
- `CompatibilityChecker` (`apiVersion`, `minAppVersionCode`, `maxAppVersionCode`, `runtimeType`).
- `ExtensionError` sealed hierarchy (`NetworkBlocked`, `PermissionDenied`, `Timeout`, `OutOfMemory`, `MalformedPayload`, `Incompatible`, `Quarantined`, `Cancelled`, `SourceError`).

---

### Workstream E — Safe Extension Runtime & Capability Broker (`:extensions:runtime`)

**Dual Execution Modes (Zero `.dex` Loading):**
1. **`DECLARATIVE_PIPELINE` (Zero-Code JSON Engine — Ship First):**
   - Executes validated declarative JSON specs (`request` URL template with URL-encoded placeholders, `method`, `responseType`, CSS/JSONPath extraction mappings) purely in Kotlin via `HostCapabilityBroker` + Jsoup/Kotlinx Serialization.
   - Zero Turing-complete script execution; zero native binary footprint; ideal for simple open-access/public-domain catalogs.
2. **`QUICKJS_SANDBOX` (Constrained JS Runtime — Pre-Lock 16 KB Spike Required):**
   - Uses `io.github.dokar3:quickjs-kt` (`1.1.3`/`1.1.4`, Apache-2.0 + MIT QuickJS) **only after passing the Phase 2 16 KB ELF alignment check** on all packaged `.so` ABIs (`arm64-v8a`, `armeabi-v7a`, `x86_64`) for `targetSdk = 36`.
   - **Contingency:** If `quickjs-kt` fails 16 KB alignment without custom NDK builds, fall back behind the `:extensions:runtime` interface to pure-JVM WebAssembly (`Chicory`/`Endive`, Apache-2.0) or ship `DECLARATIVE_PIPELINE` first while tracking NDK r27+ QuickJS rebuild!
   - **Hard Runtime Quotas:**
     - Memory heap limit: `32 MiB`, stack limit: `512 KiB`.
     - Wall-clock interrupt timeout: `15 s` per call + coroutine cancellation.
     - Disable dynamic remote code eval (`eval` / `Function`) in bootstrap preamble.
     - Zero ambient filesystem, socket, reflection, JNI, or Android `Context` globals.
3. **`HostCapabilityBroker` (Default-Deny):**
   - Only binds functions for capabilities explicitly declared in the signed manifest:
     - `NETWORK_HTTPS` → `host.http.request(...)` routed exclusively through Workstream A (`SafeHttpClientFactory` + extension's `DomainAllowlist` + rate limit + `8 MiB` cap).
     - `HTML_PARSE_HOST` → `host.html.select(html, selector)` / `text` / `attr` via bounded Jsoup parser (`maxInputBytes = 4 MiB`).
     - `EXTENSION_KV_STORE` → namespaced per-`extensionId` key-value store capped at `256 KiB` total.
     - `AUTH_USER_COOKIE` → host injects Tink-encrypted user credentials **only** onto allowlisted domains; **extension code can never read raw cookies/tokens** and response stripping prevents leaking echoed headers into logs.
4. **Error Isolation & Circuit Breaker:**
   - Every invocation runs inside `try/catch` + `withTimeout(15_000)` mapping exceptions to `ExtensionError`.
   - `5` consecutive runtime/timeout/malformed-response faults transition the extension to quarantined (`isEnabled = false`, `consecutiveFailures = 5`, `lastError = ...`) without impacting other extensions or crashing the app.
5. **Process Isolation Option (External Repos):**
   - Architectural interface (`SandboxExecutor`) supports binding external extensions inside `<service android:isolatedProcess="true">` over AIDL/Binder (kernel UID/SELinux isolation with zero network/storage permissions in the child process). Evaluate memory cost on low-RAM API 24–28 devices during `PR-2E`.

---

### Workstream F — Security, Integration & Harness Test Matrix

Every test below MUST exist and pass in CI/locally before Phase 2 exits:

| Category | Required Tests |
| :--- | :--- |
| **Malicious URLs** | Reject `http://`, `file://`, `content://`, `ftp://`, `javascript:`, `user:pass@host`, `localhost`, `sub.localhost`, `0.0.0.0`, `127.0.0.1`, `10.x`, `172.16-31.x`, `192.168.x`, `100.64.x`, `169.254.169.254`, `[::1]`, `[fe80::1]`, `[fc00::1]`, `[fd12::1]`, `[::ffff:127.0.0.1]`, decimal/hex IP literals; allow `fcbooks.example.org` & `172.32.0.1`. |
| **DNS Rebinding** | Stub `Dns` returns public IP on call #1 and `127.0.0.1` on call #2 (plus mixed `[public, 127.0.0.1]` response): verify `SsrfSafeDns` blocks mixed responses and binds directly to the verified `InetAddress` without re-resolving on connect. |
| **Redirect Revalidation** | `MockWebServer`: (a) `https://allowed` → `302` → `http://allowed` (blocked downgrade), (b) `302` → `https://127.0.0.1` (blocked SSRF), (c) `302` → `https://undeclared.example.net` (blocked domain allowlist), (d) `302` loop of `6` hops (blocked max-hops), (e) `302` across subdomains strips `Authorization`/`Cookie`. |
| **Response Limits & Timeouts** | Oversized manifest (`>5 MiB`), bundle (`>10 MiB`), and extension HTTP body (`>8 MiB`) abort while streaming without OOM; slow server triggers read/call timeout cleanly. |
| **Crypto & Signatures** | Official RFC 8032 Ed25519 test vectors; official RFC 8785 JCS canonicalization vectors; tampered manifest field fails; single-bit flip in `.bmext` fails SHA-256 & signature; invalid `previousKeyRotationProof` fails; valid rotation proof succeeds; TOFU key mismatch triggers `SIGNATURE_MISMATCH`. |
| **Archive Attacks** | `.bmext` containing `../evil`, `..\evil`, absolute `/etc/passwd`, symlink entry, `>128` entries, and high-ratio zip bomb (`>32 MiB` uncompressed) all fail with zero writes outside temp dir. |
| **Permission Escalation & Anti-Rollback** | Update adding 1 domain to `networkDomains` or adding `AUTH_USER_COOKIE` returns `PendingPermissionApproval` and blocks silent install; equal/lower `versionCode` rejected; external repo claiming `org.booksmanhwa.ext.*` or updating an Official extension ID rejected. |
| **Sandbox Isolation** | Declarative pipeline rejects undeclared host/capability; QuickJS infinite loop (`while(true){}`) terminates `<= 15s + grace`; heap bomb terminates cleanly without crashing host; `host.http.request` to undeclared domain rejected; `5` consecutive faults quarantine extension; `AUTH_USER_COOKIE` value never exposed to JS return string. |
| **Persistence & Migration** | Room SQLite tests (Robolectric or `room-testing` emulator) verifying foreign keys, `UNIQUE` constraints, `chapterKey` null safety, and explicit `Migration(1, 2)` with zero data loss if schema v2 is introduced. |
| **Smoke Test Harness** | Document and execute an Android Emulator (API 36 + 16 KB image if available) smoke test verifying launch, EN/AR RTL toggle, Dark/Light/AMOLED, and `16 KB` `.so` alignment inspection (`apkanalyzer` / `llvm-objdump`). |

---

## 3. Interfaces & Proposed PR Slicing

Keep every Pull Request small, cohesive, and independently reviewable by ChatGPT:

1. **`PR-2A` (`feat/core-network`):** `:core:network` (`IpAddressPolicy`, `SsrfSafeDns`, `SafeHttpClientFactory`, `BoundedRedirectExecutor`, rate limiter) + full SSRF / DNS-rebinding / redirect / byte-cap `MockWebServer` tests.
2. **`PR-2B` (`feat/core-security`):** `:core:security` (`JsonCanonicalizer` RFC 8785, `Ed25519SignatureVerifier` via Tink, `StreamingSha256Digest`, `SafeArchiveExtractor`, `ManifestSchemaValidator`, `HtmlSanitizer`) + RFC vector & archive attack tests.
3. **`PR-2C` (`feat/extensions-api`):** `:extensions:api` pure Kotlin contracts, `ExtensionCapability`, `DomainAllowlist`, `CompatibilityChecker` + unit tests.
4. **`PR-2D` (`feat/repository-sync`):** `:repository` (Official/External trust tiers, TOFU pinning, health probes, anti-rollback, permission-escalation diffing), additive Room `Migration(1, 2)` if required + SQLite migration/repository tests.
5. **`PR-2E` (`feat/extensions-runtime`):** `:extensions:runtime` (`DECLARATIVE_PIPELINE` first, then `QUICKJS_SANDBOX` **after** 16 KB ELF alignment spike, `HostCapabilityBroker`, circuit breaker, optional `isolatedProcess` spike) + sandbox isolation tests.
6. **`PR-2F` (`feat/app-repo-ext-wiring`):** Wire real repository refresh/health/verify and extension install/enable/disable/permission-consent UI into `RepositoriesScreen` & `ExtensionsScreen`, update `docs/AI_HANDOFF.md`, run emulator smoke test + full Android CI.

---

## 4. Data Flow (Phase 2 Target)

```text
Add/Refresh Repo URL
  -> InputValidators (literal check)
  -> :core:network SafeHttpClient (HTTPS + SsrfSafeDns + Redirect Revalidation + 5MiB cap)
  -> :core:security (ManifestSchemaValidator + RFC 8785 JCS + Ed25519 vs Pinned/TOFU key)
  -> :repository (Namespace/Anti-rollback/Health -> Room update)

Install/Update Extension
  -> Download .bmext (10MiB cap) -> Streaming SHA-256 -> Ed25519 bundle sig
  -> SafeArchiveExtractor -> Cross-check extension.json == repo entry
  -> Permission diff (if expanded -> halt for explicit user approval)
  -> :extensions:runtime load into DECLARATIVE_PIPELINE / QUICKJS_SANDBOX

Extension Runtime Call
  -> Circuit breaker check -> Sandbox (15s timeout, 32MiB cap)
  -> HostCapabilityBroker -> DomainAllowlist + RateLimit + SafeHttpClient
  -> Typed ChapterPayload / PagedResult -> validated DTO -> Caller
```

---

## 5. Dependencies to Verify & Add (Zero Unjustified Libraries)

| Library | Version | License | Module | Justification |
| :--- | :--- | :--- | :--- | :--- |
| `com.squareup.okhttp3:okhttp` | `5.5.1` | Apache-2.0 | `:core:network` | Mature TLS/HTTP client with custom `Dns` & redirect control |
| `com.squareup.okhttp3:mockwebserver` | `5.5.1` | Apache-2.0 | `test` | Real HTTP redirect, header, timeout, and size-cap tests |
| `com.google.crypto.tink:tink-android` | Verify latest stable at PR-2B | Apache-2.0 | `:core:security` | Ed25519 verify on API 24–36 + Android Keystore AEAD |
| `org.jsoup:jsoup` | Verify latest stable at PR-2B | MIT | `:core:security`, `:extensions:runtime` | Safe HTML sanitization & host CSS selector parsing |
| `io.github.dokar3:quickjs-kt` | `1.1.3` / `1.1.4` | Apache-2.0 + MIT | `:extensions:runtime` | Sandboxed JS runtime (**gated by 16 KB `.so` spike!**) |
| `org.robolectric:robolectric` & `androidx.room:room-testing` | Verify at PR-2D | MIT / Apache-2.0 | `:database` `test` | Real SQLite FK/UNIQUE/Migration tests in CI |

> **Compatibility Rule:** Every version added in `PR-2A`..`PR-2E` MUST be re-verified against `compileSdk = 36`, `minSdk = 24`, `AGP 9.1.1`, `Kotlin 2.4.20`, and Android `16 KB` native page-size alignment before merging.

---

## 6. Security Considerations & Non-Negotiable Rules

1. No arbitrary `.dex` or dynamic native `.so` downloads/execution.
2. No outbound network calls bypassing `:core:network`'s `SsrfSafeDns` and redirect revalidation.
3. No extension access to filesystem, SQLite, Android `Context`, or raw `AUTH_USER_COOKIE` values.
4. No silent permission escalation during automatic updates.
5. No private Ed25519 keys, keystores, tokens, or `local.properties` ever committed to Git.
6. No fake repositories, fake search results, or placeholder downloads.

---

## 7. Known Risks & Limitations

- **`quickjs-kt` 16 KB Alignment:** Prebuilt `.so` binaries must pass ELF alignment inspection on `targetSdk = 36`; fallback is `DECLARATIVE_PIPELINE` + pure-JVM Wasm (`Chicory`/`Endive`).
- **Tink / R8 & API 24 Testing:** Confirm `tink-android` size and ProGuard rules in Phase 2/7.
- **Anti-Bot / CAPTCHA Sources:** Headless `OkHttp` cannot and must not bypass interactive anti-bot/CAPTCHA gates; only open-access, public-domain, licensed, or otherwise authorized sources are supported.
- **Windows Local Git:** Direct `git push` still hits Windows Schannel CRL revocation and missing GCM auth; PRs continue cleanly via `gh` plugin until local Git credentials are configured.

---

## 8. Explicit List of Unresolved Architectural Decisions (Owner + ChatGPT Approval Required)

| Item | Question / Options | Blocking For |
| :--- | :--- | :--- |
| **`GOV-01` Repo Visibility** | Keep `3bclam/books-manhwa-platform` **`PUBLIC`** or switch back to **`PRIVATE`**? | Governance / Security |
| **`ADR-003` Sandbox Engine** | Approve `DECLARATIVE_PIPELINE` + `quickjs-kt` (with 16 KB spike & `Chicory`/`Endive` Wasm fallback) and whether `isolatedProcess="true"` is default for external repos. | `PR-2E` |
| **`ADR-004` Trust & Key Model** | Approve Ed25519 + RFC 8785 JCS + Tink + TOFU external pinning + permission-escalation halt. | `PR-2B`, `PR-2D` |
| **`OFF-KEY` Official Repo Hosting** | Confirm Official Repository URL/hosting (e.g., separate repo/GitHub Releases/Pages) and offline Ed25519 signing-key custody procedure. | `PR-2D`, `PR-2F` |
| **`ADR-006` PDF Engine** | `readium-adapter-pdfium` (API 24+, 16 KB spike) vs. `androidx.pdf` (`1.0.0-beta01`, API 31+) + `PdfRenderer` fallback. | Phase 4/5 (non-blocking for Phase 2) |
| **`ADR-009` DI Framework** | Keep manual `AppContainer` DI through Phase 2 or migrate now to Hilt `2.61` or Koin `4.2.2`. | `PR-2A`/`PR-2F` |
| **`ADR-010` Navigation** | Keep Navigation Compose `2.9.6` or migrate to Navigation 3 (`1.2.2`). | Non-blocking for Phase 2 |
| **`ADR-011` License** | Confirm provisional Apache License 2.0 in `LICENSE` vs. alternative license. | Governance |
| **`ADR-012` Sync Backend** | Confirm offline-first local backup/restore first before choosing a cloud sync provider. | Phase 6 (non-blocking for Phase 2) |
| **`TEST-SQL` SQLite Test Runner** | Approve adding `Robolectric` + `androidx.room:room-testing` for CI SQLite DAO/migration tests vs. emulator-only instrumented tests. | `PR-2D` |

---

## 9. Testing Requirements & Phase 2 Exit Criteria

Phase 2 is complete **only** when:
1. All `PR-2A` through `PR-2F` are reviewed by ChatGPT and approved by the Project Owner.
2. Every test category in Workstream F passes locally **and** in GitHub Actions `Android CI` (`0` lint errors, `0` skipped security tests).
3. `16 KB` native ELF alignment check is documented for every `.so` introduced (`quickjs-kt` if adopted).
4. `README.md`, `CHANGELOG.md`, `docs/TESTING_STRATEGY.md`, and `docs/AI_HANDOFF.md` are updated with exact verified counts and remaining limitations.
