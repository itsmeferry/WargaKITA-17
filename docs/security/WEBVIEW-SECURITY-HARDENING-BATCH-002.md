# WebView Security Hardening — Batch 002

Status: 002A–002D IMPLEMENTED (STATIC REVIEW ONLY); 002E BLOCKED / NOT VERIFIED  
Base: `main` (audit snapshot reviewed: 2026-12-05)  
Scope: Android WebView native bridge trust boundary  
Code changes: 002A asset-origin migration, 002B typed native message endpoint/dispatcher, 002C Promise-based JavaScript adapter, and 002D legacy-interface removal/navigation hardening implemented on the feature branch. Build and runtime verification remain pending.

## Executive finding

The Android shell currently loads `file:///android_asset/wargakita.html` and exposes `AndroidBridge` using `WebView.addJavascriptInterface`. The WebView client does not enforce a strict local-origin allowlist for all navigations. The bridge exposes device and privileged native operations (file export/share, camera, contacts, calendar, notifications, voice, APK installation/update, display controls).

A top-level navigation filter alone is insufficient: JavaScript interfaces added with `addJavascriptInterface` are exposed to all frames, including iframes. Therefore, retaining this bridge while merely redirecting external top-level links would not close the identified trust-boundary issue.

## Verified source snapshot

- `android/app/src/main/java/id/kebonagung/rt17/wargakita/MainActivity.kt`
  - `addJavascriptInterface(AndroidBridge(), "AndroidBridge")` at the WebView setup.
  - `shouldOverrideUrlLoading` exists, but the current design does not establish an origin-restricted bridge.
  - `AndroidBridge` contains the methods inventoried below.
- `android/app/src/main/assets/wargakita.html`
  - approximately 1.5 MB.
  - 21 distinct native method names referenced by JavaScript.
- `android/app/build.gradle.kts`
  - AndroidX WebKit dependency already present: `androidx.webkit:webkit:1.18.0`.
  - minSdk 24.
- 002A now serves the packaged page at `https://appassets.androidplatform.net/assets/wargakita.html` through `WebViewAssetLoader`; the prior `file://` entry point has been removed from the load path.

## Native API inventory

| Native method | JS usage count | Contract / risk class |
|---|---:|---|
| getBuildEpochMs | 2 | synchronous metadata getter |
| getVersionCode | 2 | synchronous metadata getter |
| getDevicePaletteJson | 3 | synchronous device-theme getter |
| isDeviceDarkMode | 2 | synchronous device-theme getter |
| setSystemBarAppearance | 2 | window UI mutation |
| setCanHandleBack | 2 | activity navigation state |
| setMaxScreenBrightness | 4 | window brightness mutation |
| downloadAndInstallApk | 2 | network + package installation flow |
| openDirectCamera | 2 | camera intent |
| openGoogleDrivePicker | 2 | document picker |
| fetchGoogleDriveLink | 2 | network fetch + file handling |
| startVoiceInput | 2 | microphone / speech flow |
| stopVoiceInput | 2 | speech lifecycle |
| speakJavanese | 0 direct-name match in inventory output | text-to-speech operation |
| stopSpeak | 4 | text-to-speech lifecycle |
| pickContact | 2 | contacts picker |
| showLiveUpdateNotification | 2 | notification mutation |
| showNotification | 6 | notification mutation |
| addCalendarEvent | 0 direct-name match in HTML count | calendar write |
| syncWargaKITAEvents | 2 | calendar batch write/update |
| scheduleRondaReminders | 2 | alarm scheduling |
| saveAndShareBase64 | 20 | decode/write/share arbitrary caller-provided payload |
| saveAndShareMultipleBase64 | 4 | batch decode/write/share payload |

Note: method names found in Kotlin but not counted by the simple `AndroidBridge.<name>` scan can be invoked indirectly, referenced through other wrappers, or be currently unused. They must remain in the API review until call-graph verification is complete. The JavaScript scan found 21 names; the Kotlin class includes additional callable methods.

## Required target architecture

1. Serve packaged assets through `WebViewAssetLoader` using the reserved HTTPS origin:
   `https://appassets.androidplatform.net/assets/wargakita.html`.
2. Register `WebViewCompat.addWebMessageListener` with an exact allowed-origin rule for `https://appassets.androidplatform.net`.
3. Remove `addJavascriptInterface` entirely after all call sites are migrated. Do not leave a parallel legacy bridge.
4. Use a narrow message protocol with:
   - explicit method allowlist;
   - schema/type validation per method;
   - request IDs and structured success/error responses;
   - payload and string size limits;
   - main-frame and expected-origin validation where supported;
   - no arbitrary reflection or method-name dispatch.
5. Expose synchronous read-only values (version, build epoch, device palette, dark mode) through a bootstrap object injected only into the trusted local document, or redesign them as asynchronous calls. Do not emulate synchronous privileged operations.
6. Refactor action call sites to Promise/callback semantics. Audit every caller for loading/error state and user-gesture requirements, especially camera, picker, voice, file sharing, APK install, and calendar operations.
7. Intercept navigation:
   - allow only the exact packaged app origin and required local asset paths;
   - send external HTTPS links to an external browser via an explicit safe intent;
   - block unknown schemes and malformed URLs by default;
   - do not load remote pages in the privileged WebView.
8. Disable unnecessary file access and content access; keep mixed content blocked; do not enable universal access from file URLs.
9. Treat every message payload as untrusted, even when received from the allowed origin. Validate lengths, MIME types, filenames, base64 size, URLs, calendar ranges, and JSON structures before native work.
10. Add automated tests for origin acceptance/rejection, frame behavior, malformed messages, unknown methods, oversized payloads, and navigation policy.

## Implementation sequence

- [x] 002A — Asset origin migration: add WebViewAssetLoader and move local page loading to the appassets HTTPS origin; no bridge behavior change in this isolated step. Static source checks passed; Android build/runtime verification is still pending.
- [x] 002B — Message protocol: add a typed, origin-restricted WebMessage listener and native dispatcher. Static source checks pass; automated Kotlin tests and Android build remain pending.
- [x] 002C — JavaScript adapter: add the single Promise-based `WKNative` adapter, migrate all HTML native call sites, and cache the four read-only bootstrap getters asynchronously. Static source checks pass; Android build/runtime verification remains pending.
- [x] 002D — Remove legacy bridge: delete `addJavascriptInterface` and all `@JavascriptInterface` annotations; restrict navigation to packaged appassets pages, hand off user-initiated external HTTPS links, block remote frames/unknown schemes, disable unnecessary content/file/window access, and scope media permissions. Static source checks pass; build/runtime verification remains pending.
- [ ] 002E — Regression/security verification: build debug/release variants, run unit/instrumentation tests, inspect all bridge references and verify no legacy `AndroidBridge` usage remains.

## Acceptance criteria

- No `addJavascriptInterface` remains in the Android project.
- No `AndroidBridge` reference remains in packaged HTML or other web assets.
- Only the exact appassets origin can send native messages.
- External pages and iframes cannot invoke native functions.
- External links never navigate inside the privileged WebView.
- Every exposed native method has an explicit schema and validation.
- File export/import, camera, contacts, calendar, reminders, notifications, speech, update flow, theme, and back-navigation behavior pass regression tests.
- CI builds the APK successfully; test evidence is attached to the pull request.
- No live Supabase migration, secret change, merge to main, deployment, or release is part of this batch.

## Why implementation is gated

The bridge is not a small isolated helper: the web asset relies on synchronous getters and direct native method calls in multiple workflows. A partial switch would either break existing features or leave a legacy interface exposed to untrusted frames. The safe implementation must migrate the transport and all callers as one coordinated change, with a working Android build and regression tests. This commit intentionally avoids a superficial or unverified security patch.


## 002A implementation record

- Added `WebViewAssetLoader` with an `/assets/` path handler backed by packaged Android assets.
- Added `WebViewClient.shouldInterceptRequest` delegation to the asset loader.
- Changed the initial document URL to `https://appassets.androidplatform.net/assets/wargakita.html`.
- Tightened the existing WebChrome permission-origin check to the exact appassets origin; removed the old `file://` allowance.
- Kept `addJavascriptInterface(AndroidBridge(), "AndroidBridge")` deliberately for this preparatory stage. This is not a completed bridge security fix.
- Static source checks: import, path handler, request interception, appassets URL, removal of old file URL, exact permission origin, and expected temporary legacy bridge presence.
- HTML inspection: no static relative `src` or `href` assets were found; current external CDN dependencies remain remote HTTPS resources.
- Not run: Gradle compile/build, emulator/device runtime checks, WebView resource loading tests, bridge security tests, CI.
- Residual risk: legacy JavaScript interface remains exposed to all frames until 002B–002D are completed.


## 002B implementation record

- Registered `WKNativeHost` through `WebViewCompat.addWebMessageListener` with the exact allowed origin `https://appassets.androidplatform.net`.
- Rejected messages unless they originate from the appassets HTTPS origin and the main frame; iframe-originated messages are rejected.
- Added a strict request envelope `{ id, method, args }`, bounded request ID and payload size, exact argument-key validation, strict primitive type validation, and a native method allowlist.
- Added explicit dispatch mappings for all 23 annotated native methods discovered in `AndroidBridge`; the 21 methods called directly from HTML are represented, plus the two Kotlin-exposed methods not directly found in the HTML scan.
- Replies use `{ id, ok, result }` on success and `{ id, ok, error }` on rejection. Existing native async completion callbacks remain unchanged for now.
- This stage only installs the new message endpoint and dispatcher. HTML still calls `AndroidBridge` directly; no Promise adapter has been added yet.
- `addJavascriptInterface(AndroidBridge(), "AndroidBridge")` remains temporarily enabled until 002C migration is complete and 002D removes it.
- Static source review: all 23 method names have explicit dispatcher branches; origin/main-frame checks, payload cap, strict envelope/argument validation, and unknown-method rejection are present.
- Not run: Gradle compile/build, JVM/unit tests, emulator/device integration, iframe spoofing tests, malformed-payload runtime tests, or CI.
- Residual risk: legacy bridge remains exposed until 002D; this is not a complete security fix.


## 002C implementation record

- Added a single `window.WKNative` adapter over the AndroidX-injected `WKNativeHost` message endpoint.
- Requests use unique IDs and the strict `{ id, method, args }` envelope; pending promises are resolved/rejected from the native reply event. A 30-second timeout and pending-request cleanup prevent abandoned promises from accumulating.
- Added explicit adapter methods for every native method used by the HTML, with positional legacy-style call signatures mapped to the exact dispatcher argument keys.
- Migrated all 35 direct native call occurrences across 21 unique HTML method names. Static scan reports zero remaining `AndroidBridge` tokens in the packaged HTML.
- Converted contact picker, camera launch, and native voice-start call sites to await Promise results before choosing their browser fallback. Rejected camera/voice requests fall through safely; fire-and-forget calls consume rejected promises, while APK and Drive workflows route immediate transport errors to their existing UI error callbacks.
- Four read-only bootstrap getters (build epoch, version code, device palette JSON, and dark-mode state) are cached after asynchronous native requests so existing synchronous presentation/version helpers can continue reading safe cached values. Theme is refreshed when bootstrap values arrive.
- Native adapter reports availability explicitly; browser fallback paths are retained when the AndroidX message object is absent.
- Static source checks: adapter installed before application state initialization; all 21 HTML method names have adapter methods; all 35 method call occurrences accounted for; zero HTML `AndroidBridge` references; Promise-based boolean call sites await results.
- Not run: Gradle compile/build, JavaScript parser/runtime tests in WebView, emulator/device integration, native reply round-trip tests, timeout/error tests, camera/contact/voice/file export regression tests, iframe spoofing tests, or CI.
- Residual risk: legacy `addJavascriptInterface(AndroidBridge(), "AndroidBridge")` remains enabled in Kotlin until 002D removes it. The security migration is not complete and this branch must not be merged/released on the basis of static checks alone.


## 002D implementation record

- Removed the `addJavascriptInterface(AndroidBridge(), "AndroidBridge")` registration and all 23 `@JavascriptInterface` annotations; removed the annotation import. The Kotlin helper remains private to the Activity and is called only by the typed dispatcher or trusted native navigation handler.
- Added a fail-closed `WebViewFeature.WEB_MESSAGE_LISTENER` support check. If the installed Android System WebView does not support the secure message listener, the app displays an actionable message and exits instead of loading the privileged page without its secure transport.
- WebView now disables content access, file access, JavaScript-opened windows, multiple windows, and legacy database storage; DOM storage remains enabled for the app. Mixed content remains blocked.
- Navigation policy allows only HTTPS appassets URLs under `/assets/` to remain in the WebView. Remote subframes and unknown schemes are blocked. User-initiated external HTTPS links and the explicitly supported `tel`, `whatsapp`, `mailto`, and `sms` schemes are handed to Android external intents. HTTP destinations are not opened in the privileged WebView. A main-frame request guard in `shouldInterceptRequest` also blocks non-appassets POST navigations, for which `shouldOverrideUrlLoading` is not guaranteed to run.
- APK installation navigation remains restricted by the existing GitHub URL allowlist and now requires a user gesture. External scheme intents also require a user gesture.
- WebChrome media permission handling now grants only audio/video capture requests from the exact appassets origin; other resources/origins are denied.
- Static source checks: zero `addJavascriptInterface` occurrences; zero `@JavascriptInterface` annotations; feature support guard present; exact appassets origin/path navigation check present; remote subframe/unknown-scheme deny paths present; content access and multiple windows disabled; only audio/video capture can be granted from appassets.
- Not run: Gradle compile/build, lint, unit/instrumentation tests, emulator/device navigation tests, external intent tests, media permission tests, or WebMessage feature fallback runtime test.
- Residual risk: the typed WebMessage endpoint and dispatcher have not yet been exercised in a real WebView runtime. Batch 002 remains incomplete until 002E regression/security verification passes.


## 002E verification decision — BLOCKED

- Static review rechecked the current branch: zero HTML `AndroidBridge` references; zero `addJavascriptInterface` registrations and `@JavascriptInterface` annotations; 21 HTML methods/35 call sites mapped to the Promise adapter; 23 native dispatcher branches; origin/main-frame/envelope/payload/argument guards present.
- Gradle build, lint, Kotlin compile, JavaScript runtime, native round-trip, emulator/device, permission, navigation, and feature regression tests were not run. No GitHub Actions run was found for the current PR head. The current APK workflow does not include a `pull_request` trigger; the Android project has no checked-in Gradle wrapper, and no workflow-dispatch action or Android runtime is available in this session.
- **High-severity finding:** the packaged HTML still loads nine distinct executable JavaScript entry points: three initial scripts (Tailwind CDN, Chart.js, Supabase) and six dynamic scripts (Mammoth, PDF.js, Tesseract.js, XLSX, jsPDF, QRCode generator), plus the PDF.js worker. They execute in the appassets main-frame realm and can access the injected `WKNativeHost` object. R1 added an exact HTTPS allowlist for the six dynamic entry URLs and R2 pinned Tesseract.js to 5.1.1, but neither control verifies script bytes. The three initial remote scripts and all remote dynamic script bytes remain unverified. The main-frame gate does not distinguish trusted inline code from remote scripts.
- Required before completion: package reviewed dependencies locally or enforce immutable verified script integrity, apply a restrictive CSP, audit dynamic script loaders, and add a regression test proving unapproved scripts cannot invoke native methods. Then rerun build/lint and Android runtime regression tests.
- Detailed evidence and test matrix: `docs/security/WEBVIEW-SECURITY-002E-VERIFICATION-REPORT.md`.
- Decision: Batch 002 remains incomplete; PR #2 must remain draft and unmerged. No main-branch, Supabase, deployment, secret, or APK release changes were made.

## 002E-R1 update — dynamic loader containment (2026-12-05)

- [x] Restrict `loadScriptOnce(src)` to an explicit HTTPS URL allowlist.
- [x] Coalesce concurrent loads and add timeout/failure cleanup.
- [x] Add anonymous CORS mode and no-referrer policy to dynamically loaded scripts.
- [ ] Replace mutable Tesseract `@5` alias with an immutable version and verified integrity.
- [ ] Localize or SRI-protect initial Tailwind, Chart.js, and Supabase script dependencies.
- [ ] Constrain PDF.js/Tesseract workers, WASM, and language data.
- [ ] Add and validate restrictive CSP.
- [ ] Run Android build, lint, and WebView runtime regression tests.

R1 reduces arbitrary URL injection through the dynamic loader but does not close the remote executable-code trust boundary. Batch 002 remains blocked pending immutable dependency integrity/local packaging, CSP and worker review, and actual Android build/runtime verification. See [002E Verification Report](./WEBVIEW-SECURITY-002E-VERIFICATION-REPORT.md).

## 002E-R2 update — dependency integrity and CSP (2026-12-05)

- [x] Pin Tesseract.js URL to exact release `5.1.1` (the upstream project publishes a v5.1.1 release).
- [x] Align the dynamic loader allowlist to the exact Tesseract URL.
- [x] Add dependency, worker, font, network-origin, and CSP compatibility inventory: [002E-R2 inventory](./WEBVIEW-SECURITY-002E-R2-DEPENDENCY-CSP-INVENTORY.md).
- [ ] Verify SRI hashes or package all remote executable dependencies locally.
- [ ] Package PDF.js worker and Tesseract worker/core/WASM/language data.
- [ ] Replace Tailwind browser runtime with locally compiled CSS.
- [ ] Bundle fonts or verify explicit remote font policy.
- [ ] Refactor inline script execution and handlers for restrictive CSP.
- [ ] Enforce CSP via WebView response headers and validate all app flows.
- [ ] Run Android build, lint, and device/emulator tests.

CSP was intentionally not enabled in this increment: current HTML contains two inline script blocks, two inline style blocks, nine inline style attributes, and worker requirements. A corrected static scan found zero actual inline event-handler attributes. A permissive `script-src 'unsafe-inline'` would undermine the security goal; an untested strict policy could break app boot. HIGH remote-script trust-boundary finding remains open.


### R2.1 execution update (2026-12-05)
- Bootstrapped isolated `android/webview-vendor/` workspace with exact top-level package versions, a vendor path map, dedicated Tailwind 3.4.17 config, packaging script, SHA-256 verifier, and README.
- Added an explicit `tesseract.js-core@5.1.1` recursive dependency pin and fail-closed version check.
- Strengthened manifest verification: schema version, SHA-256 syntax, byte-count type/range, duplicate asset paths, and vendor-root path containment are checked.
- Tesseract `eng` and `ind` language-data source URLs are versioned in the map; the packaging script fails closed if those files are not staged.
- Package lockfile and vendor binaries are not generated because the execution environment could not resolve `github.com` / access package registries. No guessed integrity metadata was committed.
- Android HTML CDN references remain unchanged until local files exist. CSP remains unenforced.
- Gradle build, WebView/device, offline, and visual regression tests have not run.
- Classification: workspace scaffold and static validation hardening implemented; package resolution, authentic lockfile, vendor bytes, HTML migration, and runtime verification remain blocked/pending.


### R2.1 CI bootstrap follow-up (2026-12-05)
- Added `.github/workflows/android-webview-vendor.yml` as a read-only, review-artifact pipeline. It generates an npm lockfile on GitHub-hosted infrastructure, runs `npm ci --ignore-scripts`, fetches pinned language packages, vendors JS/WASM assets and notices, builds Tailwind 3.4.17, verifies SHA-256, and uploads artifacts.
- Added a language fetcher that only accepts the exact `@tesseract.js-data/{language}@1.0.0/4.0.0_best_int/` package path on jsDelivr, with HTTPS, host/path, gzip-header and non-empty checks. This replaces the deprecated `tessdata.projectnaptha.com` source.
- Added an HTML audit tool that calculates CSP hashes for inline script/style blocks and style attributes, inventories external script/stylesheet URLs and worker assignments, and can fail in strict mode.
- Workflow output includes the authentic lockfile, vendor assets, generated manifest, Tailwind CSS, npm audit JSON, and HTML/CSP inventory. It does not commit or deploy these outputs.
- No workflow run/artifact has been returned yet. The workflow triggers on a normal push to the feature branch. GitHub manual dispatch is unavailable until the workflow file exists on the default branch; no default-branch change is authorized. Local Android build/device verification remains pending.
