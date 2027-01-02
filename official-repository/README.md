# Books & Manhwa Official Extension Repository

The official, cryptographically signed extension repository (`org.booksmanhwa.official`) for **Books & Manhwa Platform**.

- **Published HTTPS Manifest URL:** `https://3bclam.github.io/books-manhwa-platform/official/v1/repository.json`
- **Health Endpoint:** `https://3bclam.github.io/books-manhwa-platform/official/v1/health.json`
- **Base URL:** `https://3bclam.github.io/books-manhwa-platform/official/v1/`
- **Pinned Ed25519 Key ID:** `official-2027-01`
- **Public Key Fingerprint:** `sha256:e8adb04d5fa7c54fdf1d8143dea356709db5e2863f017cbf76f6395ccb534cdf`

## Published Extensions (`v1.0.0`, `apiVersion = 1`, `DECLARATIVE_PIPELINE`)

| Extension ID | Name | Category | Languages | Upstream Source & License |
| :--- | :--- | :--- | :--- | :--- |
| `org.booksmanhwa.ext.arabic_wikisource` | Arabic Wikisource | Arabic Books (`BOOK_TEXT`, `BOOK_EPUB`) | `ar` (RTL) | `ar.wikisource.org` + `ws-export.wmcloud.org` (Public Domain / CC-BY-SA 4.0) |
| `org.booksmanhwa.ext.archive_arabic_pd` | Archive.org Arabic (Public Domain) | Arabic Books (`BOOK_EPUB`, `BOOK_PDF`) | `ar` (RTL) | `archive.org` filtered strictly to `licenseurl:*publicdomain*` without DRM/lending |
| `org.booksmanhwa.ext.english_gutenberg` | Project Gutenberg (Gutendex) | English Books (`BOOK_EPUB`, `BOOK_TEXT`) | `en` (LTR) | `gutendex.com` + `gutenberg.org` (US Public Domain) |
| `org.booksmanhwa.ext.archive_gutenberg_en` | Archive.org Gutenberg (English) | English Books (`BOOK_EPUB`, `BOOK_PDF`, `BOOK_TEXT`) | `en` (LTR) | `archive.org` `collection:gutenberg` mirror (US Public Domain) |
| `org.booksmanhwa.ext.peppercarrot_comics` | Pepper&Carrot (CC-BY 4.0 Webcomic) | Manga & Manhwa (`MANHWA`, `MANGA`) | `en`, `ar` (RTL) | `www.peppercarrot.com` by David Revoy (CC-BY 4.0) |

> **Note on MangaDex:** `api.mangadex.org` was probed and found unreachable (`HTTP 000` TLS/connection failure) from the local network and involves third-party scanlation copyright/AUP restrictions. It is intentionally excluded from the official repository.

## Structure

- `schemas/` — Draft 2020-12 JSON Schemas (`repository-manifest.schema.json`, `extension-manifest.schema.json`).
- `keys/official-public-key.json` — Public Ed25519 verification key **only**.
- `repository-config.json` — Repository identity, HTTPS base URL, and publisher metadata.
- `extensions/` — Source manifests (`extension.json`), declarative `pipeline.json`, and `NOTICE` attribution files.
- `scripts/build_and_sign.py` — Deterministic `.bmext` builder and Ed25519 RFC 8785 JCS signer.
- `scripts/verify_repo.py` — Independent schema, signature, hash, tamper, and live HTTPS verifier.

See [CONTRIBUTING.md](CONTRIBUTING.md), [SECURITY.md](SECURITY.md), [Official Repository Setup](../docs/OFFICIAL_REPOSITORY_SETUP.md), [Extension Development](../docs/EXTENSION_DEVELOPMENT.md), and [Installation Guide](../docs/REPOSITORY_INSTALLATION_GUIDE.md).
