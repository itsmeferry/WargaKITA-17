# Release Readiness Checklist — WargaKITA-17

Target Branch: `security/webview-origin-bridge-002` (PR #2) -> Pending Owner Review & Merge to `main`.

## Automated Gates
- [x] `android/webview-vendor/scripts/verify.mjs` passes (36 vendored assets, 21 required paths)
- [x] `android/webview-vendor/scripts/audit-html.mjs --strict` passes (0 external script URLs, 0 inline event handlers)
- [x] `npm audit --omit=optional --audit-level=high` passes in `android/webview-vendor`
- [x] `tsc -p tsconfig.json --noEmit` passes (`server.ts`)
- [x] JS syntax check (`node --check`) passes for `wargakita.html` and `index.html`
- [ ] GitHub Actions `Android Feature Branch Validation` (`:app:testDebugUnitTest`, `:app:connectedDebugAndroidTest`, `assembleDebug`) passes on latest HEAD

## Database & Backend Prerequisites (Owner Controlled)
- [ ] Review and merge or sequence PR #1 (`fix/security-rpc-privileges-001` / `014`) with PR #2 (`015`)
- [ ] Apply `supabase/015_security_and_financial_hardening.sql` to staging/production Supabase
- [ ] Export and audit `supabase/functions/nawak-ai/` Edge Function code

## Manual Device & Release Signing (Owner Controlled)
- [ ] Install CI validation Debug APK on physical Android device and test: Login, KK/Iuran batch payment, Kas RT approval, Ronda calendar sync, NawakAI voice/chat, camera/Drive receipt upload
- [ ] Bump `versionCode` / `versionName` and build signed release APK/AAB via release workflow after Owner approval
