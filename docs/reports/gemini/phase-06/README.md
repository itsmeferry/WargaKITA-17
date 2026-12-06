# Phase 06 — Android Build, Testing & CI Verification

**Status:** `INSTRUMENTATION_TEST_PASS` / `BUILD_PASS` (`DEVICE_TEST_PASS` gated on Owner physical device smoke test)

## Mandatory 10-Field Progress Report
- **Current phase:** Phase 06 — Android Build, Testing & Reliability Verification
- **Current batch:** Batch 1 & 2 Complete (Unit Tests + KVM Emulator Instrumentation Tests + Debug APK Assembly)
- **Completed tasks:**
  - Root-caused and resolved the persistent CI emulator failures across prior non-KVM runs (`47497531827`, `47504246917`, `47506140422`, `47509337494`, `47512050148`, `47625964936`):
    1. `ubuntu-latest` (`ubuntu-26.04`) runners lacked `/dev/kvm`, forcing QEMU TCG (`-accel off`), under which Chromium `x86_64` `CrRendererMain` (`SandboxedProcessService0`) deterministically terminated with `signal 0 (SIGTRAP), code 128 (SI_KERNEL)` at `libwebviewchromium.so + 0x017b026d` on both API 33 (`101.0.4951.61`) and API 35 (`124.0.6367.219`).
    2. Switching `.github/workflows/android-feature-validation.yml` to `runs-on: ubuntu-24.04` with explicit `/dev/kvm` udev permission enablement restored KVM hardware acceleration (`crw-rw-rw- 1 root kvm`).
    3. Running the real instrumentation suite on KVM-accelerated API 33 `aosp_atd` (`x86_64`) surfaced an authentic test/API mismatch in `WebMessageListenerOriginIntegrationTest.assetLoaderServesPackagedAppAndBlocksUntrustedMainFrame()` (`window.WKNative.invoke('getVersionCode', {})` vs. the production adapter's `window.WKNative.call('getVersionCode', {})` in `wargakita.html` line 1181), whereas an intermediate API 30 (`Chromium 83`) test also showed `supabase-js 2.120.0` requires ES2021+ syntax (`Chromium 101+`).
    4. Fixed `WebMessageListenerOriginIntegrationTest.kt` to call `window.WKNative.call('getVersionCode', {})` without weakening any security assertion and targeted KVM-backed API 33 `aosp_atd` (`x86_64`) in commit `5c09df0`.
  - Executed full `Android Feature Branch Validation` (`47628899304`) and `Android WebView Vendor Assets` (`47628899409`) on `5c09df03c2117999dfa2fec228c37aca29be63b9` with all steps green (`completed / success`).
- **Remaining tasks:** Physical Android device smoke testing (`DEVICE_TEST_PASS`) and signed release APK/AAB assembly after Owner review & PR #2 merge (`OWNER_APPROVAL_REQUIRED`).
- **Failed tests:** None on latest Android CI commit `5c09df03c2117999dfa2fec228c37aca29be63b9`.
  - *Historical note on `47491905787` (`3363fd8`):* That legacy green run pre-dated both `NativeMessageProtocol.parse` assertions (`e2d61a7`/`f122afd`) and `assetLoaderServesPackagedAppAndBlocksUntrustedMainFrame()` (`def25c3`), and therefore is superseded by `47628899304` which exercises all real origin, protocol, `WebViewAssetLoader`, `WKNative.call()`, and 403 main-frame-blocking paths.
- **Blockers:** No physical Android 14–17 OEM hardware attached in CI/sandbox (`OWNER_APPROVAL_REQUIRED` for physical validation).
- **Latest commit SHA:** `5c09df03c2117999dfa2fec228c37aca29be63b9` (Android code & CI workflow tip)
- **Changed files:**
  - `.github/workflows/android-feature-validation.yml`
  - `android/app/src/debug/AndroidManifest.xml`
  - `android/app/src/androidTest/java/id/kebonagung/rt17/wargakita/WebMessageListenerOriginIntegrationTest.kt`
- **Test evidence:**
  - **GitHub Actions `Android Feature Branch Validation` Run `47628899304`** (`5c09df03c2117999dfa2fec228c37aca29be63b9`) -> `completed / success`:
    - Step 8 (`:app:testDebugUnitTest`): `completed / success` (6 tests in `WebViewSecurityPolicyTest.kt` + 5 tests in `NativeMessageProtocolTest.kt` = 11 JVM unit tests).
    - Step 9 (`Enable KVM permissions when available`): `completed / success` (`/dev/kvm` verified `crw-rw-rw- 1 root kvm`).
    - Step 10 (`:app:connectedDebugAndroidTest` on `emulator-5554`, API 33 `aosp_atd` `x86_64`, Android System WebView `101.0.4951.61` `versionCode=495156106`): `completed / success` (`TEST-test(AVD) - 13.xml`: `tests="2" failures="0" errors="0" skipped="0"`, `time="1.332s"` — `assetLoaderServesPackagedAppAndBlocksUntrustedMainFrame` `1.003s` + `listenerIsBoundToAllowedOriginAndDistinguishesMainFrameFromSubframe` `0.329s`).
    - Step 11 (`Upload Android instrumentation test reports`): Artifact ID **`15978424590`** (`wargakita-android-instrumentation-reports-5c09df03c2117999dfa2fec228c37aca29be63b9`, `16,229` bytes).
    - Step 12 (`gradle -p android assembleDebug`): `completed / success` (`BUILD SUCCESSFUL in 20s`).
    - Step 13 (`Upload validation APK`): Artifact ID **`15979200888`** (`wargakita-android-debug-validation-5c09df03c2117999dfa2fec228c37aca29be63b9`, `23,506,029` bytes).
  - **GitHub Actions `Android WebView Vendor Assets` Run `47628899409`** (`5c09df03c2117999dfa2fec228c37aca29be63b9`) -> `completed / success`.
- **Next action:** Complete Phase 08 documentation synchronization and final audit/release readiness closure on `security/webview-origin-bridge-002`.
