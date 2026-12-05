# Android WebView vendor workspace

This workspace is deliberately separate from the repository-root Vite/Tailwind 4 app.

## Intended workflow

1. Use Node.js 20+ and npm 10+.
2. Generate and commit a lockfile only after package resolution succeeds against the exact versions in `package.json`.
3. Run `npm ci`.
4. Fetch Tesseract language data from exact `@tesseract.js-data/<lang>@1.0.0` npm package paths declared in the vendor map. Do not use the deprecated `tessdata.projectnaptha.com` GitHub Pages endpoint or a moving `latest` URL.
5. Run `npm run vendor`.
6. Run `npm run build:tailwind`.
7. Run `npm run verify`.
8. Review the generated manifest, licenses/notices, Android HTML URL changes, and WebView runtime requests before accepting the migration.

## Important safety properties

- The packaging script rejects package version mismatches and missing files.
- It copies only explicitly mapped browser distributions plus the Tesseract core JS/WASM files.
- It requires the generated npm lockfile v3+ and embeds each package's exact `resolved` URL and SHA-512 `integrity` value in the vendor manifest.
- It generates SHA-256 values from the copied bytes. Hashes are not guessed or hardcoded.
- The vendor manifest is deterministic: it records the lockfile digest and sorted asset records without a build timestamp.
- The script intentionally fails until both Tesseract language files have been staged.
- This workspace does not yet change the Android HTML runtime URLs. Do not remove the CDN references until all local files exist and the app passes regression tests.
- The generated vendor manifest is a build artifact and must be committed alongside the exact vendor files after review.
- Third-party license and NOTICE files must be included before release.

## Runtime path contract (apply only after vendor assets exist)

The generated paths are relative to the packaged HTML document at
`https://appassets.androidplatform.net/assets/wargakita.html`:

- PDF.js worker: `vendor/pdfjs/3.11.174/pdf.worker.min.js`
- Tailwind stylesheet: `vendor/tailwind/3.4.17/tailwind.min.css`
- Tesseract worker: `vendor/tesseract/5.1.1/worker.min.js`
- Tesseract core directory: `vendor/tesseract/5.1.1/core/`
- Tesseract language data directory: `vendor/tesseract/5.1.1/lang/`

Tesseract.js v5 requires the core directory to contain all four JavaScript core variants
(`tesseract-core.wasm.js`, `tesseract-core-simd.wasm.js`,
`tesseract-core-lstm.wasm.js`, `tesseract-core-simd-lstm.wasm.js`) and their
matching WASM binaries. The packager now fails if any are absent. The language data
must be gzip data; the packager checks the gzip magic bytes before recording its digest.
The selected `4.0.0_best_int` model tier is the Tesseract.js default for its LSTM-only
OEM mode and is distributed through the maintained language-specific npm packages.

When migrating the OCR call, pass the local paths explicitly. Keep
`workerBlobURL: false` so the worker runs from the same-origin packaged worker URL
rather than requiring a generated blob worker:

```javascript
const base = new URL("vendor/tesseract/5.1.1/", document.baseURI);
const ocrOptions = {
  workerPath: new URL("worker.min.js", base).href,
  corePath: new URL("core/", base).href,
  langPath: new URL("lang", base).href,
  workerBlobURL: false,
  gzip: true
};
```

The current HTML still uses remote dependencies until the corresponding local assets
are present and the app passes regression testing. Do not apply this snippet before
the package files and language data have been generated and verified.
