# Contributing to the Official Extension Repository

Thank you for helping grow the open-access catalog of **Books & Manhwa Platform**!

## Copyright & Licensing Rules (Mandatory)

- Only submit **public-domain**, **Creative Commons**, **open-access**, or **explicitly licensed** sources.
- Do **not** submit extensions that bypass authentication, DRM, paywalls, CAPTCHAs, or borrowing gates.
- Do **not** commit copyrighted books, chapter images, or private signing keys to this repository.
- Include a `NOTICE` file attributing the upstream source and license in every extension directory.

## Adding or Updating an Extension

1. Create a folder under `official-repository/extensions/<slug>/` containing:
   - `extension.json` conforming to `official-repository/schemas/extension-manifest.schema.json`
   - `pipeline.json` (must use `DECLARATIVE_PIPELINE` and HTTPS URLs only)
   - `NOTICE` (attribution and copyright notice)
2. Use the minimum required `permissions.networkDomains` (exact hostnames or `*.domain.tld`; never `*`).
3. Use only v1 capabilities (`NETWORK_HTTPS`, `HTML_PARSE_HOST`, `EXTENSION_KV_STORE`; `AUTH_USER_COOKIE` is deferred).
4. Strictly increment `versionCode` (integer) and `versionName` (SemVer) on every update so anti-rollback checks pass.
5. Open a pull request. CI runs schema checks, secret scanning, and tests before any signed release can publish.

## Reporting Broken Sources

Open a GitHub Issue using the `Extension or Repository Issue` template with:
- Extension ID and version
- App version (`v0.2.0-beta1` / Build `2`)
- Exact error message shown in the app
- Sample search query that failed
