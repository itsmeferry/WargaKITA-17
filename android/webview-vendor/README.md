# Android WebView vendor workspace

This isolated workspace packages pinned browser dependencies for the Android WebView. It is separate from the repository-root Vite/Tailwind 4 application.

## Build and verification workflow

1. Use Node.js 22 and npm 10+.
2. Generate the authentic npm lockfile with `npm install --package-lock-only`.
3. Install the exact dependency graph with `npm ci`.
4. Fetch pinned Tesseract language data using `npm run fetch:languages`.
5. Compile the Android HTML Tailwind stylesheet with `npm run build:tailwind`.
6. Package the mapped browser distributions with `npm run vendor`.
7. Verify the lockfile provenance, manifest, file sizes, SHA-256 digests, required paths, and language-data gzip signatures with `npm run verify`.
8. Review both npm audit reports, the HTML/CSP inventory, licenses, and the generated vendor artifact before integration.

## Dependency pins

The workspace pins exact versions. SheetJS is sourced from the official SheetJS distribution tarball because the npm registry's `xlsx` tag remains at 0.18.5; the vendor map pins the official 0.20.3 tarball URL. Do not replace this with an unversioned CDN URL.

Current direct browser dependency pins are recorded in `package.json` and `vendor-map.json`. Do not update one without updating the other and reviewing the corresponding HTML runtime path.

## Supply-chain and integrity controls

- Packaging rejects package version mismatches, missing files, and path traversal outside approved roots.
- npm packages must have a v3+ lockfile entry with an HTTPS `resolved` URL and SHA-512 `integrity`.
- The vendor manifest records lockfile SHA-256 provenance and SHA-256 for each copied asset.
- The manifest is deterministic: sorted records and no build timestamp.
- Package license/NOTICE files are copied; missing license material fails packaging unless an explicitly reviewed upstream fallback is configured.
- Tesseract requires all four core JS/WASM variants and both staged language files. The packager validates gzip signatures.
- CI uploads a review-only artifact; it does not commit generated binaries, deploy, publish an APK, or write to the repository.
- CI captures a full npm audit report and a runtime-focused report excluding optional dependencies. A high-severity runtime audit gate runs after the artifact upload.

## Runtime asset contract

All paths below are relative to the packaged HTML document:
`https://appassets.androidplatform.net/assets/wargakita.html`.

- Tailwind CSS: `vendor/tailwind/3.4.17/tailwind.min.css`
- Chart.js: `vendor/chart.js/4.4.1/chart.umd.js`
- Supabase JS: `vendor/supabase-js/2.120.0/supabase.js`
- Mammoth: `vendor/mammoth/1.13.0/mammoth.browser.min.js`
- PDF.js module: `vendor/pdfjs/6.5.438/pdf.js`
- PDF.js worker module: `vendor/pdfjs/6.5.438/pdf.worker.js`
- Tesseract.js: `vendor/tesseract/5.1.1/tesseract.min.js`
- Tesseract worker: `vendor/tesseract/5.1.1/worker.min.js`
- Tesseract core directory: `vendor/tesseract/5.1.1/core/`
- Tesseract language directory: `vendor/tesseract/5.1.1/lang/`
- SheetJS: `vendor/xlsx/0.20.3/xlsx.full.min.js`
- jsPDF: `vendor/jspdf/4.2.1/jspdf.umd.min.js`
- QRCode generator: `vendor/qrcode-generator/1.4.4/qrcode.js`

PDF.js is loaded through a cached dynamic ES module import. Its source module and worker are copied with a `.js` destination extension so the Android asset server can provide a JavaScript MIME type; the browser still evaluates them as ES modules. This behavior must be verified on the supported Android WebView versions.

Tesseract OCR must receive local paths explicitly. Keep `workerBlobURL: false` and `gzip: true` so its worker and language data load from packaged same-origin assets rather than remote URLs or generated blob workers.

## Current security limitations

- The HTML no longer declares remote executable script tags or the previous jsDelivr/cdnjs dynamic script URLs. Dynamic script loading is restricted to the exact packaged appassets allowlist.
- Google Fonts stylesheets/fonts are still remote and need a separate localization/CSP decision.
- Inline script/style blocks and style attributes remain. CSP is not enforced yet.
- A successful packaging workflow does not prove Android WebView runtime compatibility. PDF.js ESM/worker, Tesseract OCR, generated Tailwind classes, imports/exports, charts, Supabase auth/data, and offline behavior require regression testing.
- Do not merge PR #2 or release an APK until the dependency audit, asset integrity checks, Android build, and device/emulator regression evidence pass.
