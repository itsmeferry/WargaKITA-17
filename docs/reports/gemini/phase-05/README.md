# Phase 05 — Web SPA & Packaged WebView Parity

**Status:** `STATIC_REVIEW_PASS` (`BUILD_PASS` on JS syntax & vendor audit)

## Mandatory 10-Field Progress Report

- **Current phase:** Phase 05 — Web SPA & Packaged Android HTML Security Parity
- **Current batch:** Batch 2 Complete
- **Completed tasks:**
  - Removed JWT query-parameter WebSocket connection (`?token=...`) from both `android/app/src/main/assets/wargakita.html` and `index.html`; migrated to post-connect `{"event":"auth","token"}` frames after `ws.onopen` and set `state.wsConnected = true` only upon verified `init`.
  - Updated `wargakita.html` `connectNeighborhoodWS()` to skip connecting inside the Android packaged origin (`appassets.androidplatform.net` / `WKNative.available`) instead of repeatedly polling nonexistent `wss://appassets.androidplatform.net/ws`.
  - Fixed all three `record_payment_atomic` fallback loops in both `wargakita.html` and `index.html` to pass deterministic per-item idempotency keys (`${batchKey}:${item.due_id}`) rather than fresh random UUIDs per retry iteration.
  - Added `WK_WEB_SCRIPT_ALLOWLIST`, 15s load timeout, `crossOrigin = "anonymous"`, and `referrerPolicy = "no-referrer"` to `loadScriptOnce()` in `index.html`, and added `escHtml()` defense-in-depth on `cashCat` options in both files.
- **Remaining tasks:** None in repository code.
- **Failed tests:** None.
- **Blockers:** NawakAI backend Supabase Edge Function (`nawak-ai`) source is not tracked in Git (`BLOCKED`).
- **Latest commit SHA:** `3239f30223c2d7a8637f3e4275623653d2c649e2`
- **Changed files:**
  - `android/app/src/main/assets/wargakita.html`
  - `index.html`
- **Test evidence:**
  - `node --check` on extracted scripts from both `wargakita.html` (2 inline script blocks) and `index.html` (2 inline script blocks) -> exit 0.
  - `node android/webview-vendor/scripts/audit-html.mjs --strict` -> exit 0.
- **Next action:** Synchronize final CI artifacts in Phase 06 & Phase 08.
