import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const androidAssets = path.resolve(root, '../app/src/main/assets');
const vendorRoot = path.join(androidAssets, 'vendor');
const map = JSON.parse(fs.readFileSync(path.join(root, 'vendor-map.json'), 'utf8'));
const languages = map.packages?.['tesseract.js']?.languageAssets ?? [];

if (languages.length === 0) {
  throw new Error('No Tesseract language assets are declared in vendor-map.json.');
}

for (const language of languages) {
  const source = new URL(language.source);
  const expectedPath =
    `/npm/@tesseract.js-data/${language.language}@${language.packageVersion}/${language.release}/${language.language}.traineddata.gz`;
  if (source.protocol !== 'https:' ||
      source.hostname !== 'cdn.jsdelivr.net' ||
      source.pathname !== expectedPath ||
      language.packageVersion !== '1.0.0' ||
      language.release !== '4.0.0_best_int') {
    throw new Error(`Unapproved Tesseract language source: ${language.source}`);
  }

  const destination = path.resolve(vendorRoot, language.path);
  if (!destination.startsWith(vendorRoot + path.sep)) {
    throw new Error(`Language destination escapes vendor root: ${language.path}`);
  }

  const response = await fetch(source, { redirect: 'error' });
  if (!response.ok) {
    throw new Error(`Language download failed (${response.status}): ${language.source}`);
  }

  const bytes = Buffer.from(await response.arrayBuffer());
  if (bytes.length <= 2 || (language.gzip &&
      (bytes[0] !== 0x1f || bytes[1] !== 0x8b))) {
    throw new Error(`Downloaded language data is empty or not gzip: ${language.language}`);
  }

  fs.mkdirSync(path.dirname(destination), { recursive: true });
  fs.writeFileSync(destination, bytes);
  console.log(`Fetched ${language.language}: ${bytes.length} bytes`);
}
