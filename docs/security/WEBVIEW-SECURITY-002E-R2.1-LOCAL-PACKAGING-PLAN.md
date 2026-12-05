# Batch 002E-R2.1 — Local Dependency Packaging Plan

**Repository:** `itsmeferry/WargaKITA-17`  
**Branch:** `security/webview-origin-bridge-002`  
**Date:** 2026-12-05  
**Status:** DISCOVERY COMPLETE — implementation design recorded; vendoring not yet started.

## 1. Objective

Move executable browser dependencies used by the packaged Android WebView document into version-pinned local assets. Keep runtime loading independent of public CDNs. Preserve the existing app behavior while creating a verifiable supply chain for vendor assets.

This plan is not a claim that dependencies have already been packaged or that CSP is ready.

## 2. Repository facts verified on the feature branch

- The Android WebView document is `android/app/src/main/assets/wargakita.html` (1,514,716 characters at inspection).
- The repository root also contains `index.html` (1,508,341 characters). These files are not identical; their common prefix ends at approximately character 75,864. Android packaging must target the Android asset explicitly. Do not overwrite either file from the other without a dedicated parity review.
- The Android app module uses Kotlin DSL, minSdk 24, and already depends on AndroidX WebKit 1.18.0.
- The repository root has a separate Vite/React build and a root `package.json`, but no root npm lockfile was found at the inspected ref.
- Root package configuration uses Tailwind CSS 4.x with the Vite plugin. The Android HTML currently loads Tailwind browser CDN 3.4.17. Treat these as separate build contexts; do not assume Tailwind 4 output is a drop-in replacement for the current Tailwind 3 browser runtime.
- No standalone WebView vendor build/package manifest was found in the inspected paths.

## 3. Current executable dependencies in the Android document

### Initial script tags

| Dependency | Pinned current version | Current behavior |
|---|---:|---|
| Tailwind browser CDN | 3.4.17 | Runtime scans and generates utility CSS |
| Chart.js | 4.4.1 | Global browser library |
| Supabase JS UMD | 2.45.4 | Global `supabase` client |

### Lazy-loaded scripts

| Dependency | Pinned current version | Notes |
|---|---:|---|
| Mammoth browser | 1.8.0 | DOCX text extraction |
| PDF.js | 3.11.174 | Must package matching worker |
| Tesseract.js | 5.1.1 | Current top-level URL is exact; worker/core/WASM/language data are not yet local |
| XLSX | 0.18.5 | Spreadsheet import/export |
| jsPDF | 2.5.1 | PDF export |
| qrcode-generator | 1.4.4 | QR generation |

Google Fonts CSS and font files are additional remote resources, but are not executable JavaScript. They should be bundled or explicitly retained in the final network policy.

## 4. Recommended packaging architecture

Create an isolated vendor build workspace under `android/webview-vendor/` rather than adding WebView-only packages to the root React/Vite dependency graph.

The workspace should contain:
- An exact-version `package.json` and committed npm lockfile.
- A deterministic packaging script that copies only reviewed distribution files into `android/app/src/main/assets/vendor/`.
- A manifest recording package name, exact version, source package path, destination path, and SHA-256 for every copied artifact.
- A separate Tailwind 3.4.17 compilation step for the Android document, with a reviewed content scan and CSS output comparison. Do not silently use the root Tailwind 4 toolchain.
- A CI step that runs `npm ci`, the deterministic vendor build, verifies generated files and hashes, then runs the Android build.

Vendor assets should be checked into the repository so ordinary Android builds and installed APKs do not need a CDN or a network-time npm install.

## 5. Dependency-specific requirements

1. **Chart.js / Supabase JS:** package the exact UMD browser distributions and preserve the expected global names.
2. **Mammoth / XLSX / jsPDF / qrcode-generator:** package exact browser distributions and change the allowlisted loader to same-origin relative asset paths.
3. **PDF.js:** package the main library and its matching worker from the same exact package release. Point `GlobalWorkerOptions.workerSrc` to the local worker.
4. **Tesseract.js:** do not consider the top-level UMD file sufficient. Resolve and package the matching worker script, core JavaScript, WASM binary, and `ind` + `eng` trained data. Configure worker/core/lang paths explicitly and verify actual requests at runtime.
5. **Tailwind:** replace the browser CDN with generated local CSS only after confirming dynamic class construction and runtime-generated HTML are covered by the content scan. Keep a visual regression comparison before removing the CDN.

## 6. Safe implementation order

- [ ] Create isolated vendor package manifest and lockfile.
- [ ] Vendor Chart.js and Supabase JS; preserve globals.
- [ ] Vendor Mammoth, XLSX, jsPDF, and qrcode-generator.
- [ ] Vendor PDF.js and its matching worker.
- [ ] Resolve Tesseract worker/core/WASM/language paths and package all required files.
- [ ] Compile Tailwind 3.4.17 to a local stylesheet and compare rendered UI.
- [ ] Bundle fonts or document the explicitly retained font origins.
- [ ] Replace remote URLs in the Android document with local asset paths.
- [ ] Remove remote executable script tags and the CDN loader allowlist once all call sites use local paths.
- [ ] Add deterministic packaging and hash verification to CI.
- [ ] Run Android build and WebView functional regressions, including OCR, PDF/DOCX/XLSX import, PDF export, charts, QR generation, login, and offline startup.
- [ ] Reconcile root `index.html` separately; do not assume it is identical to the Android packaged document.

## 7. CSP dependency

CSP remains intentionally unenforced at this stage. After local dependency packaging, the project must still address the inline script block, inline event handlers, inline styles, worker execution requirements, and actual runtime network destinations. The final CSP must be tested as an Android WebView response header and must not be weakened with blanket `unsafe-inline` or broad worker allowances to make the app appear to work.

## 8. Verification and limits

Verified by source inspection only:
- Exact Android and root HTML paths and their different content hashes.
- Current script tags and dynamic dependency URLs.
- Android Gradle module configuration and minSdk.
- Root Vite/Tailwind configuration and root package manifest.
- No root lockfile at the inspected paths.

Not yet performed:
- npm install / lockfile generation.
- Vendor asset downloads or copies.
- SHA-256/SRI verification.
- Tailwind CSS compilation or visual comparison.
- Android Gradle build.
- WebView device/emulator tests.
- Network request capture for worker/WASM/language files.

No code dependency was migrated in this discovery step. No main branch, live Supabase, repository secret, deployment, or APK release changes were made.
