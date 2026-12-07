# WebView Security 002E-R2.1 — Local Dependency Packaging Assessment

Status: **WORKSPACE + CI BOOTSTRAP IMPLEMENTED / GENERATED ARTIFACT PENDING**

Branch: `security/webview-origin-bridge-002`  
Scope: Android WebView asset dependency packaging only. No runtime behavior, backend, database, signing, deployment, or release changes.

## 1. Repository facts verified

- The Android WebView entry page is `android/app/src/main/assets/wargakita.html` (approximately 1.51 MB).
- Android uses `WebViewAssetLoader` and loads the packaged page from `https://appassets.androidplatform.net/assets/wargakita.html`.
- The Android Gradle module currently declares AndroidX dependencies only; there is no npm dependency installation or asset-vendoring task in `android/app/build.gradle.kts`.
- A repository-root `package.json` exists, but it describes a separate React/Vite/Express application (`react-example`). Its dependencies do not currently declare the libraries loaded by the Android HTML page. It must not be treated as an Android asset pipeline without an explicit architecture change.
- The Android HTML page currently loads three executable libraries directly in the document head: Tailwind browser CDN 3.4.17, Chart.js 4.4.1, and Supabase JS UMD 2.45.4. The root Vite setup uses Tailwind CSS 4.x, so its output is not assumed to be a drop-in replacement for the Android page's Tailwind 3.4.17 runtime.
- It dynamically loads Mammoth 1.8.0, PDF.js 3.11.174, Tesseract.js 5.1.1, XLSX 0.18.5, jsPDF 2.5.1, and qrcode-generator 1.4.4.
- PDF.js worker is separately configured from the CDN at version 3.11.174.
- Google Fonts CSS and font files are remote.
- Tesseract worker, core/WASM, and language data are resolved by Tesseract at runtime; they are not yet explicitly packaged or constrained to local assets.
- Existing `loadScriptOnce` allowlisting constrains six dynamic script entry URLs, but does not package or integrity-verify their transitive resources.

## 2. Packaging decision

Use an isolated vendor build workspace at `android/webview-vendor/` with an exact-version package manifest and committed lockfile. Its deterministic build should copy reviewed artifacts into the Android asset namespace:

`android/app/src/main/assets/vendor/<library>/<version>/...`

The Android HTML should reference only same-origin packaged files for executable dependencies and their workers. A machine-readable manifest should record, for each asset:

- package/library name and exact version;
- upstream canonical source;
- local asset path;
- SHA-256 digest of the exact downloaded bytes;
- license/NOTICE location;
- worker/core/WASM/language-data relationships, where applicable.

The manifest must be generated from verified bytes, not guessed or copied from an unrelated version. CI should fail if a vendored file is missing or its digest differs.

## 3. Migration order

1. **Chart.js and Supabase JS** — standalone UMD assets; package locally and replace the two CDN script tags.
2. **PDF.js** — package both library and matching worker; enforce exact same version and local worker URL.
3. **Mammoth, XLSX, jsPDF, QRCode** — package each exact pinned browser distribution and update the dynamic loader allowlist to local paths.
4. **Tesseract.js** — package the wrapper plus its matching worker, core JS/WASM variants and required language data; explicitly configure worker/core/lang paths and verify offline behavior.
5. **Tailwind** — remove the browser CDN runtime only after a reproducible CSS build is wired to the Android asset output and a visual regression check confirms the generated CSS covers the page's classes.
6. **Fonts** — decide whether to package WOFF2 files locally or retain a narrowly scoped remote font exception. No broad font wildcard.

## 4. Security and compatibility gates

- Do not enable a permissive CSP as a shortcut. Current inline script/style usage means CSP must be designed after the asset and inline-code strategy is established.
- Do not add `'unsafe-eval'` or broad `https:` / wildcard source allowances to make dependencies work.
- Do not assume that pinning a top-level URL pins worker, WASM, language data, or transitive assets.
- Verify all local paths resolve through the configured `WebViewAssetLoader` origin.
- Test with network disabled after packaging; only required backend/API traffic should fail closed or display an explicit offline state.
- Verify charts, spreadsheet import/export, PDF handling, OCR, QR generation, authentication/session flows, and startup before marking any library migration complete.

## 5. Current result

No dependency bytes have been added or CDN references changed in this assessment. This is intentional: the repository currently has no established Android vendor pipeline, and copying guessed artifacts or wiring the unrelated root Vite project into Android would create an unverified build dependency.

Next implementation slice: resolve the isolated `android/webview-vendor/` workspace against the npm registry, generate and commit an authentic lockfile, then stage the exact package and Tesseract language-data bytes. Run the deterministic packaging script and SHA-256 verification before changing any Android HTML URL. Migrate Chart.js and Supabase JS first. Tailwind must be compiled with the pinned 3.4.17 toolchain and reviewed against the Android page; do not silently reuse the root Tailwind 4 build. Record exact upstream digests only after retrieving and verifying the exact artifacts. Build and device verification remain mandatory.

## 6. Not performed

- No Gradle build or Android runtime test.
- No browser/WebView offline test.
- No CDN artifact download or SHA-256 verification.
- No CSP enforcement.
- No changes to Supabase, secrets, signing, deployment, APK release, or `main`.


## 7. Execution update — vendor workspace bootstrap

Committed on the feature branch:
- `android/webview-vendor/package.json` with exact top-level dependency versions.
- `android/webview-vendor/vendor-map.json` with reviewed package-to-asset path mappings and versioned Tesseract language-data source URLs.
- Dedicated Tailwind 3.4.17 config and CSS entry; it does not reuse the root Tailwind 4 pipeline.
- `scripts/vendor.mjs` to reject package version mismatches, copy mapped assets, copy available package license/notice files, and generate SHA-256 records.
- `scripts/verify.mjs` to verify generated file existence, byte sizes, and SHA-256 digests.
- Workspace README with the required sequence and fail-closed behavior.

### Remaining hard blockers

- The repository clone attempt could not resolve `github.com` in the execution environment. No network access to retrieve npm packages or language data was available.
- Therefore an authentic npm lockfile has not been generated. A fabricated lockfile or guessed integrity fields would defeat the dependency-integrity objective and were not committed.
- No vendor binaries, generated manifest, or Tailwind output have been committed. The script intentionally fails if required Tesseract language files are missing.
- The HTML CDN references have not been replaced; doing so before the local assets exist would break the Android app.
- No Android Gradle build, WebView runtime test, offline test, or visual regression test has run.

### Current classification

Workspace scaffolding: **implemented in Git**.  
Package resolution / lockfile: **blocked by unavailable registry/network**.  
Asset packaging / CDN migration: **not yet implemented**.  
CSP: **not enforced**.
