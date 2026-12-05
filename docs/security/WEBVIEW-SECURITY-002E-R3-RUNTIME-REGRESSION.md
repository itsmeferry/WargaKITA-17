# Batch 002E-R3 — WebView Security Runtime Regression

Status: **IN PROGRESS**  
Branch: `security/webview-origin-bridge-002`  
PR: #2 (Draft; do not merge)

## Scope

This batch verifies the security boundary introduced by 002A–002E-R2.1 without changing the app's production data, Supabase project, secrets, deployment, or release configuration.

## Implemented in this batch

- Extracted URL/origin decisions into `WebViewSecurityPolicy`, a pure JVM policy class shared by WebView request interception, navigation checks, and native-message source validation.
- Added JVM regression tests for exact HTTPS appassets host matching, default/443 ports, user-info rejection, external/subdomain rejection, path traversal and encoded separator rejection, and main-frame-only native messages.
- Added JVM tests for the production origin predicate and native-message envelope parser, wired to `:app:testDebugUnitTest`.
- Added an Android instrumentation test using a real Android System WebView to verify origin-scoped `WKNativeHost` injection and `isMainFrame` reporting for trusted main-frame, trusted subframe, and foreign-origin documents.
- Added AndroidX instrumentation dependencies and an emulator CI step running `:app:connectedDebugAndroidTest` before APK assembly.

## Regression matrix

| ID | Scenario | Expected result | Evidence |
|---|---|---|---|
| R3-01 | Appassets HTTPS URL under `/assets/` | Allow | JVM test |
| R3-02 | HTTP, foreign host, deceptive subdomain | Reject | JVM test |
| R3-03 | Non-default port or URL user-info | Reject | JVM test |
| R3-04 | Path traversal / encoded separator | Reject | JVM test |
| R3-05 | Native message from appassets main frame | Allow origin policy | JVM protocol test + Android WebView instrumentation test |
| R3-06 | Native message from subframe | Reject before native dispatch | JVM protocol test + Android WebView instrumentation verifies `isMainFrame=false` |
| R3-07 | Native message from foreign origin | Do not inject native object / reject | JVM protocol test + Android WebView instrumentation test |
| R3-08 | Unknown native method / extra or missing args | Reject before dispatch | JVM protocol tests for unknown method and exact envelope; dispatcher argument-schema static review |
| R3-09 | Oversized or malformed message envelope | Reject before dispatch | JVM protocol tests for malformed JSON, invalid fields, and >20 MiB payload |
| R3-10 | External main-frame navigation / POST navigation | Block in WebView | Device runtime test pending |
| R3-11 | JS bridge timeout / missing reply | Promise rejects and pending entry clears | Static review; runtime test pending |
| R3-12 | Core app workflows using native methods | No regression | Owner reported broad feature test PASS; targeted security regression pending |

## Manual device test procedure still required

Run on the Debug validation APK installed on a physical device:

1. Confirm the packaged app loads at `https://appassets.androidplatform.net/assets/wargakita.html`.
2. Confirm normal internal app navigation and hash/section navigation remain in the WebView.
3. Attempt to navigate the main frame to an unrelated HTTPS website; it must not replace the app document in the WebView.
4. Confirm external links opened by an explicit user gesture are handed to the external browser, not loaded as app content.
5. Confirm a link or form POST cannot navigate the WebView to an external main-frame document.
6. Exercise native-backed features: camera, file picker, contact picker, calendar sync, notification, voice input/TTS, file export/share, and brightness/system-bar controls.
7. Confirm permissions are only requested in response to the intended feature flow and denied permissions do not crash the app.
8. Verify no JavaScript console/runtime errors appear during the above flows.

The negative origin and malformed-message cases require a dedicated test harness or instrumentation run; do not simulate them by browsing to an untrusted website and assume that covers every dispatcher branch.

## Completion gates

- [ ] JVM policy and protocol regression tests pass in GitHub Actions.
- [ ] Android Debug APK build passes after test task.
- [ ] Android emulator instrumentation test passes for allowed origin, foreign origin, and main-frame/subframe behavior.
- [ ] Malformed envelope, unknown method, invalid argument, oversized payload, and subframe cases are exercised against the actual bridge.
- [ ] Timeout and rejected-promise behavior is verified.
- [ ] Targeted physical-device regression passes.
- [ ] Final static review of the complete R3 diff.
- [ ] PR #2 remains Draft until a separate owner decision.

## Limitations

A passing JVM policy test proves the shared URL/origin predicate, not the full Android WebView runtime. The WebMessageListener allowlist, reply behavior, navigation callbacks, and JS timeout lifecycle still need actual WebView runtime coverage. The Android instrumentation test exercises the actual AndroidX WebView message-listener origin injection and frame metadata. The app's production parser/policy are separately exercised by JVM tests. This does not yet cover the full MainActivity navigation callbacks, POST navigation, or every native feature end-to-end. The broad device test reported by the owner is useful compatibility evidence but is not a substitute for the remaining targeted security cases above.
