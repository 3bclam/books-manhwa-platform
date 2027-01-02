# جامع الكتب الإسلامية — experimental catalog handoff extension

**Status: experimental / catalog-only / not installable from the official repository.** This extension searches the KetabOnline public book API and maps book metadata into the app. Selecting a book opens its original page at `https://ketabonline.com/ar/books/{id}`. It does **not** read book text inside the app, download PDFs/EPUBs, or retain book content offline.

## API basis

The endpoint paths and response fields are based on the public `ragaeeb/ketab-online-sdk` documentation and source (`https://github.com/ragaeeb/ketab-online-sdk`). The SDK is not bundled; its MIT license applies to SDK code, not the underlying books or scans.

## Rights and operational limits

- On-demand search and metadata only; conservative request limit.
- No bulk enumeration, scraping, mirroring, republishing, or content downloads.
- No authentication, cookie, paywall, anti-bot, or rate-limit bypass.
- In-app reading, PDF/EPUB access, and offline retention remain disabled pending written authorization and a separate technical review.
- Not an official KetabOnline extension; no endorsement is implied.
- This directory is intentionally outside `official-repository/extensions/` and is excluded from the signed official repository build.

## Known limitation

The current generic `JSON_API` runtime maps search/detail metadata but does not implement KetabOnline's archived page-content format. Do not advertise in-app reading as supported until a dedicated, tested runtime adapter is reviewed and rights are clarified.
