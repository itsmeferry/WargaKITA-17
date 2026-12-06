# Final Technical Audit — WargaKITA-17

**Audit Scope:** Full-stack repository audit & remediation on branch `security/webview-origin-bridge-002` (PR #2 -> `main`)  
**Verified Android Code & CI HEAD:** `5c09df03c2117999dfa2fec228c37aca29be63b9`  
**Audit Date:** 2026-12-06  
**Architecture Decision:** **Strategy A** — Retain existing Kotlin WebView + `WebViewAssetLoader` + vendored single-file SPA + Express/WebSocket + Supabase PostgreSQL architecture with targeted security, financial, test, and CI hardening.

---

## 1. Branch Topology & PR Reconciliation
- **`main` (`3bf6aa4`):** Untouched throughout the autonomous takeover (`v1.17.0`, `versionCode = 38`).
- **`fix/security-rpc-privileges-001` (`a9a8cad`, PR #1):** Contains `supabase/014_harden_developer_rpc_execute_privileges.sql`. Left untouched to avoid merge conflicts; superseded/complemented cleanly by `supabase/015_security_and_financial_hardening.sql`.
- **`security/webview-origin-bridge-002` (PR #2):** Cleanly delivers all WebView origin isolation, local asset vendoring, backend server/WebSocket security, SQL financial/privilege hardening, frontend parity fixes, KVM emulator CI green gate, and takeover documentation.

## 2. Android WebView Origin Isolation & Native Bridge (`IMPLEMENTED`, `INSTRUMENTATION_TEST_PASS`)
- `android/app/src/main/java/id/kebonagung/rt17/wargakita/MainActivity.kt` & `WebViewSecurityPolicy.kt`:
  - Legacy `@JavascriptInterface` (`AndroidBridge`) removed from the WebView; native bridge is exclusively registered via `WebViewCompat.addWebMessageListener("WKNativeHost", setOf(APP_ORIGIN), ...)` bound strictly to `https://appassets.androidplatform.net`.
  - `NativeMessageProtocol.parse()` rejects non-main-frame callers, untrusted origins, oversized payloads, unknown methods, and invalid envelope keys/argument types before dispatch.
  - `WebViewAssetLoader` responses inject `X-Content-Type-Options: nosniff` and `Referrer-Policy: no-referrer`.
  - `shouldBlockMainFrameRequest()` blocks untrusted HTTP(S) main-frame navigations (`403` synthetic response in test/runtime policy), `isAllowedApkDownloadUrl()` restricts GitHub API APK URLs strictly to `/repos/itsmeferry/WargaKITA-17/` and blocks userinfo, non-443 ports, dot-segments, backslashes, and control bytes, and `isAllowedDriveUrl()` enforces matching URL hygiene.
  - `intent://` handling strips `clipData`/grant flags and blocks self-package targets; async callbacks use `evalJsSafe()` escaping.

## 3. Local WebView Vendor Assets & Content Security (`UNIT_TEST_PASS`, `BUILD_PASS`)
- `android/webview-vendor/` vendors all 36 browser runtime artifacts across 21 verified paths under `android/app/src/main/assets/vendor/` (`npm audit --omit=optional --audit-level=high` = 0 vulnerabilities).
- `android/webview-vendor/scripts/audit-html.mjs` classifies same-origin `https://appassets.androidplatform.net/assets/...` URLs separately (`packagedAppAssetScriptUrls`) from remote scripts so `--strict` genuinely verifies zero remote executable scripts (`remoteScriptUrls: []`) and zero inline event handler attributes (`inlineEventHandlerAttributes: []`).
- **Residual Note (`KI-03`):** `wargakita.html` still embeds a 1.44 MB inline `<script>` and remote Google Fonts `<link>` tags; strict `script-src 'self'` CSP remains deferred to a future ES-module extraction.

## 4. Backend Express & WebSocket Hardening (`BUILD_PASS`)
- `server.ts`:
  - Disabled `X-Powered-By` and added baseline HTTP security headers (`X-Content-Type-Options: nosniff`, `X-Frame-Options: SAMEORIGIN`, `Referrer-Policy: no-referrer`, `Cross-Origin-Opener-Policy: same-origin-allow-popups`).
  - Removed JWT query-parameter auth on `/ws`: handshakes carrying `?token=` are rejected (`4001`), enforcing post-connect JSON `{"event":"auth","token":...}` authentication within a 10-second timeout.
  - Enforced `maxPayload: 64 * 1024` bytes and sliding-window per-socket rate limiting (40 frames / 10s, closing with `4008`).
  - Verified statically (`tsc -p tsconfig.json --noEmit` exit 0 on `3239f30`; `server.ts` unchanged since `3239f30`).

## 5. Database, RLS & Financial Integrity (`STATIC_REVIEW_PASS`, `OWNER_APPROVAL_REQUIRED`)
- Created `supabase/015_security_and_financial_hardening.sql` (without executing against live production Supabase):
  - Locks `current_user_role()` `search_path = public`.
  - Fixes NULL-unsafe `v_caller_role <> 'developer_admin'` comparisons in `developer_reset_user_password()` and `developer_reset_monthly_data()` using `IS DISTINCT FROM 'developer_admin'`.
  - Adds `FOR UPDATE` row locking and `p_amount > 0` validation to `record_payment_atomic()`.
  - Remediates duplicate-`due_id` cumulative overpayment bypass in `record_payments_batch_atomic()` via positive-amount validation, deterministic UUID aggregation & row locking (`FOR UPDATE`), and cumulative `already_paid + requested_amount <= amount_due` enforcement.
  - Revokes `PUBLIC, anon` `EXECUTE` grants (explicitly granting `authenticated` where operational) across RPCs and trigger functions (`fn_auto_create_dues_for_new_household`, `fn_sync_audit_logs_timestamp`).

## 6. Frontend Data & Payment Client Parity (`STATIC_REVIEW_PASS`)
- `android/app/src/main/assets/wargakita.html` & `index.html`:
  - Migrated `connectNeighborhoodWS()` to post-connect `auth` frames, marking `state.wsConnected = true` only upon verified `init`, and skipping WS polling inside the Android packaged origin (`appassets.androidplatform.net` / `WKNative.available`).
  - Updated all three `record_payment_atomic` client fallback loops to pass deterministic per-due idempotency keys (`${batchKey}:${item.due_id}`), preventing duplicate charges on retry.
  - Hardened `loadScriptOnce()` in `index.html` with `WK_WEB_SCRIPT_ALLOWLIST`, 15s timeout, `crossOrigin = "anonymous"`, and `referrerPolicy = "no-referrer"`; added `escHtml()` defense-in-depth on `cashCat` options.
  - *Runtime insight:* Chromium 83 (Android 11) fails to parse logical assignment operators inside `supabase-js 2.120.0` (`Uncaught SyntaxError: Unexpected token '='`), whereas Chromium 101+ (Android 13+, API 33) parses and executes the bundled app cleanly.

## 7. NawakAI NLU & Supabase Edge Function (`STATIC_REVIEW_PASS` client / `BLOCKED` server source)
- Client 5-layer NLU, Markdown XSS escaping, RBAC intent gating, floating draggable mascot position persistence, and bidirectional greeting bubbles reviewed in `wargakita.html` & `index.html`.
- **Blocker (`KI-01`):** `supabase/functions/nawak-ai/` source code is not stored in this repository, preventing static verification of server-side LLM prompt handling, JWT checks, and rate limiting.

## 8. Material 3 Expressive UX, Android 17 Theming & Accessibility (`STATIC_REVIEW_PASS` / `DEVICE_TEST_PASS` pending)
- Verified `--md-sys-color-*` Dynamic Color CSS tokens (`WKNative.getDevicePaletteJson()`), Extended Dark Mode (`#080d1a` -> `#243554`), edge-to-edge `WindowInsetsCompat` CSS variables, Notification Center swipe-to-dismiss + clear-all button, ARIA semantics, and `prefers-reduced-motion` fallbacks.
- Physical touch, TalkBack, camera, Drive picker, SpeechRecognizer, TTS, and calendar sync require manual validation on hardware (`DEVICE_TEST_PASS` `OWNER_APPROVAL_REQUIRED`).

## 9. Automated Verification Coverage
| Suite / Check | Scope | Result | Reference |
|---|---|---|---|
| Android JVM Unit Tests (`:app:testDebugUnitTest`) | `WebViewSecurityPolicyTest` (6) + `NativeMessageProtocolTest` (5) | **PASS (11/11)** | CI Run `47628899304` (`5c09df0`) |
| Android Instrumentation Tests (`:app:connectedDebugAndroidTest`) | `WebMessageListenerOriginIntegrationTest` (2) on KVM API 33 `aosp_atd` (`WebView 101.0.4951.61`) | **PASS (2/2, 1.332s)** | Artifact `15978424590` |
| Android Debug Build (`assembleDebug`) | Full APK packaging (`compileSdk = 37`, `targetSdk = 37`) | **PASS (23.5 MB APK)** | Artifact `15979200888` |
| WebView Vendor Asset Verification | 36 vendored assets / 21 paths + `--strict` HTML audit + `npm audit` | **PASS** | CI Run `47628899409` & local checks |
| Frontend JS Syntax Check | `node --check` on extracted `<script>` blocks in `wargakita.html` & `index.html` | **PASS (4/4 blocks)** | Local check |
| TypeScript Check (`server.ts`) | `tsc -p tsconfig.json --noEmit` | **PASS** | Phase 03 (`3239f30`, `server.ts` unchanged) |

## 10. CI/CD Emulator Root-Cause Resolution
- Eliminated both flaky TCG software-emulation failures (`ubuntu-26.04` missing `/dev/kvm` causing `libwebviewchromium.so` `SIGTRAP`) and the `WKNative.invoke` vs `WKNative.call` API mismatch in `WebMessageListenerOriginIntegrationTest.kt` without weakening any security assertion.
- `.github/workflows/android-feature-validation.yml` now runs deterministically on `ubuntu-24.04` with `/dev/kvm` permissions enabled (`crw-rw-rw- 1 root kvm`).

## 11. Residual Risks Summary
- See `docs/project/KNOWN-ISSUES.md` (`KI-01`..`KI-05`). Highest-priority pre-production items are applying `014`/`015` SQL migrations (`KI-02`), physical device smoke testing (`KI-04`), and exporting `nawak-ai` Edge Function code into Git (`KI-01`).

## 12. Governance & Security Hygiene
- Zero commits pushed to `main`; PR #2 remains unmerged and ready for Owner review.
- Zero live database migrations, secret rotations, or production deployments executed.
- Zero credentials stored in `.git/config`, workflow definitions, or documentation files.
