# WargaKITA-17 — Project Takeover Baseline

**Date:** 2026-12-05  
**Repository:** `https://github.com/itsmeferry/WargaKITA-17`  
**Owner:** `itsmefsw`  
**Active Working Branch:** `security/webview-origin-bridge-002`  
**Base Branch (`main`) HEAD:** `3bf6aa49cd60f189ae4d49c3c48c83204ce40e98` (`v1.17.0`, Version Code 38)  
**Feature Branch HEAD at Takeover:** `369c69a21dc16fabc7923d92dde26081895d636b` (0 commits behind `main`, 149 commits ahead of `main`)  
**Open Pull Request:** PR #2 (`security(android): migrate WebView bridge to origin-restricted messaging`, base `main` <- head `security/webview-origin-bridge-002`, state: `OPEN`, mergeable: `true`)  
**Separate Unmerged Branch:** `fix/security-rpc-privileges-001` @ `a9a8cadfba44` (contains `supabase/014_harden_developer_rpc_execute_privileges.sql`)

---

## 1. Repository Reconciliation (12-Area Inspection)

| Area | Verified Repository State | Observations & Gaps |
|---|---|---|
| 1. Metadata & Ownership | Public GitHub repo `itsmeferry/WargaKITA-17`, default branch `main`, app ID `id.kebonagung.rt17.wargakita`, version `1.17.0` (`versionCode = 38`, `compileSdk = 37`, `targetSdk = 37`, `minSdk = 24`) | Clean Android + Web + Supabase stack |
| 2. Branch Topology | `main` (`3bf6aa4`), `security/webview-origin-bridge-002` (`369c69a`), `fix/security-rpc-privileges-001` (`a9a8cad`) | `security/webview-origin-bridge-002` already rebased/merged cleanly onto `3bf6aa4` (`merge-base == main`). PR #1 branch `014` SQL is not in `security/webview-origin-bridge-002` yet. |
| 3. Recent Commits | 149 commits on `002` covering Batch 002 (WebView `WKNativeHost` origin bridge), 002E-R1/R2/R2.1 (local vendoring of 36 browser assets), 002E-R3 (JVM policy/protocol tests + Android WebView instrumentation test) | Last 4 commits attempted to debug failing instrumentation test on emulator (`3363fd8`..`369c69a`). |
| 4. Pull Request #2 | Open PR #2, 68 changed files (+105,775 / -144), mergeable `clean`, 18 issue comments documenting R1/R2/R2.1/R3 execution history | Remains Open / Draft-policy until all completion gates pass and Owner explicitly approves merge. |
| 5. GitHub Actions Workflows | `.github/workflows/build-apk.yml` (`main`/tags release), `android-webview-vendor.yml`, `android-feature-validation.yml` | `Android WebView Vendor Assets` passes (`47497606236`). `Android Feature Branch Validation` failed at `47497531827` (`d85a6a45`). |
| 6. CI Failure Root Cause (`47497531827`) | Inspected downloaded job log (`145603901998`), XML report, and logcat artifact (`15923609622`) | `WebMessageListenerOriginIntegrationTest` timed out after 10s in `loadPage()` (`WebView page did not finish loading: https://appassets.androidplatform.net/assets/security-test.html`) because cold Chromium WebView init on non-KVM TCG emulator took ~75-85s against a detached `0x0` `WebView(targetContext)`. |
| 7. Android Project | `MainActivity.kt` (1729 lines), `WebViewSecurityPolicy.kt`, `NativeMessageProtocol.kt`, `RondaReminderReceiver.kt`, `EventReminderReceiver.kt`, `UpdateCheckReceiver.kt`; unit tests + `androidTest` | `AndroidBridge` is private (`@JavascriptInterface` removed); `WKNativeHost` origin-locked. `isAllowedApkUrl` allows broad `api.github.com` paths; `isAllowedDriveUrl` lacks explicit userinfo/port guards. |
| 8. WebView Vendor Assets | `android/webview-vendor/` + 36 vendored files in `android/app/src/main/assets/vendor/` (`verify.mjs` passes 36/36 files & 21 paths, `npm audit` 0 vulns) | `audit-html.mjs --strict` flags `https://appassets.androidplatform.net/assets/vendor/...` in `WK_DYNAMIC_SCRIPT_ALLOWLIST` as remote script URLs; Google Fonts remains remote; CSP meta/header not enforced yet. |
| 9. Supabase SQL & Functions | `supabase/migrations/001..004` + `supabase/005..013` | `supabase/functions/` directory is **absent** from repo (`nawak-ai` Edge Function lives outside git). `012` `record_payments_batch_atomic` allows duplicate `due_id` items in `p_items` to bypass cumulative overpayment guard; `record_payment_atomic` lacks `FOR UPDATE`; several `SECURITY DEFINER` RPCs lack explicit `REVOKE ALL ... FROM PUBLIC, anon`. |
| 10. Frontend & Server | `index.html` (14,630 lines), `android/app/src/main/assets/wargakita.html` (14,799 lines), `server.ts` (539 lines), `src/` minimal Vite wrapper | `wargakita.html` `connectNeighborhoodWS()` sends Supabase JWT in query string `?token=...` and attempts WS connection to `wss://appassets.androidplatform.net/ws` on Android! `index.html` lags behind `wargakita.html` (still uses `AndroidBridge` and older CDN scripts). `server.ts` lacks security headers & WS `maxPayload`. |
| 11. Documentation | `README.md`, `CHANGELOG.md`, `docs/security/WEBVIEW-SECURITY-*` | Historical reports preserved intact; structured `docs/project/` master status, takeover baseline, release checklist, known issues, and `docs/reports/gemini/phase-XX/` did not yet exist. |
| 12. Local Tooling Constraint | Node `v22+`, npm, Python 3, git available locally; **Java/Android SDK/Gradle/ADB not installed** in this container | All JS/HTML/vendor/static/SQL reviews run locally; Kotlin/Gradle compilation, unit tests, emulator instrumentation tests, and Debug APK builds execute via GitHub Actions on `security/webview-origin-bridge-002`. |

---

## 2. Historical Audit Reconciliation & Strategy Decision

- **Strategy Adopted:** **Strategy A (Retain Current Architecture & Improve Incrementally)** — keep Kotlin `WebView` + `WebViewAssetLoader` + `WKNativeHost` `WebMessageListener` + local vendored browser assets + single-file HTML/JS frontend (`wargakita.html` / `index.html`) + Express/WebSocket (`server.ts`) + Supabase PostgreSQL/RPCs.
- **Preserved Historical Evidence:** All prior reports under `docs/security/` (`WEBVIEW-SECURITY-HARDENING-BATCH-002.md`, `002E-R2`, `002E-R2.1`, `002E-R3`, `002E-VERIFICATION-REPORT.md`, and `evidence/002E-R2.1-run-47483273539/`) are preserved unchanged.
