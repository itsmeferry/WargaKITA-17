# Project Takeover Changelog (`docs/project/CHANGELOG.md`)

> Note: Product release history remains in root [`CHANGELOG.md`](../../CHANGELOG.md). This document summarizes engineering changes delivered during the autonomous takeover on branch `security/webview-origin-bridge-002`.

## Takeover Batch (`security/webview-origin-bridge-002`)

### Added
- `docs/project/PROJECT-TAKEOVER-BASELINE.md`, `PROJECT-STATUS-MASTER.md`, `KNOWN-ISSUES.md`, `RELEASE-READINESS-CHECKLIST.md`, `FINAL-TECHNICAL-AUDIT.md`, `FINAL-RELEASE-READINESS.md`, and `docs/reports/gemini/phase-00..08/README.md`.
- `android/app/src/debug/AndroidManifest.xml` & `WebViewSecurityTestActivity.kt` (debug-only activity host for WebView instrumentation testing, including `configChanges` + portrait lock to prevent CI rotation restarts).
- `supabase/015_security_and_financial_hardening.sql` (repository-ready SQL hardening for `current_user_role`, developer RPC NULL-safety, `FOR UPDATE` locking, cumulative duplicate-`due_id` batch validation, and `EXECUTE` privilege restrictions).

### Changed
- `WebViewSecurityPolicy.kt` & `MainActivity.kt` (`def25c3`): Unified navigation/APK/Drive policy, restricted `api.github.com` APK path prefix, added `nosniff`/`no-referrer` asset headers, hardened `intent://` handling, and routed async callbacks through `evalJsSafe()`.
- `android/webview-vendor/scripts/audit-html.mjs` (`3239f30`): Categorized packaged `appassets.androidplatform.net` URLs separately from external script URLs so `--strict` accurately gates remote executable scripts.
- `server.ts` (`3239f30`): Added HTTP security headers, removed WS `?token=` query auth, added WS `maxPayload` (64 KiB), auth timeout (10s), and per-socket rate limiting.
- `android/app/src/main/assets/wargakita.html` & `index.html` (`3239f30`): Migrated WS auth to post-connect JSON frame, skipped WS polling inside Android packaged origin, made payment fallback idempotency keys deterministic per due item, and allowlisted dynamic CDN scripts in `index.html`.
- `WebViewSecurityPolicyTest.kt`, `WebMessageListenerOriginIntegrationTest.kt`, & `.github/workflows/android-feature-validation.yml` (`def25c3`, `0ba6526`, `bac7cbc`, `761a521`, `34ecbf5`, `1dfc587`, `5c09df0`):
  - Stabilized instrumentation activity hosting (`ActivityScenario` + `onRenderProcessGone` diagnostics), fixed `WKNative.call('getVersionCode', {})` promise verification to match production `wargakita.html`, and switched CI workflow to `ubuntu-24.04` with `/dev/kvm` permissions + API 33 `aosp_atd` (`x86_64`), achieving verified green CI runs `47628899304` and `47628899409`.
- `android/app/build.gradle.kts`, `MainActivity.kt`, `WebMessageListenerOriginIntegrationTest.kt`, `wargakita.html`, `index.html`, `CHANGELOG.md`, `README.md` (`7a70473`): Bumped synchronized version to `v1.17.9` (`versionCode = 39`), made instrumentation versionCode assertions dynamic via `BuildConfig.VERSION_CODE`, redesigned `README.md` header in clean Material You style, and verified CI runs `47631975097` & `47631975163`.
- `.github/workflows/build-apk.yml`, `CHANGELOG.md`: Enforced fail-closed release signing (no Debug APK fallback), added `:app:testDebugUnitTest` pre-release gate, switched SDK setup to dynamic channel-3 resolution on `ubuntu-24.04`, and updated GitHub Release notes for `v1.17.9` (`versionCode = 39`).
