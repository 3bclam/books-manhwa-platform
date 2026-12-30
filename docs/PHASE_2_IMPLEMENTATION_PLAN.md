# Phase 2 Technical Implementation Plan — Repository System & Secure Extension Runtime

> **Status:** **PLAN ONLY — REVISED PER PR `#2` REVIEW — NOT APPROVED / NOT IMPLEMENTED**  
> **Gate:** Zero Phase 2 source code may be written until the **Project Owner** and **ChatGPT** approve this plan and resolve the blocking decisions in Section 8.  
> **Pre-requisites:** PR `#1` (`audit/phase-1-fixes`) reviewed and merged by the owner into `main`; PR `#2` retargeted to `main` after PR `#1` merges with Docs CI observed green.

---

## 1. Purpose

This document defines the exact module design, public interfaces, security controls, low-memory runtime budgets, data flow, dependency plan, PR slicing, and verification test matrix for **Phase 2: Secure Networking, Repository Verification, Official/External Repository Management, Extension API, and Sandboxed Extension Runtime**.

---

## 2. Architecture & Workstreams (A–F)

### Module Additions (Preserving All Existing Phase 1 Code)

```text
:core:model         (existing — add manifest/capability/health DTOs only if shared)
:core:common        (existing — keep InputValidators & ArabicNormalizer intact)
:core:network       (NEW, Android Library — Workstream A)
:core:security      (NEW, pure JVM or Android Library w/ Tink — Workstream B)
:repository         (NEW, Android Library — Workstreams B & C)
:extensions:api     (NEW, pure Kotlin/JVM, ZERO android.* imports — Workstream D)
:extensions:runtime (NEW, Android Library — Workstream E)
:database           (existing — additive non-destructive Room migration only if needed)
:app                (existing — wire Repository/Extension UI & AppContainer only in final PR)
```

Strict boundary invariants:
- `:extensions:api` has **zero** `android.*`, OkHttp, QuickJS, or Room imports.
- Readers (`:reader-*`) and UI never talk to OkHttp directly for extension traffic; every extension request traverses `HostCapabilityBroker` → `:core:network`.
- Arbitrary `.dex` loading (`DexClassLoader`, `InMemoryDexClassLoader`, reflection over downloaded jars) is **strictly forbidden**.
- No raw cookies, passwords, or tokens are ever exposed to extension code (`AUTH_USER_COOKIE` is **deferred** — see Workstream D).

---

### Workstream A — Network Core & Secure HTTP Client (`:core:network`)

**Goal:** Build a single hardened `OkHttp` (`5.5.1`) transport layer **before** any repository fetch or extension request is enabled (`LIM-06`).

**Components:**
1. **`IpAddressPolicy` (pure JVM testable — default-deny non-global-unicast, IANA-anchored):**
   - Anchored to the official **IANA IPv4 Special-Purpose Address Registry** and **IANA IPv6 Special-Purpose Address Registry** (RFC 6890 / RFC 8190 and subsequent updates).
   - **Fail-Closed Default-Deny Rule:** Any address, literal, or hostname resolution result that **cannot be parsed cleanly or confidently classified as globally routable** is **rejected immediately**.
   - **Maintenance Cadence:** Review both IANA Special-Purpose Address Registries before each minor release and during Phase 2 / Phase 7 security audits; record the reviewed registry revision date in test metadata and update CIDR tables + test vectors together in a reviewed PR.
   - Rejects **all non-global-unicast and special-purpose IPv4/IPv6 destinations**, NOT only common RFC1918 ranges:
     - **IPv4 blocked ranges:**
       - `0.0.0.0/8` ("this network", RFC 1122 / RFC 791)
       - `10.0.0.0/8` (Private-Use, RFC 1918)
       - `100.64.0.0/10` (Shared Address Space / CGNAT, RFC 6598)
       - `127.0.0.0/8` (Loopback, RFC 1122)
       - `169.254.0.0/16` (Link-Local / metadata, RFC 3927)
       - `172.16.0.0/12` (Private-Use, RFC 1918)
       - `192.0.0.0/24` (IETF Protocol Assignments, RFC 6890)
       - `192.0.2.0/24` (TEST-NET-1, RFC 5737)
       - `192.88.99.0/24` (6to4 Relay Anycast deprecated, RFC 7526)
       - `192.168.0.0/16` (Private-Use, RFC 1918)
       - `198.18.0.0/15` (Benchmarking, RFC 2544)
       - `198.51.100.0/24` (TEST-NET-2, RFC 5737)
       - `203.0.113.0/24` (TEST-NET-3, RFC 5737)
       - `224.0.0.0/4` (Multicast, RFC 5771)
       - `240.0.0.0/4` (Reserved for Future Use, RFC 1112) and `255.255.255.255/32` (Limited Broadcast, RFC 919)
     - **IPv6 posture:** Require strict **Global Unicast (`2000::/3`)**, and **additionally reject** all special-purpose and IPv4/IPv6 transition mechanisms:
       - `::/128` (Unspecified), `::1/128` (Loopback), `::/96` (Deprecated IPv4-compatible IPv6)
       - `::ffff:0:0/96` (IPv4-mapped IPv6 — blocked unconditionally in literal URLs; if returned by DNS, unpack lower 32 bits and reject unless public IPv4 — or block outright under strict policy decided in `PR-2A`)
       - `::ffff:0:0:0/96` (IPv4-translated, RFC 2765)
       - `64:ff9b::/96` and `64:ff9b:1::/48` (NAT64 translation, RFC 6052 / RFC 8215)
       - `100::/64` (Discard-Only, RFC 6666)
       - `2001::/32` (**Teredo** transition tunneling, RFC 4380)
       - `2001:2::/48` (Benchmarking, RFC 5180)
       - `2001:10::/28` (ORCHID deprecated) & `2001:20::/28` (ORCHIDv2)
       - `2001:db8::/32` (Documentation, RFC 3849)
       - `2002::/16` (**6to4** transition tunneling, RFC 3056)
       - `fc00::/7` (Unique-Local / ULA, RFC 4193)
       - `fe80::/10` (Link-Local, RFC 4291)
       - `fec0::/10` (Deprecated Site-Local, RFC 3879)
       - `ff00::/8` (Multicast, RFC 4291)
     - Also rejects non-standard numeric/hex/octal IPv4 literal encodings (e.g., `2130706433`, `0x7f000001`, `0177.0.0.1`).
2. **`SsrfSafeDns(delegate: Dns, policy: IpAddressPolicy)`:**
   - Resolves hostname **once** per connect attempt.
   - Rejects the entire resolution (`UnknownHostException` / typed security failure) if **any** returned `InetAddress` violates `IpAddressPolicy` (blocks mixed public + private DNS responses).
   - Returns **only** the verified `List<InetAddress>` so OkHttp connects directly to those checked IPs — eliminating the TOCTOU **DNS rebinding** window.
   - Disables stale caching across untrusted redirects.
3. **`SafeHttpClientFactory` & `BoundedRedirectExecutor` (Zero Ambient Credentials & Redirect Isolation):**
   - Forces `ConnectionSpec.MODERN_TLS` (HTTPS only; cleartext disabled).
   - **Disables ALL ambient credentials on untrusted repository & extension HTTP clients:**
     - `cookieJar(CookieJar.NO_COOKIES)` — zero implicit cookie storage or replay.
     - `authenticator(Authenticator.NONE)` and `proxyAuthenticator(Authenticator.NONE)` — no automatic HTTP/proxy credential negotiation unless a separately approved design explicitly requires it.
     - Zero implicit `Cookie`, `Authorization`, or proxy credential injection during **redirects or retries** (including OkHttp internal retries).
   - Sets **`followRedirects(false)`** and **`followSslRedirects(false)`**.
   - Defines canonical origin: **`Origin = (scheme.lowercase(), host.lowercase(), effectivePort)`** (default HTTPS port `443`).
   - On **every** `301/302/303/307/308` (max `5` hops):
     1. Rejects non-HTTPS schemes (`http://` downgrade, `file://`, `content://`, `data://`, `ftp://`, `javascript:`).
     2. Rejects embedded userinfo credentials (`user:pass@`).
     3. Re-validates the redirect hostname against the active `DomainAllowlist` (for extensions, redirecting to any undeclared domain is **rejected**).
     4. Re-resolves and verifies **all** target IPs via `SsrfSafeDns` + `IpAddressPolicy`.
     5. **Credential Stripping:** Strips `Cookie`, `Cookie2`, `Authorization`, and `Proxy-Authorization` headers whenever the redirect changes **origin** (any change in **scheme, hostname, OR port** — including subdomain changes like `a.example.org:443` → `b.example.org:443` or port changes like `example.org:443` → `example.org:8443`). Never forwards credentials to a different origin by default.
   - Enforces hard timeouts (`connectTimeout = 10s`, `readTimeout = 15s`, `callTimeout = 30s`).
   - Enforces **streaming byte limits** (never unbounded `.bytes()` into RAM):
     - Repository manifest (`repository.json`): max **`5 MiB`**.
     - Extension bundle (`.bmext`): max **`10 MiB`**.
     - Extension API HTTP calls: max **`8 MiB`** (`4 MiB` cap for Jsoup HTML parsing).
   - Supports conditional requests (`ETag` / `If-None-Match`) and per-domain token-bucket rate limiting.

---

### Workstream B — Repository Manifest Fetching, Schema Validation & Signature Verification (`:core:security` + `:repository`)

**Components (`:core:security`):**
1. **`JsonCanonicalizer` (RFC 8785 JCS):** Deterministic canonical JSON serializer verified against official RFC 8785 test vectors; hashes the manifest payload with `signature` removed.
2. **`Ed25519SignatureVerifier` (Google Tink, Apache-2.0):** API 24–36 compatible Ed25519 verification for `repository.json`, per-entry `.bmext` `bundleSignatureBase64`, and `previousKeyRotationProof`.
3. **`StreamingSha256Digest`:** Streams downloaded `.bmext` bytes to a temp file while hashing; deletes immediately on mismatch.
4. **`SafeArchiveExtractor` (`.bmext` Zip Safety):** Rejects `..`, leading `/`, `\`, drive prefixes, symlinks, duplicate entries, `> 128` entries, `> 32 MiB` uncompressed total, and compression ratios `> 20:1`; enforces canonical target directory prefix.
5. **`ManifestSchemaValidator`:** Strict deserialization (`ignoreUnknownKeys = false` on security-critical fields) mirroring `official-repository/schemas/*.json`. Note: **during `PR-2B`/`PR-2C`, update the JSON schemas to defer/remove `AUTH_USER_COOKIE` from v1** (schemas are intentionally unchanged in this docs-only PR).
6. **`HtmlSanitizer` (Jsoup Safelist, MIT):** Strips scripts, iframes, `on*` attributes, and `javascript:` URIs while keeping safe prose and Arabic `dir="rtl"` attributes.

---

### Workstream C — Official & External Repository Management (`:repository` + `:app` UI Wiring)

1. **Official Repository (`RepositoryTier.OFFICIAL`):** Pinned Ed25519 public key in `:core:security` (no private key ever in Git); reserved `org.booksmanhwa.ext.*` ID namespace; key rotation requires `previousKeyRotationProof` signed by the pinned key.
2. **External Repositories (`RepositoryTier.EXTERNAL`):** HTTPS-only user confirmation showing publisher, URL, SHA-256 fingerprint of `signing.publicKeyBase64`, and persistent unverified warning banner; **TOFU pinning** on first verified sync; unexpected key change sets `health = SIGNATURE_MISMATCH` and blocks all installs/updates.
3. **Health Checks:** `HEALTHY`, `DEGRADED` (`> 3000ms` latency or index `> 30d` stale), `UNREACHABLE`, `SIGNATURE_MISMATCH`, `INCOMPATIBLE`.
4. **Anti-Rollback & Permission-Escalation Protection:** Strictly increasing `versionCode` within the **same** originating `repoId`; any expanded `networkDomains` or `capabilities` halts silent auto-update and requires explicit user approval (`PendingPermissionApproval`).
5. **Non-Destructive Database Impact:** Reuses Phase 1 `RepositoryEntity` / `ExtensionEntity`. Any newly needed columns (e.g., `etag`, `pendingUpdateJson`, `disabledReason`) use an additive **`Migration(1, 2)`** with exported `2.json` and SQLite migration tests — zero destructive fallback.

---

### Workstream D — Extension API Contracts & Deferred Authentication (`:extensions:api`)

**Pure Kotlin/JVM module (`zero` Android imports):**
- `CURRENT_EXTENSION_API_VERSION = 1`, `MIN_SUPPORTED_EXTENSION_API_VERSION = 1`.
- `ExtensionPlugin` (`descriptor`, `getCatalogFeed`, `search`, `getWorkDetails`, `getChapters`, `resolveChapterContent`).
- Typed `ChapterPayload` (`ImagePageList`, `TextDocument`, `BinaryAssetDescriptor`).
- **Initial v1 Capability Set (`ExtensionCapability`):**
  - `NETWORK_HTTPS` — host-brokered HTTPS requests strictly restricted to declared `networkDomains`.
  - `HTML_PARSE_HOST` — bounded native Kotlin/Jsoup CSS selector parsing.
  - `EXTENSION_KV_STORE` — per-extension isolated key-value storage (`<= 256 KiB`).
- **Deferred Capability (OUT OF SCOPE for Phase 2 v1):**
  - **`AUTH_USER_COOKIE` is explicitly DEFERRED** from the initial Extension API v1 capability set.
  - Extension code MUST **never** receive raw cookies, passwords, or authentication tokens.
  - Authenticated source support is gated as a **separate future milestone** requiring explicit Project Owner consent and a dedicated credential-isolation ADR & security review (covering origin scoping, logout/revocation, Tink key rotation, and zero-leakage guarantees).
- `DomainAllowlist` matcher (exact hostname or subdomain-only `*.example.org`; forbids bare `*`, `*.tld`, IPs, and suffix spoofing like `evil-example.org`).
- `CompatibilityChecker` and typed `ExtensionError` sealed hierarchy.

---

### Workstream E — Low-Memory Safe Extension Runtime & Capability Broker (`:extensions:runtime`)

**Runtime Priority (Low-Memory-First Strategy):**
1. **`DECLARATIVE_PIPELINE` — DEFAULT & FIRST Shippable Runtime (Required in Phase 2):**
   - Zero-code JSON pipeline describing URL templates (URL-encoded parameters), HTTP method, and CSS/JSONPath extraction mappings executed natively in Kotlin via `HostCapabilityBroker` + Jsoup / Kotlinx Serialization.
   - Zero Turing-complete scripting; zero native `.so` binaries; zero extra VM RAM footprint; safest option for modest Android devices and first legal open-access/public-domain sources.
2. **`QUICKJS_SANDBOX` — OPTIONAL & Gated (Do NOT Ship by Default in Phase 2):**
   - **Must remain optional** and behind the `:extensions:runtime` interface (`ExtensionRuntimeEngine`).
   - Promotion from spike to shippable runtime strictly requires:
     1. Measured PSS/RAM overhead & GC stability on a low-RAM profile (`2–3 GB` device/emulator).
     2. Verified **16 KB ELF page-size alignment** across all ABIs (`arm64-v8a`, `armeabi-v7a`, `x86_64`) for `targetSdk = 36`.
     3. Explicit Owner + ChatGPT approval after spike results.
   - If `quickjs-kt` fails any gate, remain on `DECLARATIVE_PIPELINE` (and optionally evaluate pure-JVM Wasm `Chicory`/`Endive`).
3. **Process Isolation Policy (Memory-Aware):**
   - **Do NOT require `android:isolatedProcess="true"` for every extension.** Each isolated child process adds ~15–25 MB PSS overhead, which degrades performance and causes LMK kills on modest Android devices.
   - Keep `SandboxExecutor` modular so an **optional, opt-in** isolated process mode can be evaluated in the future strictly for high-risk untrusted extensions without penalizing `DECLARATIVE_PIPELINE` or low-RAM users.
4. **Memory Budgets & Low-RAM Safeguards:**
   - Target baseline: modest Android devices (`2–3 GB` RAM / `ActivityManager.isLowRamDevice()` profile).
   - `DECLARATIVE_PIPELINE` (**the only default runtime**): `<= 4 MiB` transient parse heap per call; `4 MiB` max Jsoup HTML input; `max 1` concurrent heavy HTML parse on low-RAM devices (`2` on standard devices).
   - Optional `QUICKJS_SANDBOX` (if ever approved & enabled): **`max 1` active VM instance** on low-RAM devices (no multi-VM pool!), `<= 16 MiB` JS heap cap on low-RAM (`<= 32 MiB` on standard), `512 KiB` stack cap, `15 s` interrupt deadline, and immediate teardown on idle or `ComponentCallbacks2.onTrimMemory` (`TRIM_MEMORY_RUNNING_LOW`, `TRIM_MEMORY_UI_HIDDEN`).
   - **Low-RAM Verification Requirement:** Measure **total application PSS** (`Debug.getMemoryInfo` / `adb shell dumpsys meminfo`) **and** extension-related memory delta on a **low-RAM Android profile** (not only JVM heap unit measurements) under realistic concurrent workloads covering **image/HTML parsing**, **network response buffering**, and active UI navigation.
5. **Default-Deny `HostCapabilityBroker` & Circuit Breaker:**
   - Only binds `NETWORK_HTTPS`, `HTML_PARSE_HOST`, and `EXTENSION_KV_STORE` when declared in the signed manifest.
   - `5` consecutive runtime/timeout/malformed-response faults transition the extension to quarantined (`isEnabled = false`, `lastError` persisted).

---

### Workstream F — Comprehensive Security, Runtime & Low-Memory Test Matrix

| Category | Required Tests |
| :--- | :--- |
| **Non-Global-Unicast & Special-Purpose IPs (IANA Registries)** | Grounded in the IANA IPv4 & IPv6 Special-Purpose Address Registries (record reviewed revision date in test metadata; default-deny anything unclassifiable as globally routable). Reject IPv4: `0.0.0.0`, `0.1.2.3`, `10.0.0.1`, `100.64.0.1`, `127.0.0.1`, `169.254.169.254`, `172.16.0.1`, `172.31.255.255`, `192.0.0.1`, `192.0.2.1`, `192.88.99.1`, `192.168.1.1`, `198.18.0.1`, `198.51.100.1`, `203.0.113.1`, `224.0.0.1`, `240.0.0.1`, `255.255.255.255`, decimal `2130706433`, hex `0x7f000001`, octal `0177.0.0.1`. Reject IPv6: `::`, `::1`, `::127.0.0.1` (`::/96`), `::ffff:127.0.0.1`, `::ffff:169.254.169.254`, `::ffff:192.168.1.1`, `::ffff:0:0:127.0.0.1` (`::ffff:0:0:0/96`), `64:ff9b::127.0.0.1` (`64:ff9b::/96`), `64:ff9b:1::1` (`64:ff9b:1::/48`), `100::1`, `2001::1` (Teredo), `2001:2::1`, `2001:10::1`, `2001:20::1`, `2001:db8::1`, `2002:7f00:0001::1` (6to4), `fc00::1`, `fd12::1`, `fe80::1`, `fec0::1`, `ff02::1`, and unparseable/ambiguous inputs. Allow public global unicast (`fcbooks.example.org`, `fdmanga.example.org`, `172.32.0.1`, `93.184.216.34`, `2606:2800:220:1:248:1893:25c8:1946`). |
| **Ambient Credentials Disabled** | Verify untrusted repo/extension `OkHttpClient` uses `CookieJar.NO_COOKIES`, `Authenticator.NONE`, and `proxyAuthenticator(Authenticator.NONE)`; verify `Set-Cookie` responses are never replayed on subsequent requests, `401`/`407` challenges never auto-authenticate, and no credentials appear implicitly during redirects or retries. |
| **DNS Rebinding** | Stub `Dns` returns public IP on lookup #1 and `127.0.0.1` on lookup #2, plus mixed `[public, 127.0.0.1]` and `[public, 2002:7f00:1::]`: verify `SsrfSafeDns` rejects mixed responses and binds directly to the verified `InetAddress` without re-resolving on connect. |
| **Redirect & Credential Isolation** | `MockWebServer`: (a) `https://allowed:443` → `302` → `http://allowed` (blocked downgrade), (b) `302` → `https://127.0.0.1` (blocked IP), (c) `302` → `https://undeclared.example.net` (blocked domain), (d) `6`-hop loop (blocked), (e) cross-hostname redirect (`a.example.org:443` → `b.example.org:443`) **strips** `Cookie`, `Cookie2`, `Authorization`, `Proxy-Authorization`, (f) cross-port redirect (`example.org:443` → `example.org:8443`) **strips** those headers, (g) same-origin redirect keeps allowed headers. |
| **Response Limits & Timeouts** | Streaming abort on manifest `> 5 MiB`, bundle `> 10 MiB`, extension body `> 8 MiB`, Jsoup HTML `> 4 MiB` without OOM; slow endpoint triggers timeout cleanly. |
| **Crypto & Signatures** | RFC 8032 Ed25519 vectors, RFC 8785 JCS vectors, tampered manifest/bundle bytes fail, invalid `previousKeyRotationProof` fails, valid rotation proof succeeds, TOFU key mismatch marks `SIGNATURE_MISMATCH`. |
| **Archive Attacks** | `../`, `..\`, `/abs`, symlink, `> 128` entries, `> 32 MiB` uncompressed, and `> 20:1` ratio zip bombs fail with zero writes outside temp dir. |
| **Permission Escalation & Anti-Rollback** | Update adding a domain or any new capability (and rejecting deferred `AUTH_USER_COOKIE` in v1) halts silent update; equal/lower `versionCode` rejected; external repo claiming `org.booksmanhwa.ext.*` rejected. |
| **Low-RAM & Sandbox Isolation** | Run on a **low-RAM Android profile (`2–3 GB` RAM / `isLowRamDevice()`)**, **not JVM heap tests alone**: measure **total app PSS** (`dumpsys meminfo` / `Debug.getMemoryInfo`) and extension memory delta under concurrent workloads combining **image/HTML parsing**, **network response buffering**, and active UI browsing. Verify `DECLARATIVE_PIPELINE` concurrency cap & `4 MiB` HTML cap, `onTrimMemory` cleanup, `5` consecutive faults quarantine extension, and (only if optional QuickJS spike runs) `max 1` VM, `<= 16 MiB` low-RAM JS heap cap, `15 s` timeout, and `16 KB` ELF alignment. |
| **Persistence & Migration** | Real SQLite tests (`Robolectric` or `room-testing` emulator) verifying FKs, `UNIQUE`, `chapterKey` null safety, and additive `Migration(1, 2)` if schema changes. |
| **Device/Emulator Smoke Test** | Launch debug APK on emulator (API 36), verify EN/AR RTL toggle, Warm Light/Obsidian Dark/AMOLED themes, and `16 KB` `.so` alignment report. |

---

## 3. Interfaces & Stacked PR Sequencing

### Current PR Sequencing Note (PR `#1` & PR `#2`)
- **PR `#1` (`audit/phase-1-fixes` → `main`):** `OPEN`, CI green (`Android CI` `52771607630` + `Docs CI` `52771607845`). **Do NOT merge automatically.**
- **PR `#2` (`docs/phase-1-review-and-phase-2-plan` → `audit/phase-1-fixes`):** Stacked docs PR — **has NO GitHub Actions CI verification yet** because both workflows only trigger `pull_request` events targeting `main`. **Do NOT claim PR `#2` CI passed.** After the owner merges PR `#1` into `main`, retarget PR `#2` to `main` and confirm `Docs, Schema & Secrets Hygiene Check` actually runs and passes before merging PR `#2`.

### Proposed Phase 2 PR Slicing (After Approval Only)
1. **`PR-2A` (`feat/core-network`):** `:core:network` (`IpAddressPolicy` full IANA/RFC 6890 + transition blocking, `SsrfSafeDns`, `SafeHttpClientFactory`, `BoundedRedirectExecutor` with origin-based credential stripping, rate limiter) + full test suite.
2. **`PR-2B` (`feat/core-security`):** `:core:security` (RFC 8785 JCS, Tink Ed25519, `StreamingSha256Digest`, `SafeArchiveExtractor`, `ManifestSchemaValidator`, `HtmlSanitizer`) + JSON schema v1 deferral of `AUTH_USER_COOKIE` + RFC/zip tests.
3. **`PR-2C` (`feat/extensions-api`):** `:extensions:api` pure Kotlin contracts (v1 capabilities without `AUTH_USER_COOKIE`), `DomainAllowlist`, `CompatibilityChecker` + unit tests.
4. **`PR-2D` (`feat/repository-sync`):** `:repository` (Official/TOFU trust, health checks, anti-rollback, permission-escalation halt) + additive `Migration(1, 2)` if needed + real SQLite tests.
5. **`PR-2E` (`feat/extensions-runtime-declarative`):** `:extensions:runtime` shipping **`DECLARATIVE_PIPELINE` default runtime**, `HostCapabilityBroker`, low-RAM limits/`onTrimMemory`, circuit breaker + tests. *(Separate optional spike PR `PR-2E-spike` evaluates `quickjs-kt` PSS, stability, and 16 KB alignment before any decision to adopt it.)*
6. **`PR-2F` (`feat/app-repo-ext-wiring`):** Wire real repo refresh/health/verify and extension install/enable/disable/permission-consent UI into `RepositoriesScreen` & `ExtensionsScreen`, run emulator smoke test, update `docs/AI_HANDOFF.md`.

---

## 4. Data Flow (Phase 2 Target)

```text
Add/Refresh Repo URL
  -> InputValidators (literal check)
  -> :core:network SafeHttpClient (HTTPS + SsrfSafeDns + Origin-Safe Redirects + 5MiB cap)
  -> :core:security (ManifestSchemaValidator + RFC 8785 JCS + Ed25519 vs Pinned/TOFU key)
  -> :repository (Namespace/Anti-rollback/Health -> Room update)

Install/Update Extension
  -> Download .bmext (10MiB cap) -> Streaming SHA-256 -> Ed25519 bundle sig
  -> SafeArchiveExtractor -> Cross-check extension.json == repo entry
  -> Permission diff (expanded -> halt; AUTH_USER_COOKIE rejected in v1)
  -> :extensions:runtime (DECLARATIVE_PIPELINE default; QuickJS optional/gated)
```

---

## 5. Dependencies to Verify Before Adding (Zero Additions in This PR)

| Library | Planned Version | License | Module | Notes |
| :--- | :--- | :--- | :--- | :--- |
| `com.squareup.okhttp3:okhttp` | `5.5.1` | Apache-2.0 | `:core:network` | Custom `Dns` + manual redirect executor |
| `com.squareup.okhttp3:mockwebserver` | `5.5.1` | Apache-2.0 | `test` | Redirect, credential-strip, timeout, byte-cap tests |
| `com.google.crypto.tink:tink-android` | Verify at `PR-2B` | Apache-2.0 | `:core:security` | Ed25519 verify on API 24–36 |
| `org.jsoup:jsoup` | Verify at `PR-2B` | MIT | `:core:security`, `:extensions:runtime` | HTML sanitization & declarative CSS parsing |
| `org.robolectric:robolectric` & `androidx.room:room-testing` | Verify at `PR-2D` | MIT / Apache-2.0 | `:database` `test` | Subject to `TEST-SQL` decision |
| `io.github.dokar3:quickjs-kt` | **OPTIONAL / DEFERRED** | Apache-2.0 + MIT | `PR-2E-spike` only | Gated by low-RAM PSS + stability + 16 KB `.so` check |

---

## 6. Security Considerations

1. No arbitrary `.dex` or dynamic native `.so` execution.
2. All outbound fetches pass `IpAddressPolicy` (IANA Special-Purpose Registries; default-deny anything not confidently globally routable), `SsrfSafeDns`, and origin-safe `BoundedRedirectExecutor`.
3. Untrusted repository & extension HTTP clients MUST set `CookieJar.NO_COOKIES`, `Authenticator.NONE`, and `proxyAuthenticator(Authenticator.NONE)`; zero implicit credentials on redirects or retries.
4. `Cookie`, `Cookie2`, `Authorization`, and `Proxy-Authorization` stripped on any origin change (scheme, host, or port).
5. `AUTH_USER_COOKIE` deferred; raw credentials never exposed to extension code.
6. No silent permission escalation on auto-update.
7. No private signing keys, keystores, tokens, or `local.properties` committed to Git.

---

## 7. Known Risks & Limitations

- `DECLARATIVE_PIPELINE` cannot handle sites requiring arbitrary client-side JavaScript computation; those sources wait until an optional runtime (`quickjs-kt` or pure-JVM Wasm) passes memory, stability, and 16 KB alignment gates.
- Headless HTTP cannot and must not bypass interactive anti-bot/CAPTCHA challenges.
- Local Windows `git push` still encounters Schannel CRL revocation and missing GCM auth; PRs are uploaded cleanly via `gh` plugin without force push.

---

## 8. Confirmed Decisions vs. Unresolved ADRs

### Confirmed / Baseline Decisions (No Longer Open in Phase 2 Scope)
- **`ADR-001` (Confirmed):** Android-only, Kotlin, Jetpack Compose, Modular Clean Architecture.
- **`ADR-005` (Accepted baseline):** Readium Kotlin Toolkit `3.4.0` for EPUB (Phase 4/5).
- **`ADR-013` (Accepted Phase 1 baseline):** 5 main destinations (`Home`, `Discover`, `Library`, `Downloads`, `Settings`), split `BookEntity`/`SeriesEntity`, `compose-bom:2025.12.00` pinned for `compileSdk 36`.
- **Phase 2 Review Constraints (Confirmed by PR `#2` review):** `DECLARATIVE_PIPELINE` default/first runtime, `QUICKJS_SANDBOX` optional & gated, no mandatory `isolatedProcess` per extension, `AUTH_USER_COOKIE` deferred from v1, origin-based redirect credential stripping, full non-global-unicast/transition IP rejection.

### Unresolved Architectural Decisions (Owner + ChatGPT Approval Still Required)

| ID | Question / Options | Blocking For |
| :--- | :--- | :--- |
| **`GOV-01`** | Keep `3bclam/books-manhwa-platform` **`PUBLIC`** or confirm switch back to **`PRIVATE`**? | Governance / Security |
| **`ADR-003`** | Formalize `DECLARATIVE_PIPELINE` default + optional QuickJS criteria (heap/PSS thresholds) + `Chicory`/`Endive` Wasm contingency. | `PR-2E` / `PR-2E-spike` |
| **`ADR-004`** | Finalize Ed25519 + RFC 8785 JCS + Tink trust chain & TOFU key rotation policy. | `PR-2B`, `PR-2D` |
| **`OFF-KEY`** | Official repository hosting URL & offline Ed25519 signing-key custody process. | `PR-2D`, `PR-2F` |
| **`TEST-SQL`** | Choose `Robolectric` + `androidx.room:room-testing` in CI vs. emulator-only SQLite tests. | `PR-2D` |
| **`ADR-009`** | Keep manual `AppContainer` DI through Phase 2 vs. migrate to Hilt `2.61` or Koin `4.2.2`. | `PR-2A` / `PR-2F` |
| **`ADR-010`** | Keep Navigation Compose `2.9.6` vs. migrate to Navigation 3 (`1.2.2`). | Non-blocking for Phase 2 |
| **`ADR-011`** | Confirm provisional Apache License 2.0 in `LICENSE` vs. alternative license. | Governance |
| **`ADR-006`** | PDF engine (`readium-adapter-pdfium` 16 KB spike vs. `androidx.pdf` + `PdfRenderer`). | Phase 4/5 (non-blocking) |
| **`ADR-012`** | Local backup/restore first vs. specific cloud sync backend. | Phase 6 (non-blocking) |

---

## 9. Testing Requirements & Phase 2 Exit Criteria

Phase 2 is complete **only** when `PR-2A`..`PR-2F` are reviewed and approved, every test category in Workstream F passes locally and on GitHub Actions `Android CI` (`0` lint errors, `0` skipped security tests), low-RAM testing results are recorded, any future `.so` binary passes `16 KB` alignment checks, and `README.md`, `CHANGELOG.md`, `TESTING_STRATEGY.md`, and `AI_HANDOFF.md` are synchronized with verified results.
