# Project Takeover Changelog (`docs/project/CHANGELOG.md`)

> Note: Product release history remains in root [`CHANGELOG.md`](../../CHANGELOG.md). This document summarizes engineering changes delivered during the autonomous takeover on branch `security/webview-origin-bridge-002`.

## Takeover Batch (`security/webview-origin-bridge-002`)

### Added
- `docs/project/PROJECT-TAKEOVER-BASELINE.md`, `PROJECT-STATUS-MASTER.md`, `KNOWN-ISSUES.md`, `RELEASE-READINESS-CHECKLIST.md`, `FINAL-TECHNICAL-AUDIT.md`, `FINAL-RELEASE-READINESS.md`, and `docs/reports/gemini/phase-00..08/README.md`.
- `android/app/src/debug/AndroidManifest.xml` & `WebViewSecurityTestActivity.kt` (debug-only activity host for WebView instrumentation testing).
- `supabase/015_security_and_financial_hardening.sql` (repository-ready SQL hardening for `current_user_role`, developer RPC NULL-safety, `FOR UPDATE` locking, cumulative duplicate-`due_id` batch validation, and `EXECUTE` privilege restrictions).

### Changed
- `WebViewSecurityPolicy.kt` & `MainActivity.kt`: Unified navigation/APK/Drive policy, restricted `api.github.com` APK path prefix, added `nosniff`/`no-referrer` asset headers, hardened `intent://` handling, and routed async callbacks through `evalJsSafe()`.
- `WebViewSecurityPolicyTest.kt` & `WebMessageListenerOriginIntegrationTest.kt`: Expanded policy regression unit tests and stabilized Android emulator bridge/asset-loader tests with `ActivityScenario` and a 60s cold-start window.
- `android/webview-vendor/scripts/audit-html.mjs`: Categorized packaged `appassets.androidplatform.net` URLs separately from external script URLs so `--strict` accurately gates remote executable scripts.
- `server.ts`: Added HTTP security headers, removed WS `?token=` query auth, added WS `maxPayload` (64 KiB), auth timeout (10s), and per-socket rate limiting.
- `android/app/src/main/assets/wargakita.html` & `index.html`: Migrated WS auth to post-connect JSON frame, skipped WS polling inside Android packaged origin, made payment fallback idempotency keys deterministic per due item, and allowlisted dynamic CDN scripts in `index.html`.
