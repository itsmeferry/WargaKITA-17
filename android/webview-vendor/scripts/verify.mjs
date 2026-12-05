import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const androidAssets = path.resolve(root, '../app/src/main/assets');
const manifestPath = path.resolve(androidAssets, 'vendor/vendor-manifest.json');
if (!fs.existsSync(manifestPath)) {
  throw new Error('Vendor manifest is missing. Run npm run vendor after staging all verified inputs.');
}
const manifest = JSON.parse(fs.readFileSync(manifestPath, 'utf8'));
const map = JSON.parse(fs.readFileSync(path.join(root, 'vendor-map.json'), 'utf8'));
const lockfilePath = path.join(root, 'package-lock.json');
if (!fs.existsSync(lockfilePath)) throw new Error('npm package-lock.json is missing.');
const lockfile = JSON.parse(fs.readFileSync(lockfilePath, 'utf8'));
const lockfileSha256 = crypto.createHash('sha256').update(fs.readFileSync(lockfilePath)).digest('hex');
if (manifest.schemaVersion !== 1 || manifest.algorithm !== 'SHA-256' ||
    manifest.lockfileVersion !== lockfile.lockfileVersion ||
    manifest.lockfileSha256 !== lockfileSha256 ||
    !Array.isArray(manifest.files) || manifest.files.length === 0) {
  throw new Error('Invalid vendor manifest schema or npm lockfile provenance.');
}
const seenPaths = new Set();
for (const entry of manifest.files) {
  if (typeof entry.path !== 'string' || !entry.path ||
      typeof entry.sha256 !== 'string' || !/^[a-f0-9]{64}$/.test(entry.sha256) ||
      !Number.isSafeInteger(entry.bytes) || entry.bytes <= 0) {
    throw new Error('Invalid vendor manifest file record.');
  }
  if (seenPaths.has(entry.path)) throw new Error(`Duplicate vendor asset path: ${entry.path}`);
  seenPaths.add(entry.path);
  if (entry.package !== 'tesseract-language-data') {
    const locked = lockfile.packages[`node_modules/${entry.package}`];
    if (!locked || locked.version !== entry.version ||
        locked.resolved !== entry.resolved || locked.integrity !== entry.integrity ||
        typeof entry.resolved !== 'string' || !entry.resolved.startsWith('https://') ||
        typeof entry.integrity !== 'string' || !entry.integrity.startsWith('sha512-')) {
      throw new Error(`npm lockfile provenance mismatch: ${entry.path}`);
    }
  } else {
    const expected = (map.packages?.['tesseract.js']?.languageAssets ?? [])
      .find((language) => language.language === entry.language);
    if (!expected || expected.path !== (entry.path.startsWith('vendor/') ? entry.path.slice(7) : '') ||
        expected.source !== entry.source || expected.release !== entry.version ||
        expected.packageVersion !== entry.packageVersion) {
      throw new Error(`Tesseract language source mismatch: ${entry.path}`);
    }
  }
  const file = path.resolve(androidAssets, entry.path);
  if (!file.startsWith(path.resolve(androidAssets, 'vendor') + path.sep) || !fs.existsSync(file)) {
    throw new Error(`Missing or out-of-scope asset: ${entry.path}`);
  }
  const bytes = fs.readFileSync(file);
  const actual = crypto.createHash('sha256').update(bytes).digest('hex');
  if (actual !== entry.sha256) throw new Error(`SHA-256 mismatch: ${entry.path}`);
  if (bytes.length !== entry.bytes) throw new Error(`Size mismatch: ${entry.path}`);
  if (entry.package === 'tesseract-language-data' &&
      (bytes.length <= 2 || bytes[0] !== 0x1f || bytes[1] !== 0x8b)) {
    throw new Error(`Tesseract language data is not valid gzip: ${entry.path}`);
  }
}

const requiredPaths = new Set();
for (const spec of Object.values(map.packages)) {
  for (const file of spec.files ?? []) requiredPaths.add(`vendor/${file.to}`);
  if (spec.recursivePackage) {
    for (const required of spec.requiredCoreFiles ?? []) {
      requiredPaths.add(`vendor/${spec.recursiveDestination}/${required}`);
    }
  }
  for (const language of spec.languageAssets ?? []) requiredPaths.add(`vendor/${language.path}`);
}
if (map.runtime?.tailwindCss) requiredPaths.add(map.runtime.tailwindCss);
for (const required of requiredPaths) {
  if (!seenPaths.has(required)) throw new Error(`Required vendor asset missing from manifest: ${required}`);
}
console.log(`Verified ${manifest.files.length} vendored assets and ${requiredPaths.size} required paths.`);
