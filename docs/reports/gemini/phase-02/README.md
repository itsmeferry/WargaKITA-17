# Phase 02 — Android WebView Security & Origin Bridge Hardening

**Status:** `IMPLEMENTED` / `STATIC_REVIEW_PASS` (CI Gradle unit & emulator instrumentation verification running in Phase 06)

## Mandatory 10-Field Progress Report

- **Current phase:** Phase 02 — Android WebView Security & Origin-Restricted Native Bridge
- **Current batch:** Batch 1 Complete
- **Completed tasks:**
  - Expanded `WebViewSecurityPolicy.kt` with `NavigationDecision` enum, `shouldBlockMainFrameRequest()`, `evaluateNavigationAction()`, hardened `isAllowedApkDownloadUrl()` (restricts `api.github.com` to `/repos/itsmeferry/WargaKITA-17/`, rejects userinfo, non-443 ports, dot-segments, backslashes, and control characters), and hardened `isAllowedDriveUrl()`.
  - Updated `MainActivity.kt` to delegate URL/navigation checks to `WebViewSecurityPolicy`, inject `X-Content-Type-Options: nosniff` and `Referrer-Policy: no-referrer` headers on `WebViewAssetLoader` responses, strip `clipData`/flags and block self-package targets in `intent://` handling, and route asynchronous JS callbacks through `evalJsSafe()`.
  - Expanded `WebViewSecurityPolicyTest.kt` to cover `shouldBlockMainFrameRequest()`, `evaluateNavigationAction()`, `isAllowedApkDownloadUrl()`, and `isAllowedDriveUrl()`.
  - Added debug-only `WebViewSecurityTestActivity` (`android/app/src/debug/`) and rewrote `WebMessageListenerOriginIntegrationTest.kt` to host the `WebView` in a live `ActivityScenario` window with a 60s cold-start timeout, `onReceivedError` fail-fast, `WKNative.invoke('getVersionCode')` Promise round-trip, and `WebViewAssetLoader` + 403 untrusted-main-frame verification.
- **Remaining tasks:** Capture final CI Gradle unit + emulator instrumentation test results in Phase 06; physical Android 17 device testing remains `BLOCKED` (`OWNER_APPROVAL_REQUIRED`).
- **Failed tests:** Historical run `47497531827` failed due to 10s `CountDownLatch` on a detached `0x0` WebView during ~80s TCG software cold start; remediated in `def25c3`.
- **Blockers:** No local Java/Android SDK or physical device in sandbox; Android tests execute on GitHub Actions.
- **Latest commit SHA:** `3239f30223c2d7a8637f3e4275623653d2c649e2`
- **Changed files:**
  - `android/app/src/main/java/id/kebonagung/rt17/wargakita/WebViewSecurityPolicy.kt`
  - `android/app/src/main/java/id/kebonagung/rt17/wargakita/MainActivity.kt`
  - `android/app/src/debug/AndroidManifest.xml`
  - `android/app/src/debug/java/id/kebonagung/rt17/wargakita/WebViewSecurityTestActivity.kt`
  - `android/app/src/test/java/id/kebonagung/rt17/wargakita/WebViewSecurityPolicyTest.kt`
  - `android/app/src/androidTest/java/id/kebonagung/rt17/wargakita/WebMessageListenerOriginIntegrationTest.kt`
- **Test evidence:** Pending CI workflow `47504246917` on commit `3239f30`.
- **Next action:** Record exact `:app:testDebugUnitTest`, `:app:connectedDebugAndroidTest`, and `assembleDebug` results from CI.
