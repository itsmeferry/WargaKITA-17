# WebView Dependency Remediation — 002E-R2.1

**Status:** IMPLEMENTED IN SOURCE / PENDING CI AND RUNTIME VERIFICATION  
**Branch:** `security/webview-origin-bridge-002`  
**Scope:** Android WebView browser dependencies only. No main-branch, live Supabase, deployment, or APK-release changes.

## 1. Audit baseline

The reviewed vendor artifact from workflow run `47480454629` reported 12 vulnerable package names: 2 critical, 5 high, 3 moderate, and 2 low. Several findings were transitive optional dependencies in the old PDF.js dependency graph, so the count was not equivalent to 12 independently exposed runtime libraries.

Direct browser dependencies with advisories were:
- `jspdf@2.5.1` — critical.
- `pdfjs-dist@3.11.174` — high.
- `xlsx@0.18.5` — high.
- `mammoth@1.8.0` — moderate.
- `@supabase/supabase-js@2.45.4` — low.

## 2. Version remediation applied

| Package | Previous | Selected | Rationale |
|---|---:|---:|---|
| `jspdf` | 2.5.1 | 4.2.1 | Current patched release line; retains UMD distribution path used by the WebView. |
| `pdfjs-dist` | 3.11.174 | 6.5.438 | Current release; removes the old vulnerable dependency graph. Migrated from global UMD to ESM import. |
| `xlsx` | 0.18.5 | 0.20.3 | Official SheetJS tarball because npm registry's `xlsx` tag remains stale at 0.18.5. |
| `mammoth` | 1.8.0 | 1.13.0 | Above the advisory's affected range. |
| `@supabase/supabase-js` | 2.45.4 | 2.120.0 | Above the affected auth-js and supabase-js ranges. |

Unrelated top-level dependencies remain pinned to their previous versions until their own compatibility and security review.

## 3. HTML and asset integration

- Initial Tailwind CDN script replaced with the packaged Tailwind CSS file.
- Chart.js and Supabase UMD scripts now load from packaged same-origin assets.
- Dynamic Mammoth, Tesseract.js, SheetJS, jsPDF, and QRCode script URLs now resolve to the exact packaged asset paths.
- PDF.js now uses a cached dynamic ESM import from `vendor/pdfjs/6.5.438/pdf.js`; its worker points to `vendor/pdfjs/6.5.438/pdf.worker.js`.
- Tesseract OCR now explicitly receives local worker, core, and language-data paths, with `workerBlobURL: false` and gzip language data enabled.
- The PDF.js source files are staged with a `.js` destination extension so Android asset serving can use the JavaScript MIME mapping while the browser still parses them as ES modules.
- Legacy PDF.js 3.11.174 CDN URLs were removed from the Android HTML.
- The dynamic script loader retains exact URL allowlisting and now only permits the declared appassets local URLs.

## 4. Pending verification / explicit risks

The vendor workflow now records both the full npm advisory report and a runtime-focused report excluding optional packages, then enforces a high-severity runtime dependency gate after uploading the review artifact. This change is not complete until a new GitHub Actions run confirms:
1. npm resolves the SheetJS tarball with a SHA-512 lockfile integrity entry.
2. All package distribution paths exist for the selected versions.
3. The vendor script copies licenses and all required assets.
4. The manifest and verifier agree on every file size and SHA-256.
5. The new `npm audit` report is reviewed. Any remaining advisories must be triaged by direct/runtime exposure versus optional/build-only dependency.
6. The HTML audit confirms there are no remote executable script URLs.

Runtime validation is also pending:
- Confirm PDF.js 6 ESM and module worker load in Android WebView.
- Exercise PDF text extraction, Excel import/export, PDF generation, DOCX import, charts, Supabase auth/data calls, Tesseract OCR, and QR generation.
- Confirm Tailwind compiled output covers runtime-generated class names.
- Confirm local font availability and offline behavior.

**CSP is not yet enforced.** Google Fonts requests and inline script/style content still need a separate CSP and asset-localization review. The privileged native WebMessage bridge remains a security-sensitive boundary until the complete remote-code elimination and runtime regression work passes.

## 5. Completion gate

Do not mark 002E-R2.1 complete, merge PR #2, deploy, apply Supabase migrations, or release an APK until CI evidence, static review, Android build, and device/emulator regression evidence are recorded.
