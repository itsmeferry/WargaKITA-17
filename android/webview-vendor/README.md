# Android WebView vendor workspace

This workspace is deliberately separate from the repository-root Vite/Tailwind 4 app.

## Intended workflow

1. Use Node.js 20+ and npm 10+.
2. Generate and commit a lockfile only after package resolution succeeds against the exact versions in `package.json`.
3. Run `npm ci`.
4. Stage verified Tesseract language data at the mapped vendor paths from an explicitly reviewed upstream release/source. Do not fetch a moving `latest` URL.
5. Run `npm run vendor`.
6. Run `npm run build:tailwind`.
7. Run `npm run verify`.
8. Review the generated manifest, licenses/notices, Android HTML URL changes, and WebView runtime requests before accepting the migration.

## Important safety properties

- The packaging script rejects package version mismatches and missing files.
- It copies only explicitly mapped browser distributions plus the Tesseract core JS/WASM files.
- It generates SHA-256 values from the copied bytes. Hashes are not guessed or hardcoded.
- The script intentionally fails until both Tesseract language files have been staged.
- This workspace does not yet change the Android HTML runtime URLs. Do not remove the CDN references until all local files exist and the app passes regression tests.
- The generated vendor manifest is a build artifact and must be committed alongside the exact vendor files after review.
- Third-party license and NOTICE files must be included before release.
