# Extension API & Sandbox Runtime Specification — Books & Manhwa Platform

## 1. Purpose

This document defines the secure Extension Runtime, Extension API (`apiVersion = 1`), host capability broker, `.bmext` bundle packaging, lifecycle states, and error isolation model inside `:extensions` (`:extensions:api` and `:extensions:runtime`).

The core security invariant is non-negotiable: **extensions MUST NOT execute arbitrary untrusted `.dex` bytecode or unrestricted JVM/JNI code inside the host app's permission boundary.**

---

## 2. Architecture

### 2.1 Dual-Mode Sandboxed Runtime

Instead of `DexClassLoader`, extensions execute through one of two strictly constrained runtime modes declared in `extension.json`:

1. **`QUICKJS_SANDBOX` (Primary Programmable Runtime):**
   - Uses `quickjs-kt` (`io.github.dokar3:quickjs-kt:1.1.3`/`1.1.4`, MIT QuickJS + Apache-2.0 wrapper) executing ES2023 JavaScript modules inside an isolated QuickJS VM per call/session.
   - **Resource Quotas:** Heap limit `32 MiB`, stack limit `512 KiB`, per-call wall-clock timeout `15 s` via QuickJS interrupt handler + coroutine cancellation.
   - **Zero Ambient Authority:** No `fs`, `fetch`, `XMLHttpRequest`, `WebSocket`, `eval` of remote code (disabled by runtime policy), `Process`, or Android reflection exists unless explicitly bridged by `HostCapabilityBroker`.
   - **Optional Process Isolation (`ADR-003`):** Extensions from external repositories default to running inside an Android `<service android:isolatedProcess="true">` worker process communicating via Parcel/Binder with the host broker, providing kernel-level UID + SELinux isolation on top of the QuickJS VM boundary.
2. **`DECLARATIVE_PIPELINE` (Zero-Code JSON Runtime):**
   - For simple static HTML/JSON/OPDS sites, extensions supply a declarative JSON pipeline (`entrypoint: "pipeline.json"`) describing request templates and CSS/JSONPath extraction selectors executed natively in Kotlin without running any script code.

### 2.2 Extension Lifecycle & Circuit Breaker

```text
[NOT_INSTALLED]
       │ install (verify hash + Ed25519 + compatibility + permissions)
       ▼
[INSTALLED_DISABLED] ◄─── user disable / permission escalation on update
       │ enable
       ▼
[ENABLED] ──(5 consecutive runtime/timeout/crash faults)──► [TRIPPED_QUARANTINED]
```

---

## 3. Interfaces

### 3.1 Kotlin Host Port (`:extensions:api`)

```kotlin
const val CURRENT_EXTENSION_API_VERSION = 1

interface ExtensionPlugin {
    val descriptor: ExtensionDescriptor

    suspend fun getCatalogFeed(feed: CatalogFeed, page: Int): PagedResult<WorkSummary>
    suspend fun search(query: SearchQuery): PagedResult<WorkSummary>
    suspend fun getWorkDetails(externalId: String): WorkDetails
    suspend fun getChapters(externalId: String): List<ChapterSummary>
    suspend fun resolveChapterContent(chapterExternalId: String): ChapterPayload
}
```

### 3.2 Typed Content Payloads (`ChapterPayload`)

An extension never touches the UI or reader engines directly; it returns strictly typed, validated models:

```kotlin
@Serializable
sealed interface ChapterPayload {
    @Serializable
    data class ImagePageList(
        val pages: List<ImagePage>,
        val recommendedDirection: ReadingDirection
    ) : ChapterPayload

    @Serializable
    data class TextDocument(
        val title: String,
        val sanitizedHtmlOrMarkdown: String,
        val languageTag: String
    ) : ChapterPayload

    @Serializable
    data class BinaryAssetDescriptor(
        val downloadUrl: String,
        val format: BinaryFormat, // EPUB or PDF
        val expectedMimeType: String,
        val expectedSha256: String? = null
    ) : ChapterPayload
}
```

### 3.3 JavaScript Entrypoint Contract (`QUICKJS_SANDBOX`)

An extension bundle's `entry.js` exports pure async/sync functions matching `apiVersion = 1`:

```javascript
export function getMetadata() { /* returns ExtensionDescriptor JSON */ }
export async function getCatalogFeed(feed, page) { /* returns PagedResult<WorkSummary> */ }
export async function search(query) { /* returns PagedResult<WorkSummary> */ }
export async function getWorkDetails(externalId) { /* returns WorkDetails */ }
export async function getChapters(externalId) { /* returns ChapterSummary[] */ }
export async function resolveChapterContent(chapterExternalId) { /* returns ChapterPayload */ }
```

### 3.4 Host Capability Broker (`host.*`)

Only capabilities explicitly declared in `extension.json` (`permissions.capabilities`) are bound into the QuickJS global `host` object:

| Capability Flag | Exposed Host API | Host-Enforced Guardrails |
| :--- | :--- | :--- |
| `NETWORK_HTTPS` | `host.http.request({ url, method, headers, body })` | Hostname MUST match `permissions.networkDomains`; HTTPS only; private/loopback/link-local IPs blocked (SSRF defense); redirect targets re-checked; max response `8 MiB`; rate-limited per extension. |
| `HTML_PARSE_HOST` | `host.html.select(html, selector)` / `selectFirst` / `text` / `attr` | Executed in native Kotlin/JVM parser (e.g., Jsoup) with bounded input size to keep extension bundles tiny and safe. |
| `EXTENSION_KV_STORE` | `host.kv.get(key)` / `host.kv.set(key, value)` | Namespaced strictly to `extensionId`; total storage capped at `256 KiB`; never stores user secrets. |
| `AUTH_USER_COOKIE` | Implicit header injection by host HTTP broker | Extension JS CANNOT read raw session cookies/tokens; host broker injects encrypted user-supplied credentials only for matching `networkDomains`. |

### 3.5 `.bmext` Extension Archive Format

A `.bmext` file is a ZIP archive (max `10 MiB` compressed, max `32 MiB` uncompressed, max `128` entries) containing:
- `extension.json` (must conform to `official-repository/schemas/extension-manifest.schema.json`)
- `<entrypoint>` (`entry.js` / `pipeline.json`)
- `icon.png` (optional, max `512x512`, decoded safely without executing SVG scripts)
- `NOTICE` / `LICENSE` (optional attribution)

---

## 4. Data Flow

1. `:catalog` calls `ExtensionManager.search(extensionId, query)`.
2. `ExtensionManager` checks extension is `ENABLED`, not quarantined, and passes `apiVersion` compatibility.
3. `:extensions:runtime` spawns/borrows a sandboxed QuickJS instance (or `isolatedProcess` service for external repos), sets memory & interrupt deadline (`15 s`), and invokes `search(JSON.stringify(query))`.
4. When JS calls `host.http.request(...)`, the host broker validates scheme (`https://`), domain allowlist, rate limit, resolves DNS, validates resolved IP is public unicast, executes the call via shared `OkHttpClient`, and returns sanitized status/headers/body text.
5. JS returns JSON -> Kotlin deserializes via `kotlinx-serialization` with strict schema checks -> invalid payloads fail cleanly into `ExtensionResult.Failure(ExtensionError)` without affecting other extensions or crashing the app.

---

## 5. Dependencies

- `io.github.dokar3:quickjs-kt` (`1.1.3` / `1.1.4`, Apache-2.0 + MIT QuickJS) — subject to Phase 1 16 KB ELF alignment verification on Android 15/16.
- `org.jsoup:jsoup` (MIT) — host-side HTML CSS selector parsing (`HTML_PARSE_HOST`).
- `com.squareup.okhttp3:okhttp` (`5.5.1`, Apache-2.0) — underlying HTTP transport inside host capability broker.
- `org.jetbrains.kotlinx:kotlinx-serialization-json` (`1.8.0+`, Apache-2.0).

---

## 6. Security Considerations

- **No Dynamic Code Loading:** `eval` / `Function()` on network-fetched strings is blocked inside the sandbox bootstrap; extension bundles are immutable once signed and verified.
- **No Raw Credential Exposure:** Extensions declaring `AUTH_USER_COOKIE` never receive cookie values in JS memory; the host injects them exclusively to allowlisted domains.
- **Anti-SSRF & Anti-Zip-Slip:** Enforced on every network request, redirect hop, and `.bmext` extraction (`docs/SECURITY_MODEL.md`).
- **Crash & Infinite-Loop Isolation:** Interrupt timers and memory caps ensure a runaway `while(true)` or memory bomb terminates only that sandbox invocation and increments the extension's circuit-breaker counter.

---

## 7. Known Limitations

- **QuickJS Native Binary Footprint & 16 KB Alignment:** `quickjs-kt` bundles JNI binaries (`arm64-v8a`, `armeabi-v7a`, `x86_64`); Phase 1 must verify ELF 16 KB alignment with `targetSdk = 36` or evaluate compiling/updating NDK r27+ binaries / using pure-JVM Wasm (`Chicory`/`Endive`) if misaligned.
- **Cloudflare / Anti-Bot Gating:** Host HTTP broker is non-interactive headless HTTP; sources protected by interactive anti-bot challenges or CAPTCHAs cannot and must not be bypassed automatically.
- **Single-Threaded Sandbox Execution:** Each QuickJS VM instance executes one call at a time; concurrent chapter/page calls use a bounded sandbox pool or stateless invocation.

---

## 8. Testing Requirements

1. **Sandbox Boundary Tests:** Verify JS cannot access global `eval` of unauthorized files, infinite loops abort within `<= 15 s` + grace margin, and heap explosions abort cleanly without crashing the host JVM process.
2. **Capability Enforcement Tests:** Verify calling `host.http.request` for an undeclared domain, `http://127.0.0.1`, `http://169.254.169.254`, or `file:///etc/hosts` is immediately rejected.
3. **Contract Serialization Tests:** Verify malformed JSON returned by a mock faulty extension maps to typed `ExtensionError.MalformedResponse` and triggers circuit-breaker quarantine after 5 consecutive faults.
4. **Manifest Schema Validation:** Verify every sample `extension.json` validates against `official-repository/schemas/extension-manifest.schema.json`.
