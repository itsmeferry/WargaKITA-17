# Release Readiness Checklist — WargaKITA-17

Target Branch: `security/webview-origin-bridge-002` (PR #2) -> Pending Owner Review & Merge to `main`.  
Verified CI HEAD: `5c09df03c2117999dfa2fec228c37aca29be63b9`

## Automated Gates
- [x] `android/webview-vendor/scripts/verify.mjs` passes (36 vendored assets, 21 required paths)
- [x] `android/webview-vendor/scripts/audit-html.mjs --strict` passes (0 external script URLs, 0 inline event handlers)
- [x] `npm audit --omit=optional --audit-level=high` passes in `android/webview-vendor`
- [x] `tsc -p tsconfig.json --noEmit` passes (`server.ts`, unchanged since `3239f30`)
- [x] JS syntax check (`node --check`) passes for `wargakita.html` and `index.html`
- [x] GitHub Actions `Android WebView Vendor Assets` passes (`47628899409` on `5c09df0`)
- [x] GitHub Actions `Android Feature Branch Validation` (`:app:testDebugUnitTest` 11/11, `:app:connectedDebugAndroidTest` 2/2 on KVM API 33 `aosp_atd`, `assembleDebug`) passes on `5c09df0` (Run `47628899304`, Test Reports `15978424590`, Validation APK `15979200888`)

## Database & Backend Prerequisites (Owner Controlled)
- [ ] Review and merge or sequence PR #1 (`fix/security-rpc-privileges-001` / `014`) with PR #2 (`015`)
- [ ] Apply `supabase/015_security_and_financial_hardening.sql` to staging/production Supabase (`OWNER_APPROVAL_REQUIRED`)
- [ ] Export and audit `supabase/functions/nawak-ai/` Edge Function code (`KI-01` `BLOCKED`)

## Manual Device & Release Signing (Owner Controlled)
- [ ] Install CI validation Debug APK (`15979200888`) on physical Android device and test: Login, KK/Iuran batch payment, Kas RT approval, Ronda calendar sync, NawakAI voice/chat, camera/Drive receipt upload (`DEVICE_TEST_PASS`)
- [ ] Merge PR #2 to `main`, bump `versionCode` / `versionName` as needed, and build signed release APK/AAB via `.github/workflows/build-apk.yml` after Owner approval
