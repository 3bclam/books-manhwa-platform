# Official Repository Security Policy

## Cryptographic Trust Chain

1. **Algorithm:** Detached Ed25519 signatures over raw **RFC 8785 (JCS)** canonical UTF-8 JSON (excluding the `signature` field) and raw `.bmext` ZIP bytes.
2. **Active Public Key:**
   - **Key ID:** `official-2027-01`
   - **Raw 32-byte Public Key (Base64):** `ot9C7FRNw8lupkfMvIN7OgT15XOHifNAzy/mX9z92L8=`
   - **SHA-256 Fingerprint:** `sha256:e8adb04d5fa7c54fdf1d8143dea356709db5e2863f017cbf76f6395ccb534cdf`
3. **App Pinning:** The Android app pins this exact public key in `OfficialRepositoryConfig.kt` and refuses official manifests signed by any unpinned key (`SIGNATURE_MISMATCH`).
4. **Private Key Storage:** The 32-byte Ed25519 private seed is stored **solely** in GitHub Actions Secret `OFFICIAL_REPO_ED25519_PRIVATE_KEY`. It is never committed, logged, or stored in source control.

## Key Rotation & Compromise Recovery

1. Generate a fresh Ed25519 keypair offline (JDK 17 `KeyPairGenerator.getInstance("Ed25519")` or Python `cryptography`).
2. Back up the encrypted private seed in an offline password manager / hardware vault (never plain Git).
3. Add the new public key to `OfficialRepositoryConfig.PINNED_PUBLIC_KEYS` and ship an app update **before** retiring the old key (or include a valid `previousKeyRotationProof` once supported).
4. Update `official-repository/keys/official-public-key.json` and `OFFICIAL_REPO_ED25519_PRIVATE_KEY` in GitHub Secrets.
5. Trigger `.github/workflows/publish-official-repo.yml` and confirm `verify_repo.py --live-url` passes.

## Runtime & Bundle Hardening

- Zero `.dex` bytecode, native `.so`, or arbitrary JavaScript execution (`DECLARATIVE_PIPELINE` only).
- `SafeArchiveExtractor` blocks path traversal (`..`, backslashes, absolute paths), Unix symlinks, duplicate case-insensitive entries, and zip bombs.
- `verifyExtensionBundle` rejects size mismatches, SHA-256 mismatches, invalid Ed25519 bundle signatures, missing entrypoints, and undeclared permission widening inside `extension.json`.
- `HostCapabilityBroker` strips ambient `Cookie`/`Authorization` headers, enforces per-extension domain allowlists on every redirect hop, blocks non-global IPs (IANA special-purpose policy), and sends an honest `User-Agent`.

## Reporting Vulnerabilities

Do not post exploit keys or sensitive credentials in public issues. Report suspected security vulnerabilities directly to the project owner via GitHub Security Advisories on `3bclam/books-manhwa-platform`.
