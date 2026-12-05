# Batch 002E-R2 — Dependency Integrity & CSP Inventory

**Repository:** `itsmeferry/WargaKITA-17`  
**Branch:** `security/webview-origin-bridge-002`  
**Date:** 2026-12-05  
**Status:** IN PROGRESS — Tesseract alias pinned; CSP enforcement intentionally NOT enabled.

## 1. Scope

Inventory of executable code, worker assets, fonts, and network origins used by the packaged Android WebView document. This is not a security certification. A versioned URL or CDN allowlist does not prove byte-level integrity.

## 2. Runtime dependency inventory

| Component | Current URL/version | Loading path | Integrity status | R2 action |
|---|---|---|---|---|
| Tailwind browser CDN | `cdn.tailwindcss.com/3.4.17` | Initial script tag | No SRI; remote executable | Compile CSS locally |
| Chart.js | `chart.js@4.4.1` | Initial script tag | No SRI; remote executable | Local package or verified SRI |
| Supabase JS | `@supabase/supabase-js@2.45.4` | Initial script tag | No SRI; remote executable | Local package or verified SRI |
| Mammoth | `mammoth@1.8.0` | Dynamic allowlisted loader | No SRI | Local package or verified SRI |
| PDF.js | `pdf.js/3.11.174/pdf.min.js` | Dynamic allowlisted loader | No SRI | Local package + matching worker |
| PDF.js worker | `pdf.js/3.11.174/pdf.worker.min.js` | Runtime worker URL | No integrity control | Package beside PDF.js |
| Tesseract.js | `tesseract.js@5.1.1` | Dynamic allowlisted loader | Exact release URL; no SRI | Worker/core/lang assets still require inventory |
| XLSX | `xlsx@0.18.5` | Dynamic allowlisted loader | No SRI | Local package or verified SRI |
| jsPDF | `jspdf@2.5.1` | Dynamic allowlisted loader | No SRI | Local package or verified SRI |
| qrcode-generator | `qrcode-generator@1.4.4` | Dynamic allowlisted loader | No SRI | Local package or verified SRI |
| Google Fonts CSS | Google Fonts stylesheet | Initial stylesheet | Remote CSS; font URLs transitive | Prefer bundled fonts |
| Google Fonts assets | `fonts.gstatic.com` | CSS transitive fetch | Not locally pinned | Bundle fonts or explicitly retain origin |

## 3. Network origin inventory

Static inspection identified:
- `https://mcezxhdabiuckeztrftm.supabase.co` — Supabase REST/Auth/Storage/Edge Functions.
- `https://api.github.com` — latest release metadata.
- `https://fonts.googleapis.com` and `https://fonts.gstatic.com` — fonts.
- `https://cdn.jsdelivr.net` — browser libraries and dynamic dependencies.
- `https://cdnjs.cloudflare.com` — PDF.js and jsPDF.
- `https://cdn.tailwindcss.com` — Tailwind browser runtime.
- `https://appassets.androidplatform.net` — packaged document origin.
- `/api/notifications/broadcast` — same-origin relative endpoint; verify use in packaged Android context.

The final `connect-src` list must be based on runtime traces; this static list may omit redirects, storage endpoints, and SDK-internal requests.

## 4. Worker and transitive dependencies

- PDF.js configures its worker from cdnjs PDF.js 3.11.174. Worker and main library must match and should be packaged together.
- Tesseract.js 5.1.1 creates a worker and loads a version-matched core plus language data. The current OCR call uses the convenience `Tesseract.recognize(image, langs)` without local path options. The vendor map now defines explicit local worker/core/lang paths and `workerBlobURL: false` for the future migration.
- The former `tessdata.projectnaptha.com` GitHub Pages source is deprecated. Language data is now mapped to versioned `@tesseract.js-data/{eng,ind}@1.0.0/4.0.0_best_int/` npm package paths, the LSTM-only model tier used by default by Tesseract.js.
- Do not add broad `blob:`, `data:`, or `'wasm-unsafe-eval'` allowances to CSP without verified need and regression evidence.

## 5. CSP compatibility assessment

The HTML currently contains:
- Two inline script blocks; the main application block is approximately 1.44 MB.
- A follow-up scan that strips both inline script blocks and HTML comments found **zero actual inline event-handler attributes**. The earlier count of eight was a regex false positive from JavaScript callback/property names.
- Nine actual inline `style=` attributes and two inline `<style>` blocks (about 47.5 KB combined). The earlier count of 92 included style strings in JavaScript and was an overcount.
- Runtime-created script elements for six lazy-loaded dependencies.
- PDF.js and Tesseract worker execution. Tesseract core requires four JS loader variants and four matching WASM binaries; the packaging script now checks all eight.

A strict `script-src 'self'` blocks current inline scripts and likely breaks app boot. Adding `'unsafe-inline'` to `script-src` defeats the principal execution restriction. A CDN hostname allowlist alone is not byte integrity.

### Target policy direction — NOT ENFORCED

After local packaging and inline-script migration, start from a restrictive baseline similar to:

```text
default-src 'self';
base-uri 'self';
object-src 'none';
frame-ancestors 'none';
form-action 'self';
script-src 'self';
style-src 'self';
img-src 'self' data: blob: https:;
font-src 'self';
connect-src 'self' https://mcezxhdabiuckeztrftm.supabase.co https://api.github.com;
worker-src 'self';
manifest-src 'self';
upgrade-insecure-requests
```

This template is not ready to ship as-is. Actual image, media, font, API, worker, and blob/data requirements must be validated. Prefer CSP response headers for the packaged main document; do not assume a CSP meta element has equivalent support or enforcement.

## 6. R2 implementation status

- [x] Replace Tesseract.js major alias `@5` with exact release `@5.1.1`.
- [x] Align dynamic loader allowlist with exact URL.
- [x] Inventory initial/dynamic scripts, PDF worker, font origins, and observed API origins.
- [ ] Obtain and independently verify SRI hashes for remote dependencies retained.
- [ ] Vendor executable JS, PDF worker, Tesseract worker/core/WASM and language data as reviewed local assets.
- [x] Pin language data to maintained, versioned npm package URLs rather than deprecated GitHub Pages URLs.
- [ ] Remove runtime Tailwind CDN and compile Tailwind styles locally.
- [ ] Bundle fonts or explicitly retain verified font origins.
- [ ] Refactor inline scripts and event handlers to support restrictive script policy.
- [ ] Define and enforce CSP via Android WebView response headers.
- [ ] Validate app flows and prove unapproved scripts cannot invoke privileged native operations.
- [ ] Run Android build, lint, and device/emulator regression tests.

## 8. R2.1 CI bootstrap

A review-only GitHub Actions workflow was added at `.github/workflows/android-webview-vendor.yml`. It:
- Generates an authentic lockfile using npm on a GitHub-hosted runner.
- Installs the exact locked dependency graph with lifecycle scripts disabled.
- Downloads only the declared Tesseract language package URLs after validating the package version, language, release tier, and CDN host.
- Packages browser distributions, copies package licenses/notices, compiles Tailwind 3.4.17, and runs the SHA-256 verifier.
- Captures the npm audit JSON and HTML/CSP hash inventory.
- Uploads the lockfile, audit reports, generated manifest, CSS and vendor files as a review artifact only.

The workflow has no repository write permission and does not commit artifacts, modify `main`, deploy, or publish an APK. It has not yet produced a workflow run/artifact in this session.

## 7. Decision

Do not enable a permissive CSP merely to mark the task complete. R2 remains incomplete until executable dependencies are local or integrity-verified, inline script execution is controlled, worker dependencies are pinned, and the final policy is exercised in Android WebView.

No changes to `main`, live Supabase, repository secrets, deployment, or APK release were made.
