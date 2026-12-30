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
│  │ - Encrypted auth injection       - 15s timeout & 32MiB heap cap  │  │
│  └───────────────────────────────┬──────────────────────────────────┘  │
└──────────────────────────────────┼──────────────────────────────────────┘
                                   │ Binder / IPC (isolatedProcess=true for external)
┌──────────────────────────────────▼──────────────────────────────────────┐
│ UNTRUSTED EXTENSION SANDBOX (QuickJS VM / Declarative JSON Engine)      │
│  - Zero filesystem access    - Zero raw socket access                   │
│  - Zero Dalvik/ART/.dex load - Zero cross-extension or DB visibility    │
└─────────────────────────────────────────────────────────────────────────┘
```

### 2.2 Threat Model Matrix

| Threat | Attack Vector | Mitigation |
| :--- | :--- | :--- |
| **Arbitrary Code Execution** | Malicious extension loads native `.so` or `.dex` | Only `QUICKJS_SANDBOX` or `DECLARATIVE_PIPELINE` permitted; `DexClassLoader` / JNI loading from extensions is non-existent. |
| **SSRF against LAN / Localhost** | Extension crafts URL `http://127.0.0.1:8080` or `169.254.169.254` or redirects there | Host HTTP broker blocks non-HTTPS, resolves DNS, rejects loopback/RFC1918/link-local/ULA IPs before socket connect, and re-validates every HTTP redirect hop. |
| **Zip Slip & Zip Bomb** | Crafted `.bmext`, `.cbz`, or `.epub` containing `../../` paths or 10 GB compressed payload | `:core:security` `SafeArchiveExtractor` validates canonical target prefix (`destDir.canonicalPath`), rejects symlinks, enforces entry count & uncompressed byte limits (`<= 32 MiB` for `.bmext`). |
| **Supply-Chain Tampering** | Compromised CDN/mirror modifies `.bmext` or `repository.json` | Ed25519 signature over canonical `repository.json` + per-bundle SHA-256 + Ed25519 `bundleSignatureBase64` checked against pinned key. |
| **Permission Escalation via Update** | Previously harmless extension silently adds `networkDomains: ["evil.tld"]` or `AUTH_USER_COOKIE` | Auto-update engine diffs `new.permissions` vs `installed.permissions`; any expansion aborts silent install and requires explicit user consent. |
| **Malicious Content (XSS / Malformed PDF / Image OOM)** | Crafted HTML book chapter `<script>`, PDF exploit, or `10000x50000` PNG bomb | Text/HTML chapters pass allowlist sanitizer before display; Readium WebView disables external script/network access; image decoder checks bounds/header dimensions prior to full bitmap allocation; PDF engine isolation (`SandboxedPdfLoader` where supported). |
| **Credential Theft** | Extension tries to exfiltrate user session cookie | `AUTH_USER_COOKIE` cookies reside in Tink-encrypted DataStore; broker injects `Cookie` header only on allowlisted `networkDomains` and never exposes cookies to extension JS. |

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
   - Extension calls `host.http.request(req)` -> Host verifies capability `NETWORK_HTTPS` -> checks hostname matches `permissions.networkDomains` (wildcard `*.domain.com` matches subdomains only, never bare `*`) -> custom OkHttp `Dns` + `EventListener` resolves IPs, rejects private/reserved ranges (`InetAddress.isLoopbackAddress`, `isSiteLocalAddress`, `isLinkLocalAddress`, `isMulticastAddress`, IPv6 ULA `fc00::/7`, CGNAT `100.64.0.0/10`) -> disables automatic cross-domain redirects (`followRedirects = false`, manual bounded redirect loop re-checking allowlist and IP guard).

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

- **OS Process Sandbox Overhead:** On low-RAM API 24–28 devices, spawning an `isolatedProcess` service adds ~15–25 MB RAM overhead; `ADR-003` allows a user toggle for low-RAM fallback while keeping QuickJS VM isolation mandatory.
- **Image/PDF C++ Parser Surface:** Native decoding libraries (`libjpeg`/`libwebp`/`Pdfium` if chosen) run native C/C++ code; mitigated via strict input size caps, `isolatedProcess` (`androidx.pdf`), and timely dependency updates.
- **DNS Rebinding Window:** Mitigated by resolving DNS once in our custom OkHttp `Dns` implementation, verifying every returned IP, and connecting directly using those verified `InetAddress` instances rather than re-resolving inside the socket layer.

---

## 8. Testing Requirements

1. **Cryptographic Vector Tests:** Verify `Ed25519Verifier` and `JsonCanonicalizer` pass official RFC 8032 and RFC 8785 test vectors.
2. **SSRF Red-Team Unit Tests:** Test `127.0.0.1`, `[::1]`, `10.0.0.1`, `172.16.0.1`, `192.168.1.1`, `100.64.0.1`, `169.254.169.254`, `http://` downgrade, `file://`, and 302 redirect from allowed domain to `127.0.0.1` — all MUST fail.
3. **Archive Attack Tests:** Test `../../evil`, symlink entries, and zip bombs exceeding `maxUncompressedBytes` — all MUST fail cleanly without writing outside `targetDir`.
4. **XSS Sanitizer Tests:** Test `<script>`, `<img onerror=...>`, `<a href="javascript:...">` inside online book text — all MUST be stripped while preserving Arabic `dir="rtl"` attributes.
