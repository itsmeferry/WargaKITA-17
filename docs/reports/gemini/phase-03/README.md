# Phase 03 — Backend Express Server & WebSocket Security

**Status:** `BUILD_PASS`

## Mandatory 10-Field Progress Report

- **Current phase:** Phase 03 — Backend Express & WebSocket Hardening
- **Current batch:** Batch 2 Complete
- **Completed tasks:**
  - Disabled `X-Powered-By` and added baseline HTTP security headers (`X-Content-Type-Options: nosniff`, `X-Frame-Options: SAMEORIGIN`, `Referrer-Policy: no-referrer`, `Cross-Origin-Opener-Policy: same-origin-allow-popups`) in `server.ts`.
  - Eliminated JWT query-string authentication (`?token=...`) from `/ws`: server closes handshake URLs bearing `token` query params (`4001`) and enforces post-connect `{"event":"auth","token":...}` authentication.
  - Added `maxPayload: 64 * 1024`, a 10-second unauthenticated socket timeout, and a per-connection sliding-window rate limit (40 frames / 10s, closing with `4008`) to `WebSocketServer`.
- **Remaining tasks:** Live production server deployment is `OWNER_APPROVAL_REQUIRED` (out of scope for takeover).
- **Failed tests:** None.
- **Blockers:** None in repository scope.
- **Latest commit SHA:** `3239f30223c2d7a8637f3e4275623653d2c649e2`
- **Changed files:**
  - `server.ts`
- **Test evidence:**
  - `tsc -p tsconfig.json --noEmit` -> exit 0 (`TSC_EXIT=0`).
- **Next action:** Keep web/Android WS clients aligned with frame-based auth (done in Phase 05).
