# Extension Development Guide

Books & Manhwa Platform runs extensions natively inside `:extensions:runtime` using **`DECLARATIVE_PIPELINE`** (zero arbitrary `.dex`, zero native `.so`, zero JavaScript VM overhead).

## Bundle Format (`.bmext`)

A `.bmext` file is a deterministic ZIP archive (max `10 MiB` compressed, max `32 MiB` uncompressed, max `128` entries, no symlinks, no `..` traversal) containing:

- `extension.json` — Validated against `official-repository/schemas/extension-manifest.schema.json`.
- `pipeline.json` — Declarative runtime configuration (`mode`, HTTPS URL templates, defaults).
- `NOTICE` — Upstream source attribution and license notice.

## Supported `DECLARATIVE_PIPELINE` Modes

1. **`JSON_API`** — Generic JSON search & details API (used by `english_gutenberg` / Gutendex).
   - Supports `searchUrlTemplate` (`{query}`, `{page}`, `{lang}`), `detailsUrlTemplate` (`{id}`), and `jsonMapping`.
2. **`ARCHIVE_ORG_BOOKS`** — Internet Archive `advancedsearch.php` + `metadata/{id}` API.
   - Automatically skips `private: "true"` files and exposes public `.epub`, `.pdf`, and `.txt` downloads plus `services/img/{id}` covers.
3. **`WIKISOURCE_ARABIC`** — MediaWiki `action=query&list=search` + `action=parse` + optional `epubExportUrlTemplate` (`ws-export.wmcloud.org`).
   - Sends an honest `User-Agent` header (`BooksManhwaPlatform/0.2`), sanitizes HTML to safe RTL reading markup, and supports direct EPUB export.
4. **`PEPPER_CARROT_COMIC`** — Static `episodes.json` webcomic API.
   - Filters `ar` / `en` translations, builds cover URL (`E{NN}P00.jpg`), and resolves ordered page lists (`E{NN}P01..P{total}.jpg`) as `ChapterPayload.ImagePageList` (`RTL` for Arabic, `VERTICAL_STRIP` for English).
5. **`HTML_CSS`** — Jsoup CSS-selector search (bounded to `4 MiB` input).

## Permissions & Security Rules

- Allowed v1 capabilities: `NETWORK_HTTPS`, `HTML_PARSE_HOST`, `EXTENSION_KV_STORE`.
- `AUTH_USER_COOKIE` is **deferred** and rejected by schema validation.
- `networkDomains` must list exact lowercase hostnames or `*.domain.tld` wildcards — never `*` or IP literals.
- Ambient `Cookie`, `Cookie2`, `Authorization`, and `Proxy-Authorization` headers are always stripped by `HostCapabilityBroker`.

## Testing Locally / In CI

```bash
python official-repository/scripts/build_and_sign.py ./build/dist
python official-repository/scripts/verify_repo.py --dist-dir ./build/dist
./gradlew :core:security:test :extensions:runtime:test :repository:test :app:testDebugUnitTest
```
