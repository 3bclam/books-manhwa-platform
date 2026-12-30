# Security Model — Books & Manhwa Platform

## 1. Purpose

This document defines the threat model, trust boundaries, cryptographic verification pipeline, runtime sandbox controls, network/storage safeguards, and incident/revocation controls protecting users of **Books & Manhwa Platform**.

---

## 2. Architecture

### 2.1 Trust Boundaries

```text
┌─────────────────────────────────────────────────────────────────────────┐
│ HOST APPLICATION (Trusted Core — Android UID, Room DB, Tink Keystore)  │
│  ┌──────────────┐   ┌──────────────────┐   ┌─────────────────────────┐ │
│  │ Compose UI & │   │ :core:security   │   │ :core:network           │ │
│  │ Readers      │   │ (Ed25519, Zip,   │   │ (HTTPS-only OkHttp,     │ │
│  │ (Sanitized)  │   │  HTML Sanitizer) │   │  SSRF IP Guard, Pinning)│ │
│  └──────┬───────┘   └────────┬─────────┘   └────────────┬────────────┘ │
│         │                    │                          │              │
│         ▼                    ▼                          ▼              │
│  ┌──────────────────────────────────────────────────────────────────┐  │
│  │ Host Capability Broker (:extensions:runtime)                     │  │
│  │ - Allowlist domain enforcement   - Rate limit & max response cap │  │
│  │ - Origin-safe redirect stripping - Timeouts & low-RAM budgets    │  │
│  │ - (AUTH_USER_COOKIE DEFERRED from Phase 2 v1)                    │  │
│  └───────────────────────────────┬──────────────────────────────────┘  │
└──────────────────────────────────┼──────────────────────────────────────┘
                                   │ Direct Kotlin (default) or opt-in IPC (future)
┌──────────────────────────────────▼──────────────────────────────────────┐
│ UNTRUSTED EXTENSION SANDBOX                                             │
│  - Default: DECLARATIVE_PIPELINE (zero-code JSON, no VM/native .so)     │
│  - Optional/gated: QUICKJS_SANDBOX (if PSS + stability + 16KB pass)     │
│  - Zero filesystem / raw socket / Dalvik .dex / raw credential access   │
└─────────────────────────────────────────────────────────────────────────┘
```

### 2.2 Threat Model Matrix

| Threat | Attack Vector | Mitigation |
| :--- | :--- | :--- |
| **Arbitrary Code Execution** | Malicious extension loads native `.so` or `.dex` | Default `DECLARATIVE_PIPELINE` (zero-code JSON) or optional gated `QUICKJS_SANDBOX`; `DexClassLoader` / JNI loading from extensions is non-existent. |
| **SSRF against Non-Global / Special-Purpose IPs** | Extension crafts non-global IPv4/IPv6, transition addresses (`2002::`, Teredo `2001::`, NAT64 `64:ff9b::`), IPv4-mapped `::ffff:...`, or redirects there | `:core:network` rejects **all** non-global-unicast and special-purpose IPv4/IPv6 addresses (RFC 6890 / RFC 8190), resolves DNS once via `SsrfSafeDns`, and revalidates HTTPS + DNS/IP + domain allowlist on every redirect hop. |
| **Cross-Origin / Ambient Credential Leakage** | `302` redirects cross-origin carrying auth headers, `Set-Cookie` replay, or `401`/`407` auto-auth challenges | Untrusted repo/extension clients enforce `CookieJar.NO_COOKIES`, `Authenticator.NONE`, and `proxyAuthenticator(Authenticator.NONE)` with zero implicit credential injection on redirects or retries; `BoundedRedirectExecutor` strips `Cookie`, `Cookie2`, `Authorization`, and `Proxy-Authorization` whenever origin `(scheme, host, effectivePort)` changes. |
| **Zip Slip & Zip Bomb** | Crafted `.bmext`, `.cbz`, or `.epub` containing `../../` paths or 10 GB compressed payload | `:core:security` `SafeArchiveExtractor` validates canonical target prefix (`destDir.canonicalPath`), rejects symlinks, enforces entry count & uncompressed byte limits (`<= 32 MiB` for `.bmext`). |
| **Supply-Chain Tampering** | Compromised CDN/mirror modifies `.bmext` or `repository.json` | Ed25519 signature over canonical `repository.json` + per-bundle SHA-256 + Ed25519 `bundleSignatureBase64` checked against pinned key. |
| **Permission Escalation via Update** | Previously harmless extension silently adds `networkDomains: ["evil.tld"]` or `AUTH_USER_COOKIE` | Auto-update engine diffs `new.permissions` vs `installed.permissions`; any expansion aborts silent install and requires explicit user consent. |
| **Malicious Content (XSS / Malformed PDF / Image OOM)** | Crafted HTML book chapter `<script>`, PDF exploit, or `10000x50000` PNG bomb | Text/HTML chapters pass allowlist sanitizer before display; Readium WebView disables external script/network access; image decoder checks bounds/header dimensions prior to full bitmap allocation; PDF engine isolation (`SandboxedPdfLoader` where supported). |
| **Credential Theft** | Extension tries to exfiltrate user session cookie | **`AUTH_USER_COOKIE` is deferred from Phase 2 v1.** Raw cookies, passwords, and tokens are never exposed to extension code; authenticated sources require a future dedicated credential-isolation design and explicit user consent. |

---

## 3. Interfaces

### 3.1 Security Primitives (`:core:security`)

- `Ed25519Verifier.verify(publicKeyBase64: String, payload: ByteArray, signatureBase64: String): Boolean`
- `JsonCanonicalizer.canonicalize(jsonObject: JsonObject): ByteArray` (RFC 8785 JCS)
- `SsrfNetworkGuard.validateUrlAndResolvedAddresses(url: HttpUrl, dns: Dns, allowedDomains: Set<String>): GuardResult`
- `SafeArchiveExtractor.extractSafely(zipStream: InputStream, targetDir: File, policy: ArchivePolicy): ExtractResult`
- `HtmlSanitizer.sanitizeChapterHtml(rawHtml: String): String` (allows safe prose/heading/list/table/ruby/dir/lang tags; strips `<script>`, `<iframe>`, `<object>`, `on*` event attributes, `javascript:` URIs)

---

## 4. Data Flow

1. **Repository & Bundle Trust Verification:**
   - Official Repository public key is compiled into `:core:security` (and supports key rotation only via `previousKeyRotationProof` signed by the pinned key).
   - External Repository key is pinned on first install (TOFU).
   - Bundle install pipeline: `HTTPS Download -> SHA-256 Digest Check -> Ed25519 Signature Check -> SafeArchiveExtractor (.bmext) -> Manifest Cross-Check (manifest == repo entry) -> Install`.
2. **Runtime Network Inspection:**
   - Extension calls `host.http.request(req)` -> Host verifies capability `NETWORK_HTTPS` -> checks hostname matches `permissions.networkDomains` (wildcard `*.domain.com` matches subdomains only, never bare `*`) -> client enforces `CookieJar.NO_COOKIES`, `Authenticator.NONE`, and `proxyAuthenticator(Authenticator.NONE)` (zero implicit credentials on redirects or retries) -> custom OkHttp `SsrfSafeDns` resolves IPs once and **default-denies** anything not confidently globally routable per the **IANA IPv4 & IPv6 Special-Purpose Address Registries** (RFC 6890 / RFC 8190, `::ffff:` IPv4-mapped, Teredo `2001::/32`, 6to4 `2002::/16`, NAT64 `64:ff9b::/96` & `64:ff9b:1::/48`, `::/96`, `::ffff:0:0:0/96`, `100::/64`, `2001:db8::/32`, `fec0::/10`, `fc00::/7`, `fe80::/10`, `ff00::/8`, `192.0.0.0/24`, `192.0.2.0/24`, `192.88.99.0/24`, `198.18.0.0/15`, `198.51.100.0/24`, `203.0.113.0/24`, `224.0.0.0/4`, `240.0.0.0/4`, `255.255.255.255/32`, non-standard numeric IPv4 literals, etc.) -> disables automatic redirects (`followRedirects = false`, `followSslRedirects = false`) -> manual bounded redirect loop (`max 5` hops) revalidating HTTPS, domain allowlist, and DNS/IP policy on every hop, and stripping `Cookie`, `Cookie2`, `Authorization`, and `Proxy-Authorization` whenever redirect origin `(scheme, host, effectivePort)` changes.
   - **IP Registry Maintenance:** Re-check IANA IPv4/IPv6 Special-Purpose Address Registries on each minor release and during Phase 2/7 security audits; record reviewed revision date in policy test metadata.

---

## 5. Dependencies

- **Google Tink Android (`com.google.crypto.tink:tink-android`):** Apache-2.0; handles Ed25519 verification across API 24–36 cleanly and Android Keystore-backed AEAD encryption for DataStore.
- **OkHttp (`5.5.1`):** Provides custom `Dns` hook and redirect control for SSRF mitigation.
- **Jsoup (MIT) / OWASP-style Allowlist Safelist:** Strips dangerous HTML from online book chapters before rendering.

---

## 6. Security Considerations

- **No Telemetry / Tracking SDKs:** Core app includes zero ad/analytics trackers.
- **Private Repo & Build Hygiene:** Signing keystores (`*.jks`, `*.keystore`), `keystore.properties`, `local.properties`, and official repository private Ed25519 signing keys MUST NEVER be stored inside the repository or committed to Git.
- **External Repository Warning UX:** Users adding external repositories see an explicit non-dismissible trust tier badge (`External — Unverified by Platform`).
- **Clear-Text Traffic Disabled:** Android `usesCleartextTraffic="false"` in `AndroidManifest.xml` globally (`network_security_config.xml` restricts traffic to HTTPS with system CAs).

---

## 7. Known Limitations

- **OS Process Sandbox Overhead:** Spawning an `isolatedProcess` service per extension adds ~15–25 MB PSS overhead on modest devices; therefore, **`isolatedProcess` is NOT required per extension** and `DECLARATIVE_PIPELINE` is the default low-memory runtime (`QUICKJS_SANDBOX` remains optional and gated by memory, stability, and 16 KB alignment checks).
- **Image/PDF C++ Parser Surface:** Native decoding libraries (`libjpeg`/`libwebp`/`Pdfium` if chosen) run native C/C++ code; mitigated via strict input size caps, `isolatedProcess` (`androidx.pdf`), and timely dependency updates.
- **DNS Rebinding Window:** Mitigated by resolving DNS once in our custom OkHttp `Dns` implementation, verifying every returned IP, and connecting directly using those verified `InetAddress` instances rather than re-resolving inside the socket layer.

---

## 8. Testing Requirements

1. **Cryptographic Vector Tests:** Verify `Ed25519Verifier` and `JsonCanonicalizer` pass official RFC 8032 and RFC 8785 test vectors.
2. **SSRF Red-Team Unit Tests:** Test `127.0.0.1`, `[::1]`, `10.0.0.1`, `172.16.0.1`, `192.168.1.1`, `100.64.0.1`, `169.254.169.254`, `http://` downgrade, `file://`, and 302 redirect from allowed domain to `127.0.0.1` — all MUST fail.
3. **Archive Attack Tests:** Test `../../evil`, symlink entries, and zip bombs exceeding `maxUncompressedBytes` — all MUST fail cleanly without writing outside `targetDir`.
4. **XSS Sanitizer Tests:** Test `<script>`, `<img onerror=...>`, `<a href="javascript:...">` inside online book text — all MUST be stripped while preserving Arabic `dir="rtl"` attributes.
