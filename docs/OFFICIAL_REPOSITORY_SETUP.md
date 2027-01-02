# Official Extension Repository Setup & Operations

## Hosting & Endpoints

The official repository (`org.booksmanhwa.official`) is published via **GitHub Pages** from the `gh-pages` branch of `https://github.com/3bclam/books-manhwa-platform`.

- **Manifest URL:** `https://3bclam.github.io/books-manhwa-platform/official/v1/repository.json`
- **Health Endpoint:** `https://3bclam.github.io/books-manhwa-platform/official/v1/health.json`
- **Base URL:** `https://3bclam.github.io/books-manhwa-platform/official/v1/`
- **Immutable Bundle Path:** `https://3bclam.github.io/books-manhwa-platform/official/v1/bundles/<id>-<versionName>.bmext`

## Signing Key Custody

- **Key ID:** `official-2027-01`
- **Algorithm:** Ed25519 (raw 32-byte public key, RFC 8785 JCS canonicalization)
- **Public Key (Base64):** `ot9C7FRNw8lupkfMvIN7OgT15XOHifNAzy/mX9z92L8=`
- **SHA-256 Fingerprint:** `sha256:e8adb04d5fa7c54fdf1d8143dea356709db5e2863f017cbf76f6395ccb534cdf`
- **GitHub Actions Secret:** `OFFICIAL_REPO_ED25519_PRIVATE_KEY` (raw 32-byte private seed, Base64-encoded).

## Key Generation & Backup (for Rotation / Recovery)

1. Generate a fresh Ed25519 keypair offline using JDK 17 (`KeyPairGenerator.getInstance("Ed25519")`) or Python `cryptography`:
   ```python
   import base64, hashlib
   from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
   from cryptography.hazmat.primitives.serialization import Encoding, PrivateFormat, PublicFormat, NoEncryption

   priv = Ed25519PrivateKey.generate()
   seed = priv.private_bytes(Encoding.Raw, PrivateFormat.Raw, NoEncryption())
   pub = priv.public_key().public_bytes(Encoding.Raw, PublicFormat.Raw)
   print("PUBLIC_KEY_B64=", base64.b64encode(pub).decode())
   print("FINGERPRINT=sha256:" + hashlib.sha256(pub).hexdigest())
   # Store base64.b64encode(seed) ONLY in your encrypted vault and GitHub Actions Secret!
   ```
2. Back up the encrypted seed in an offline vault / password manager.
3. Update `OFFICIAL_REPO_ED25519_PRIVATE_KEY` via `gh secret set OFFICIAL_REPO_ED25519_PRIVATE_KEY`.
4. Pin the new public key in `OfficialRepositoryConfig.kt` and update `official-repository/keys/official-public-key.json`.

## Publishing Pipeline

Workflow: `.github/workflows/publish-official-repo.yml`
- Triggers: `push` to `main` touching `official-repository/**` or workflow file, plus manual `workflow_dispatch`.
- Permissions: `contents: write` (publishes signed static artifacts to `gh-pages` only).
- Gates: Draft 2020-12 schema check, private-key scan, deterministic `.bmext` build, Ed25519 signing, independent `verify_repo.py` verification (RFC 8785 vectors, tamper rejection, SHA-256, zip-slip/symlink checks), immutable bundle publishing (`cp -n`), and live HTTPS post-deployment verification.
- Any failure blocks publication.

## GitHub Pages Permissions Required

- Repository must be `PUBLIC` (or GitHub Pro/Team for private Pages).
- GitHub Pages configured to serve branch `gh-pages` at `/ (root)`.
- Workflow token requires `contents: write` (already granted in repository Actions settings).
- Notice: `gh-pages` branch holds **signed static assets only** — never source code or secrets.

## Upstream Source Decisions & Limitations

- **Arabic Wikisource (`ar.wikisource.org` + `ws-export.wmcloud.org`):** Public domain / CC-BY-SA 4.0; verified live (`200 OK` JSON + `200 application/epub+zip`).
- **Archive.org Arabic Public Domain (`archive.org`):** Strictly filtered to `licenseurl:*publicdomain*` and excludes `inlibrary` / `printdisabled` lending items (`1,965+` EPUBs).
- **Project Gutenberg (`gutendex.com`) & Archive.org Gutenberg Mirror (`archive.org`):** Public domain in the USA; Archive.org mirror provides fast reliable access when `gutendex.com` experiences backend timeouts.
- **Pepper&Carrot (`www.peppercarrot.com`):** Open-source webcomic by David Revoy under **CC-BY 4.0** (`39` English, `8` Arabic RTL episodes, `200 OK` on covers and page JPEGs).
- **MangaDex (`api.mangadex.org`) — Excluded:** Returned `HTTP 000` (TLS/connection unreachable from our local network) and has non-commercial/scanlation attribution/third-party copyright considerations. Not shipped in the official repository.
