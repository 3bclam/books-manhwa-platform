# جامع الكتب الإسلامية — PDF reader + catalog extension

**Status: experimental.** This extension searches the KetabOnline public book catalog, maps available PDF file URLs from book metadata, and exposes those PDFs through the app's existing PDF reader. If a book has no PDF URL in its metadata, the extension provides a handoff to the original book page at `https://ketabonline.com/ar/books/{id}`.

## Features

- Arabic catalog search with pagination.
- Book title, author, description, language, and cover metadata.
- In-app PDF reading when the API metadata contains `files.pdf.url`.
- Original-site handoff for books without a PDF URL.
- No bulk enumeration, background crawling, or automatic downloads.

## API basis

Endpoint paths and response fields are based on the public `ragaeeb/ketab-online-sdk` documentation and source (`https://github.com/ragaeeb/ketab-online-sdk`). The SDK is not bundled; its MIT license applies to SDK code, not the underlying books or scans.

## Rights and operational limits

KetabOnline's terms describe the service as collecting books from multiple sources and provide a rights-holder takedown process. They do not grant this project a blanket redistribution license. This extension therefore requests a single PDF only after the user explicitly opens that book in the app; it does not mirror, bundle, cache a catalog, or redistribute content. Users remain responsible for complying with the source site's terms and applicable rights.

- No bulk scraping, mirroring, republishing, or background downloads.
- No authentication, cookie, paywall, anti-bot, or rate-limit bypass.
- The extension is not affiliated with or endorsed by KetabOnline.
- The third-party SDK's MIT license does not license book content.

## Known limitations

- In-app text/HTML extraction is not implemented.
- Some catalog entries may not expose a PDF URL; those open on the original KetabOnline website.
- Live API behavior and PDF availability still require CI/device validation before release.
