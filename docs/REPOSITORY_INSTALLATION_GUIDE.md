# Repository Installation Guide (Android App)

## Official Repository Details

- **Name:** `Books & Manhwa Official Repository`
- **Manifest URL:** `https://3bclam.github.io/books-manhwa-platform/official/v1/repository.json`
- **Health Endpoint:** `https://3bclam.github.io/books-manhwa-platform/official/v1/health.json`
- **Key ID:** `official-2027-01`
- **Pinned Key Fingerprint:** `sha256:e8adb04d5fa7c54fdf1d8143dea356709db5e2863f017cbf76f6395ccb534cdf`

## Option 1 — One-Tap Setup

1. Open **Books & Manhwa**.
2. Go to **Settings → Repository manager**.
3. Tap **Add & Sync Official Repository** on the top banner card.
4. Wait for status to turn **Verified & healthy** (the app checks the manifest schema, RFC 8785 JCS canonicalization, Ed25519 signature against the pinned official key, and `health.json`).
5. Go back and open **Extension manager** to browse extensions grouped by **Arabic Books**, **English Books**, and **Manga & Manhwa**.

## Option 2 — Manual URL Entry

1. Open **Settings → Repository manager** and tap **`+`**.
2. Enter:
   - **Repository name:** `Books & Manhwa Official Repository`
   - **Manifest URL:** `https://3bclam.github.io/books-manhwa-platform/official/v1/repository.json`
3. Tap **Add**, then tap **Verify & Sync**.
   *(The app automatically recognizes the official manifest URL and enforces pinned-key verification — never weaker TOFU trust.)*
4. Open **Extension manager**, install the extensions you want, and search from **Discover**.

## Installing & Using Extensions

- Tap **Install** on any extension. The app downloads the `.bmext` bundle over HTTPS, verifies its exact byte size, SHA-256 hash, Ed25519 signature, zip safety, and inner `extension.json` permissions before activating it.
- **Arabic Books:** Search `"كليلة"` or `"المعلقات"` via **Arabic Wikisource** (RTL online reading + EPUB download) or search Arabic public-domain works via **Archive.org Arabic**.
- **English Books:** Search `"pride"` via **Archive.org Gutenberg (English)** or **Project Gutenberg (Gutendex)**.
- **Manga & Manhwa:** Search `"pepper"` (or filter **Arabic** / **English**) via **Pepper&Carrot (CC-BY 4.0 Webcomic)**, pick an episode, choose **Arabic (RTL)** or **English**, and read in Vertical Strip / RTL / LTR modes!

## External Repositories

You can still add third-party HTTPS repositories using `+`. External repositories use **Trust On First Use (TOFU)**: the app displays the publisher name, extension count, key ID, and SHA-256 fingerprint for explicit approval before pinning. If a pinned external key changes later, sync blocks with **Signature mismatch!**.
