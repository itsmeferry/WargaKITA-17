# WargaKITA-17 — Project Status Master

**Repository:** `https://github.com/itsmeferry/WargaKITA-17`  
**Working Branch:** `security/webview-origin-bridge-002`  
**Open PR:** #2 (`security/webview-origin-bridge-002` -> `main`)  
**Last Updated:** 2026-12-05

## Phase-by-Phase Status Checklist

| Phase | Scope | Status | Evidence / Notes |
|---|---|---|---|
| Phase 00 | Repository Reconciliation & Baseline | `STATIC_REVIEW_PASS` | `docs/project/PROJECT-TAKEOVER-BASELINE.md`, `docs/reports/gemini/phase-00/README.md` |
| Phase 01 | Security Foundation (WebView origin, bridge, URL allowlists, XSS, CSP/audit, SQL/RPC & server hardening) | `AUDIT_IN_PROGRESS` | Auditing `MainActivity.kt`, `wargakita.html`, `server.ts`, `audit-html.mjs`, `supabase/*.sql` |
| Phase 02 | WebView Runtime & Integration Reliability (Fix CI `47497531827` emulator failure + full R3 bridge tests) | `IMPLEMENTATION_IN_PROGRESS` | Root-caused `WebMessageListenerOriginIntegrationTest` cold-start 10s timeout on TCG emulator |
| Phase 03 | Payment & Financial Integrity (Batch duplicate-due guard, row locking, deterministic idempotency keys) | `AUDIT_COMPLETE` | Identified duplicate `due_id` bypass in `012` `record_payments_batch_atomic`, missing `FOR UPDATE` in `record_payment_atomic`, and non-deterministic retry idempotency in JS fallback |
| Phase 04 | NawakAI Backend & Server Security (Client NLU/markdown/RBAC + `server.ts` WS/HTTP + Edge Function gap) | `AUDIT_IN_PROGRESS` | `supabase/functions/nawak-ai/` absent from repo (server-side Edge Function deployment `OWNER_APPROVAL_REQUIRED` / `BLOCKED` for live source audit); client NLU & `server.ts` under remediation |
| Phase 05 | Frontend Data & Architecture (`wargakita.html` / `index.html` parity, WS token-in-query & appassets WS fix) | `AUDIT_COMPLETE` | Found `connectNeighborhoodWS()` attempting `wss://appassets.androidplatform.net/ws?token=...` |
| Phase 06 | Android Build, Testing & Reliability (JVM unit tests, emulator instrumentation tests, Debug APK CI gate) | `NOT_STARTED` | Pending Phase 01–02 push & GitHub Actions CI run |
| Phase 07 | Performance, UX & Accessibility (Material 3 Expressive, dark mode, NawakAI voice/bubble, notification swipe) | `NOT_STARTED` | Pending static UX/a11y audit |
| Phase 08 | Documentation & Operational Readiness (`RELEASE-READINESS-CHECKLIST.md`, `KNOWN-ISSUES.md`, `CHANGELOG.md`) | `NOT_STARTED` | Pending completion of Phases 01–07 |
| Final Audit | `FINAL-TECHNICAL-AUDIT.md` & `FINAL-RELEASE-READINESS.md` | `NOT_STARTED` | Pending all gates |

## Top 3 Priority Blockers

1. **Android Emulator Instrumentation CI Failure (`47497531827`):** `WebMessageListenerOriginIntegrationTest.loadPage()` uses a detached `0x0` `WebView` with a 10-second `CountDownLatch`, timing out during Chromium WebView cold start (~75–85s on TCG software emulation) and lacking Activity-hosted / `WKNative` JS adapter / `MainActivity` interception coverage.
2. **Financial & Privilege Gaps in SQL + Client Fallback (`012` / `wargakita.html`):** `record_payments_batch_atomic` does not aggregate duplicate `due_id` items before checking remaining balance, `record_payment_atomic` lacks `FOR UPDATE`, `SECURITY DEFINER` RPCs outside PR #1 lack `REVOKE ALL ... FROM PUBLIC, anon`, and JS batch-fallback generates fresh random idempotency keys per loop iteration.
3. **WebSocket JWT Leak & Missing Edge Function Source (`wargakita.html` / `server.ts` / Supabase):** `connectNeighborhoodWS()` passes the Supabase JWT in `?token=...` query string and tries opening WebSockets to `wss://appassets.androidplatform.net/ws` from Android WebView; meanwhile `supabase/functions/nawak-ai/` source is not committed in Git.

## Environment & Governance Constraints (Explicit)

- Local container has Node/Python/Git only (no Java/Android SDK/ADB); Gradle/emulator verification runs via GitHub Actions on `security/webview-origin-bridge-002`.
- No physical Android device attached (`DEVICE_TEST_PASS` remains gated for Owner physical handset validation).
- Live Supabase SQL migrations (`supabase/015_*.sql`), PR #2 merge to `main`, production deployment, secret changes, and signed APK releases require explicit Owner approval (`OWNER_APPROVAL_REQUIRED`).
