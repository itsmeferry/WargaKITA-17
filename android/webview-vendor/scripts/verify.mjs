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
if (manifest.algorithm !== 'SHA-256' || !Array.isArray(manifest.files) || manifest.files.length === 0) {
  throw new Error('Invalid vendor manifest schema.');
}
for (const entry of manifest.files) {
  const file = path.resolve(androidAssets, entry.path);
  if (!file.startsWith(path.resolve(androidAssets, 'vendor') + path.sep) || !fs.existsSync(file)) {
    throw new Error(`Missing or out-of-scope asset: ${entry.path}`);
  }
  const actual = crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex');
  if (actual !== entry.sha256) throw new Error(`SHA-256 mismatch: ${entry.path}`);
  if (fs.statSync(file).size !== entry.bytes) throw new Error(`Size mismatch: ${entry.path}`);
}
console.log(`Verified ${manifest.files.length} vendored assets.`);
