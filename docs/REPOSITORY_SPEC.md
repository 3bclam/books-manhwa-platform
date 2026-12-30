# Repository & Distribution Specification — Books & Manhwa Platform

## 1. Purpose

This document defines the architecture, manifest schemas, compatibility validation, health checking, trust tiers, and automatic extension update protocol for both the **Official Repository** and user-added **External Repositories** (`:repository` and `official-repository/`).

---

## 2. Architecture

### 2.1 Dual Trust-Tier Repository Ecosystem

| Aspect | Official Repository | External Repositories |
| :--- | :--- | :--- |
| **Ownership** | Managed by the Project Owner | Third-party / self-hosted by user |
| **Discovery** | Pre-configured default HTTPS index | Explicitly added by user via HTTPS URL |
| **Key Verification** | Pinned Ed25519 public key bundled in app | Trust On First Use (TOFU) public key pinning |
| **Sandboxing** | QuickJS / Declarative Sandbox | QuickJS / Declarative Sandbox + `isolatedProcess` default |
| **Namespace Protection** | Canonical IDs (`org.booksmanhwa.ext.*` reserved) | Forbidden from claiming reserved official prefix or overwriting official IDs |
| **Auto-Update Policy** | Automatic when permissions unchanged | Automatic only if opt-in enabled & key + permissions unchanged |

### 2.2 Versioning & Compatibility Rules

- **`schemaVersion`**: Integer manifest format version (currently `1`). Unsupported future versions fail cleanly with "Update App Required".
- **`versionCode`**: Strictly increasing integer per extension (`newVersionCode > installedVersionCode` required for updates; downgrades blocked).
- **`versionName`**: SemVer string (`MAJOR.MINOR.PATCH`) for human UI display.
- **`apiVersion`**: Must fall within the app's supported `[MIN_SUPPORTED_API, CURRENT_EXTENSION_API_VERSION]` window (`[1, 1]` initially).
- **`minAppVersionCode` / `maxAppVersionCode`**: Optional bounds checked against `BuildConfig.VERSION_CODE`.

---

## 3. Interfaces

### 3.1 Repository Manifest (`repository.json`)

Schema enforced by `official-repository/schemas/repository-manifest.schema.json`. Canonical example:

```json
{
  "schemaVersion": 1,
  "repositoryId": "org.booksmanhwa.official",
  "name": "Books & Manhwa Official Repository",
  "description": "Curated, signed official content extensions.",
  "publisher": {
    "name": "Books & Manhwa Platform",
    "website": "https://example.invalid/books-manhwa"
  },
  "baseUrl": "https://repo.example.invalid/official/v1/",
  "healthEndpoint": "https://repo.example.invalid/official/v1/health.json",
  "signing": {
    "algorithm": "Ed25519",
    "keyId": "official-2026-main",
    "publicKeyBase64": "<base64-ed25519-spki-public-key>"
  },
  "generatedAt": "2026-12-30T12:00:00Z",
  "minAppVersionCode": 1,
  "extensions": [
    {
      "id": "org.booksmanhwa.ext.sample_catalog",
      "name": "Sample Catalog",
      "summary": "Public-domain EPUB and web-book catalog.",
      "versionName": "1.0.0",
      "versionCode": 1,
      "apiVersion": 1,
      "minAppVersionCode": 1,
      "runtimeType": "QUICKJS_SANDBOX",
      "contentKinds": ["BOOK_EPUB", "BOOK_TEXT"],
      "languages": ["en", "ar"],
      "nsfw": false,
      "deprecated": false,
      "packageUrl": "https://repo.example.invalid/official/v1/bundles/sample_catalog-1.0.0.bmext",
      "sha256": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
      "sizeBytes": 24576,
      "permissions": {
        "networkDomains": ["catalog.example.invalid"],
        "capabilities": ["NETWORK_HTTPS", "HTML_PARSE_HOST"]
      },
      "bundleSignatureBase64": "<base64-ed25519-signature-of-sha256-and-canonical-entry>"
    }
  ],
  "signature": {
    "algorithm": "Ed25519",
    "keyId": "official-2026-main",
    "canonicalization": "RFC8785-JCS",
    "sigBase64": "<base64-ed25519-signature-over-canonical-manifest-without-signature-field>"
  }
}
```

### 3.2 Extension Manifest (`extension.json` inside `.bmext`)

Schema enforced by `official-repository/schemas/extension-manifest.schema.json`. The inner `extension.json` MUST match the repository entry's `id`, `versionCode`, `apiVersion`, `runtimeType`, and `permissions` byte-for-byte in semantics; any mismatch rejects installation.

### 3.3 Repository Health Check Contract (`:repository`)

```kotlin
enum class HealthCheckStatus {
    HEALTHY,            // HTTP 200, valid signature, generatedAt <= 30d old
    DEGRADED,           // Reachable but high latency (>3000ms), stale index (>30d), or partial errors
    UNREACHABLE,        // Network/TLS timeout or HTTP 5xx/4xx
    SIGNATURE_MISMATCH, // Cryptographic failure or unexpected TOFU key change — HARD BLOCK
    INCOMPATIBLE        // Unsupported schemaVersion or minAppVersionCode > app version
}
```

---

## 4. Data Flow

### 4.1 Adding an External Repository

1. User enters repository HTTPS URL (`http://` rejected).
2. `:repository` fetches `repository.json` (max `5 MiB`), parses JSON, verifies RFC 8785 canonical Ed25519 signature against `signing.publicKeyBase64`.
3. App displays repository name, publisher, URL, key fingerprint (SHA-256 of `publicKeyBase64`), and explicit trust warning ("External repositories are not vetted by the platform owner").
4. User confirms -> `RepositoryEntity` stored with pinned `signingPublicKeyBase64` (`EXTERNAL_TOFU`).

### 4.2 Automatic Extension Updates (`WorkManager`)

1. Periodic `ExtensionUpdateWorker` (every 24h, unmetered network constraint by default) refreshes enabled repositories.
2. For each installed extension with `autoUpdate = true`:
   - Locate matching `id` in its originating `repoId` (cross-repo hijacking forbidden).
   - Check `new.versionCode > installed.versionCode` and `apiVersion` compatibility.
   - Compare `new.permissions` vs `installed.permissions`:
     - **If identical or narrowed:** Download `.bmext`, verify `sha256`, verify `bundleSignatureBase64` against the pinned repo public key, verify inner `extension.json` matches index entry, swap bundle atomically.
     - **If any new `networkDomains` or `capabilities` were added:** **HALT auto-update** and notify user for explicit manual permission approval!

---

## 5. Dependencies

- `okhttp` (`5.5.1`) — repository index & bundle transport with conditional ETags (`If-None-Match`) and response size caps.
- `workmanager` (`2.12.0`) — periodic repository health checks and extension auto-update worker.
- `tink-android` / Ed25519 verifier (`:core:security`) — RFC 8785 canonical JSON signature verification.
- `kotlinx-serialization-json` — strict manifest deserialization.

---

## 6. Security Considerations

- **No Cross-Repository Hijacking:** An external repository cannot push updates for an extension originally installed from the Official Repository (or from another external repository with a different key).
- **Anti-Rollback Protection:** `versionCode` must strictly increase; downgrade attacks from compromised mirrors are rejected.
- **No Silent Permission Escalation:** Expanding domain access or adding `AUTH_USER_COOKIE` always interrupts automatic updates and requires manual user consent.
- **TOFU Key Pinning:** If an external repository's `publicKeyBase64` changes without a valid `previousKeyRotationProof` signed by the old key, health status switches to `SIGNATURE_MISMATCH` and updates halt immediately.

---

## 7. Known Limitations

- **RFC 8785 JCS Implementation:** Kotlinx Serialization does not natively emit RFC 8785 JSON Canonicalization Scheme out-of-the-box; `:core:security` must implement or adopt a deterministic JCS canonicalizer verified against RFC 8785 test vectors in Phase 2.
- **Key Revocation Offline Lag:** Compromised extension revocation lists rely on repository index sync (`deprecated: true` or removal + blocklist entry in `repository.json`), which takes effect on the next network refresh.

---

## 8. Testing Requirements

1. **Schema Conformance Tests:** Validate valid/invalid manifests against `official-repository/schemas/*.json`.
2. **Signature & Key Pinning Tests:** Verify tampered `extensions` entries, tampered `versionCode`, key rotation without old-key proof, and cross-repo ID collision are all rejected.
3. **Permission Escalation Update Tests:** Verify adding a single domain to `permissions.networkDomains` blocks silent auto-update and marks `PendingPermissionApproval`.
4. **Health Check Tests:** Mock HTTP 200, 404, 503, >3s latency, stale `generatedAt`, and invalid signature responses to assert exact `HealthCheckStatus` transitions.
