# Batch 002E — Regression & Security Verification Report

**Repository:** `itsmeferry/WargaKITA-17`  
**Branch:** `security/webview-origin-bridge-002`  
**PR:** #2 (draft; not merged)  
**Verification date:** 2026-12-05  
**Status:** BLOCKED — static review completed; build/runtime verification unavailable; one additional security boundary finding requires remediation.

## 1. Scope and outcome

This verification pass reviewed the 002A–002D implementation in the current branch, inspected the Android Gradle configuration and CI workflow, and re-scanned the HTML/native bridge integration.

It does **not** certify the bridge as secure or the Android app as buildable. No Gradle, emulator, device, or GitHub Actions test run was available for the current head.

## 2. Static source checks

| Check | Result | Evidence |
|---|---|---|
| HTML direct `AndroidBridge` references | PASS | 0 references |
| Kotlin `addJavascriptInterface` registrations | PASS | 0 occurrences |
| Kotlin `@JavascriptInterface` annotations | PASS | 0 occurrences |
| HTML native method adapter coverage | PASS | 21 unique methods / 35 call sites; no unmapped adapter method |
| Native dispatcher | PASS (static) | 23 explicit dispatcher branches |
| WebMessage listener + exact appassets origin | PASS (static) | `WKNativeHost` listener and origin allowlist present |
| Main-frame message check | PASS (static) | `isMainFrame` required |
| Payload/envelope/argument validation | PASS (static) | 20 MiB cap, exact envelope and method argument keys |
| WebMessage feature support fallback | PASS (static) | `WEB_MESSAGE_LISTENER` feature guard fails closed |
| Navigation restrictions | PASS (static) | appassets path allowlist; external main-frame handoff requires gesture; unknown schemes denied |
| Main-frame POST navigation guard | PASS (static) | non-appassets main-frame requests return 403 |
| Media permission filter | PASS (static) | only audio/video capture from exact appassets origin |
| WebView file/content access | PASS (static) | both disabled |

Static checks are source inspections only. They do not replace Kotlin compilation or runtime tests.

## 3. Runtime/build verification matrix

| Test | Result |
|---|---|
| Gradle assembleDebug / assembleRelease | NOT RUN |
| Gradle lint | NOT RUN |
| Kotlin compile | NOT RUN |
| JavaScript parse/runtime in Android WebView | NOT RUN |
| Native request/reply round trip | NOT RUN |
| Origin and iframe rejection | NOT RUN |
| Malformed/oversized payload rejection | NOT RUN |
| Timeout and Promise rejection handling | NOT RUN |
| Camera/contact/voice/Drive/file export workflows | NOT RUN |
| External navigation and intent handoff | NOT RUN |
| Media permission grant/deny | NOT RUN |
| Emulator/device integration | NOT RUN |
| GitHub Actions for current PR head | NO RUN FOUND |

### Why CI was not executed

- The repository's current `.github/workflows/build-apk.yml` is configured for pushes to `main`, version tags, and manual `workflow_dispatch`; it does not declare a `pull_request` trigger.
- The workflow file on this branch is inherited from the current base and is not part of PR #2's changed-file set.
- The Android project has no checked-in `gradlew` or `gradle/wrapper/gradle-wrapper.properties`; the existing workflow installs Gradle itself.
- The available GitHub integration in this session can inspect workflow runs but does not expose a workflow-dispatch action. No run was found for the current PR head.
- No checked-out Android project, Android SDK, Gradle runtime, emulator, or attached test device is available in this execution environment.

## 4. Additional security finding — remote JavaScript in the privileged document

**Severity: HIGH — remediation required before declaring Batch 002 complete.**

The packaged `wargakita.html` still executes **nine distinct remote JavaScript entry points**: three script tags in the document plus six scripts loaded dynamically through the generic `loadScriptOnce(src)` helper.

Initial script tags:
- `https://cdn.tailwindcss.com/3.4.17`
- `https://cdn.jsdelivr.net/npm/chart.js@4.4.1`
- `https://cdn.jsdelivr.net/npm/@supabase/supabase-js@2.45.4/dist/umd/supabase.min.js`

Dynamic `loadScriptOnce(...)` sources:
- `https://cdn.jsdelivr.net/npm/mammoth@1.8.0/mammoth.browser.min.js`
- `https://cdnjs.cloudflare.com/ajax/libs/pdf.js/3.11.174/pdf.min.js`
- `https://cdn.jsdelivr.net/npm/tesseract.js@5/dist/tesseract.min.js`
- `https://cdn.jsdelivr.net/npm/xlsx@0.18.5/dist/xlsx.full.min.js`
- `https://cdnjs.cloudflare.com/ajax/libs/jspdf/2.5.1/jspdf.umd.min.js`
- `https://cdn.jsdelivr.net/npm/qrcode-generator@1.4.4/qrcode.min.js`

The HTML also assigns PDF.js worker code from `https://cdnjs.cloudflare.com/ajax/libs/pdf.js/3.11.174/pdf.worker.min.js`. Tesseract/PDF worker, WASM, and language-data transitive loads require a separate dependency review. R1 added an exact HTTPS URL allowlist for the six dynamic script entry points, and R2 pinned Tesseract.js to exact 5.1.1. Neither control verifies downloaded bytes, and worker/WASM/language resources still require explicit local packaging and runtime validation.

The WebView's `shouldInterceptRequest` delegates non-appassets subresources to the normal network path, so these scripts can execute in the appassets document's main JavaScript realm.

The `isMainFrame` check prevents a cross-origin iframe from invoking the native dispatcher, but it does **not** distinguish trusted inline code from a remote script executing in the main frame. Such a script can access the injected `window.WKNativeHost` object and attempt to send native messages. The origin allowlist alone therefore does not establish a trustworthy script boundary.

### Required remediation

Before treating the native bridge as security-hardened:
1. Prefer packaging all required JavaScript dependencies and worker assets as reviewed local assets, or otherwise enforce immutable, verified script integrity for every executable remote script and worker.
2. Add a restrictive Content Security Policy and verify it does not silently permit arbitrary remote script execution.
3. Re-audit every executable script and dynamic script loader in the HTML.
4. Add a regression test demonstrating that an unapproved script cannot access privileged native operations.
5. Re-run build, lint, and Android runtime tests after remediation.

Do not treat a simple origin allowlist or an allowlisted CDN hostname as equivalent to script integrity.

## 5. Overall decision

- 002A–002D: implemented on the feature branch; static checks pass.
- 002E: **BLOCKED / NOT VERIFIED**.
- PR #2 must remain draft and must not be merged or released based only on this report.
- No changes were made to `main`, live Supabase, repository secrets, deployment configuration, or APK releases.
- Next work: remediate the remote-script trust boundary, then obtain a real Android build/CI run and complete runtime regression testing.

## 6. 002E-R1 — Dynamic script loader containment

**Status: IMPLEMENTED (STATIC REVIEW ONLY); HIGH finding remains open.**

The generic `loadScriptOnce(src)` helper has been hardened:
- Rejects malformed URLs.
- Requires HTTPS.
- Accepts only six explicitly listed dynamic script URLs.
- Shares an in-flight Promise for duplicate requests.
- Adds a 30-second timeout and removes failed script elements.
- Sets `crossOrigin="anonymous"` and `referrerPolicy="no-referrer"`.

The approved dynamic URL set is:
- Mammoth 1.8.0
- PDF.js 3.11.174 (library)
- Tesseract.js 5.1.1 (exact release URL; updated in R2)
- XLSX 0.18.5
- jsPDF 2.5.1
- qrcode-generator 1.4.4

**R1 historical note:** the first R1 implementation used a mutable Tesseract `@5` alias. R2 superseded it with the exact `5.1.1` release URL. The allowlist still only restricts which URL the loader accepts; it does not prove the bytes served by that URL are trustworthy. No Subresource Integrity hashes have been added, and the three initial remote script tags (Tailwind CDN, Chart.js, Supabase JS) remain remote. PDF.js worker and Tesseract worker/WASM/language-data fetches also remain to be mapped and constrained.

Therefore this is containment of arbitrary dynamic URL injection, **not closure of the remote-script trust-boundary finding**. CSP, immutable dependency pinning/SRI or local packaging, worker review, and runtime regression tests remain mandatory.

### R1 verification

| Check | Result |
|---|---|
| Dynamic loader URL parsing | PASS (static) |
| HTTPS-only enforcement | PASS (static) |
| Exact dynamic URL allowlist | PASS (static) |
| Duplicate in-flight request coalescing | PASS (static) |
| Load timeout and failed-node cleanup | PASS (static) |
| Immutable integrity verification | NOT IMPLEMENTED |
| Initial remote script removal/localization | NOT IMPLEMENTED |
| Worker/WASM/transitive asset containment | NOT IMPLEMENTED |
| CSP enforcement | NOT IMPLEMENTED |
| Android build/runtime | NOT RUN |

Next: resolve and vendor/pin the complete dependency graph, then define CSP compatible with the document's inline code and required app functionality without enabling arbitrary remote script execution.

## 7. 002E-R2 — Dependency integrity and CSP inventory

**Status: IN PROGRESS — partial implementation; remote-script trust-boundary finding remains OPEN.**

Implemented:
- Replaced mutable Tesseract.js `@5` alias with exact `5.1.1` release URL in both the dynamic loader allowlist and OCR call path.
- Added [Dependency & CSP Inventory](./WEBVIEW-SECURITY-002E-R2-DEPENDENCY-CSP-INVENTORY.md) documenting initial/dynamic scripts, PDF worker, Tesseract transitive worker/core/WASM/language-data uncertainty, font origins, observed API origins, and CSP compatibility blockers.

Version evidence: the npm package's version history identifies 5.1.1 as a published release; the upstream Tesseract.js release notes document v5.1.1. This pins the package URL but does not provide SRI or local byte verification.

Not completed:
- No SRI hashes were added.
- Three initial remote executable script tags remain (Tailwind browser CDN, Chart.js, Supabase JS).
- Six dynamic dependencies remain remote; their loader allowlist is not byte integrity.
- PDF.js worker remains remote.
- Tesseract local runtime paths are now specified in the vendor map, but have not been wired into the HTML or runtime-tested. The map requires all four core JS variants, all four matching WASM binaries, and gzip-validated language data from versioned `@tesseract.js-data` packages. The deprecated `tessdata.projectnaptha.com` endpoint was removed from the source map.
- Google Fonts CSS and font binaries remain remote.
- CSP is deliberately not enabled yet. A corrected static scan (after stripping script blocks and comments) found two inline script blocks (main block ~1.44 MB), zero actual inline event-handler attributes, nine inline style attributes, and two inline style blocks (~47.5 KB combined). The previous eight-handler/92-style counts were regex false positives from JavaScript text. A naive strict CSP would break boot; adding `'unsafe-inline'` to `script-src` would undermine the intended protection.

### R2 static checks

| Check | Result |
|---|---|
| Tesseract alias replaced by exact 5.1.1 URL | PASS (static) |
| Loader allowlist matches exact Tesseract URL | PASS (static) |
| Initial remote script tags inventoried | PASS (static) |
| Dynamic script URLs inventoried | PASS (static) |
| PDF worker identified | PASS (static) |
| Tesseract transitive worker/core/lang assets | PARTIAL — unresolved |
| Network origins inventoried | PARTIAL — static only |
| SRI hashes verified | NOT DONE |
| Dependencies vendored locally | NOT DONE |
| CSP enforced | NOT DONE |
| Android build/runtime | NOT RUN |

The restrictive CSP in the inventory is a target template only, not an enforced policy. R2 remains incomplete until dependency bytes and transitive workers are verified/localized, inline scripts are migrated or cryptographically authorized, CSP is enforced via an appropriate response header, and Android runtime tests pass.


### R2.1 execution update (2026-12-05)
- Bootstrapped isolated `android/webview-vendor/` workspace with exact top-level package versions, a vendor path map, dedicated Tailwind 3.4.17 config, packaging script, SHA-256 verifier, and README.
- Follow-up hardening pins the recursive `tesseract.js-core@5.1.1` package version and makes the packager fail on a mismatch.
- The manifest verifier now checks schema version, SHA-256 format, non-negative safe byte counts, duplicate paths, and asset path containment.
- Tesseract `eng` and `ind` language-data source URLs are versioned in the map; the packaging script fails closed if those files are not staged.
- The local execution environment could not resolve `github.com` / access package registries, so it could not generate the lockfile or download vendor binaries. No guessed integrity metadata was committed.
- Added a read-only GitHub Actions bootstrap workflow (feature-branch push trigger only) to validate custom scripts, generate the authentic npm lockfile, fetch pinned language data, package and hash dependencies with lockfile integrity provenance, compile Tailwind, verify the manifest, capture npm audit/CSP inventory, and upload a review-only artifact. No workflow run or artifact has been returned yet. The first run requires a normal push to the feature branch; manual dispatch is unavailable while the workflow file is absent from the default branch.
- Android HTML CDN references remain unchanged until local files exist. CSP remains unenforced.
- Gradle build, WebView/device, offline, and visual regression tests have not run.
- Classification: workspace scaffold, package validators, language fetcher, lockfile-provenance manifest, static HTML/CSP audit tool, and read-only CI bootstrap implemented; lockfile, vendor bytes, generated Tailwind CSS, HTML migration, CSP enforcement, and runtime verification remain pending workflow execution and review.


### R2.1 CI execution update — license packaging correction (2026-12-05)

First feature-branch workflow execution successfully generated an authentic npm lockfile, installed 209 packages, downloaded the pinned English and Indonesian Tesseract language data, and compiled Tailwind 3.4.17. Packaging then stopped because the npm tarball for `qrcode-generator@1.4.4` did not contain a LICENSE/NOTICE file.

The package's upstream repository publishes its MIT license at the `js1.4.4` tag. The exact upstream license text was added to `android/webview-vendor/licenses/upstream/qrcode-generator-1.4.4-LICENSE`; `vendor-map.json` now declares this explicit fallback source, and `scripts/vendor.mjs` accepts only a configured, workspace-contained fallback when a package tarball omits its license file. The strict failure remains for packages without either a packaged license/notice or an explicitly reviewed fallback.

Correction commits:
- `4b36e1bc90b38273111d3a8e79faff2fab8a7db5` — Chart.js 4.4.1 UMD filename correction.
- `8945f0b9adbc082dcf9f2e41db2998223a57e39b` — include upstream QRCode MIT license text.
- `71c9a8fa26735531bc957478a6be46e33586c4d3` — support reviewed license fallback in packager.
- `bdfb174a6ae10d5c83651fec31a8e5ba59381bf9` — pin QRCode fallback path and upstream tag in vendor map.

The retry has not yet run. Do not classify packaging, manifest verification, artifact upload, CDN migration, CSP, or runtime tests as complete until a subsequent workflow succeeds and its artifact is reviewed.
