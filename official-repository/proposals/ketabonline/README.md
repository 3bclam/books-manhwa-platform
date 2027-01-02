# KetabOnline (جامع الكتب الإسلامية) — Source Integration Proposal

**Status: BLOCKED — rights and upstream API authorization not verified.**  
**Target website:** https://ketabonline.com/ar  
**SDK reference:** https://github.com/ragaeeb/ketab-online-sdk

## What this proposal is

A proposed on-demand connector for the Books & Manhwa Platform. It is not an official KetabOnline integration, does not imply endorsement, and is not yet an installable or published extension.

## Verified distinctions

- The third-party `ketab-online-sdk` repository is MIT-licensed as software.
- The SDK's MIT license does **not** grant a license to KetabOnline's books, scans, metadata, or other site content.
- The website's terms describe personal, non-commercial use restrictions on taking/reproducing/publishing/broadcasting book content outside the service.
- Technical accessibility of an endpoint is not proof of permission to use it from a third-party app.
- No KetabOnline written authorization for third-party API access, extraction, caching, offline storage, or redistribution has been verified.

## Publication gate

Do not add a `ketabonline` directory under `official-repository/extensions/` yet. The official signing builder automatically packages every extension directory found there and includes it in the signed repository manifest. Adding an unapproved connector there would publish it as an official installable extension.

Before implementation/publication, obtain written confirmation from KetabOnline covering:

1. Third-party app access to the public APIs (including the specific API endpoints).
2. Displaying search results, book metadata, authors, categories, and table of contents in another app.
3. Fetching and rendering full book text and/or PDF/scan pages for an end user.
4. Whether local caching and offline reading are permitted, and for how long.
5. Whether any content can be downloaded, exported, or retained outside KetabOnline.
6. Required attribution, link-back, rate limits, and takedown handling.

## Safe implementation plan after authorization

- Use a native Kotlin implementation in the existing extension runtime; do not add a Node.js runtime to Android.
- Make requests only in response to user actions; no bulk catalog crawling or prefetching.
- Support Arabic search, author/category browsing, pagination, book details, and table of contents only to the extent authorized.
- Enable full-text reading and PDF/scan access only when explicitly covered by the permission.
- Keep the source's identity and upstream links visible; sanitize all returned HTML.
- Apply conservative rate limits and honor upstream errors and removal requests.
- Enable offline retention only if written permission explicitly allows it.
- Add tests for malformed responses, pagination, Arabic/RTL text, HTML sanitization, rate limits, and access-denied responses.
- Publish only through the existing Ed25519 signing workflow. Never add or regenerate private signing keys in the repository.

## Current decision

**NO-GO for an installable official extension.**  
**GO for continued integration work only after the required written permissions are obtained and reviewed.**

This proposal deliberately does not scrape, mirror, bundle, or redistribute any KetabOnline books.
