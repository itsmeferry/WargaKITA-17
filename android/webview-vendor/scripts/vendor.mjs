import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const androidAssets = path.resolve(root, '../app/src/main/assets');
const vendorRoot = path.join(androidAssets, 'vendor');
const nodeModules = path.join(root, 'node_modules');
const map = JSON.parse(fs.readFileSync(path.join(root, 'vendor-map.json'), 'utf8'));
const records = [];

function sha256(file) {
  return crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex');
}

function copyVerifiedSource(sourceRelative, destinationRelative, packageName, version) {
  const source = path.resolve(nodeModules, sourceRelative);
  const destination = path.resolve(vendorRoot, destinationRelative);
  if (!source.startsWith(nodeModules + path.sep) || !destination.startsWith(vendorRoot + path.sep)) {
    throw new Error('Refusing path outside approved vendor roots');
  }
  if (!fs.existsSync(source) || !fs.statSync(source).isFile()) {
    throw new Error(`Missing vendor input: ${packageName}@${version}: ${sourceRelative}`);
  }
  fs.mkdirSync(path.dirname(destination), { recursive: true });
  fs.copyFileSync(source, destination);
  records.push({
    package: packageName,
    version,
    source: sourceRelative,
    path: path.relative(androidAssets, destination).split(path.sep).join('/'),
    bytes: fs.statSync(destination).size,
    sha256: sha256(destination)
  });
}

function copyPackageTree(packageName, destinationRelative) {
  const packageRoot = path.resolve(nodeModules, packageName);
  if (!packageRoot.startsWith(nodeModules + path.sep) || !fs.existsSync(packageRoot)) {
    throw new Error(`Missing transitive package: ${packageName}`);
  }
  const destinationRoot = path.resolve(vendorRoot, destinationRelative);
  fs.mkdirSync(destinationRoot, { recursive: true });
  const visit = (dir) => {
    for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
      const source = path.join(dir, entry.name);
      if (entry.isDirectory()) visit(source);
      else if (/\.(?:js|wasm)$/i.test(entry.name)) {
        const relative = path.relative(packageRoot, source);
        const destination = path.join(destinationRoot, relative);
        fs.mkdirSync(path.dirname(destination), { recursive: true });
        fs.copyFileSync(source, destination);
        records.push({
          package: packageName,
          version: readPackageVersion(packageRoot),
          source: path.relative(nodeModules, source).split(path.sep).join('/'),
          path: path.relative(androidAssets, destination).split(path.sep).join('/'),
          bytes: fs.statSync(destination).size,
          sha256: sha256(destination)
        });
      }
    }
  };
  visit(packageRoot);
}

function readPackageVersion(packageRoot) {
  const pkg = JSON.parse(fs.readFileSync(path.join(packageRoot, 'package.json'), 'utf8'));
  return pkg.version;
}

for (const [packageName, spec] of Object.entries(map.packages)) {
  const installed = JSON.parse(fs.readFileSync(path.join(nodeModules, packageName, 'package.json'), 'utf8'));
  if (installed.version !== spec.version) {
    throw new Error(`Version mismatch for ${packageName}: expected ${spec.version}, got ${installed.version}`);
  }
  for (const file of spec.files) {
    copyVerifiedSource(file.from, file.to, packageName, spec.version);
  }
  if (spec.recursivePackage) {
    if (!spec.recursiveVersion) {
      throw new Error(`Missing recursiveVersion for ${packageName} -> ${spec.recursivePackage}`);
    }
    const recursiveRoot = path.resolve(nodeModules, spec.recursivePackage);
    if (!recursiveRoot.startsWith(nodeModules + path.sep) || !fs.existsSync(recursiveRoot)) {
      throw new Error(`Missing transitive package: ${spec.recursivePackage}`);
    }
    const recursiveInstalled = readPackageVersion(recursiveRoot);
    if (recursiveInstalled !== spec.recursiveVersion) {
      throw new Error(`Version mismatch for ${spec.recursivePackage}: expected ${spec.recursiveVersion}, got ${recursiveInstalled}`);
    }
    copyPackageTree(spec.recursivePackage, spec.recursiveDestination);
    for (const required of spec.requiredCoreFiles ?? []) {
      const requiredPath = path.resolve(vendorRoot, spec.recursiveDestination, required);
      if (!requiredPath.startsWith(vendorRoot + path.sep) ||
          !fs.existsSync(requiredPath) || !fs.statSync(requiredPath).isFile() ||
          fs.statSync(requiredPath).size <= 0) {
        throw new Error(`Missing required Tesseract core asset: ${required}`);
      }
    }
  }
}

const missingLanguages = [];
for (const language of map.packages['tesseract.js']?.languageAssets ?? []) {
  const file = path.resolve(vendorRoot, language.path);
  if (!file.startsWith(vendorRoot + path.sep) || !fs.existsSync(file) || !fs.statSync(file).isFile()) {
    missingLanguages.push(language.path);
    continue;
  }
  if (fs.statSync(file).size <= 2) {
    throw new Error(`Tesseract language data is empty or truncated: ${language.path}`);
  }
  if (language.gzip && (() => {
    const header = fs.readFileSync(file).subarray(0, 2);
    return header[0] !== 0x1f || header[1] !== 0x8b;
  })()) {
    throw new Error(`Tesseract language data is not a gzip stream: ${language.path}`);
  }
  records.push({
    package: 'tesseract-language-data',
    version: language.release,
    language: language.language,
    source: language.source,
    path: path.relative(androidAssets, file).split(path.sep).join('/'),
    bytes: fs.statSync(file).size,
    sha256: sha256(file)
  });
}
if (missingLanguages.length) {
  throw new Error('Tesseract language data not staged from the listed pinned sources: ' + missingLanguages.join(', '));
}

const licenseTargets = new Map(
  Object.entries(map.packages).map(([packageName, spec]) => [packageName, spec.version])
);
for (const spec of Object.values(map.packages)) {
  if (spec.recursivePackage) licenseTargets.set(spec.recursivePackage, spec.recursiveVersion);
}
for (const [packageName, expectedVersion] of licenseTargets) {
  const packageRoot = path.resolve(nodeModules, packageName);
  if (!packageRoot.startsWith(nodeModules + path.sep) || !fs.existsSync(packageRoot)) {
    throw new Error(`Missing package for license review: ${packageName}`);
  }
  const actualVersion = readPackageVersion(packageRoot);
  if (actualVersion !== expectedVersion) {
    throw new Error(`License package version mismatch for ${packageName}: expected ${expectedVersion}, got ${actualVersion}`);
  }
  const licenseNames = ['LICENSE', 'LICENSE.md', 'NOTICE', 'NOTICE.md', 'COPYING'];
  for (const licenseName of licenseNames) {
    const source = path.join(packageRoot, licenseName);
    if (!fs.existsSync(source) || !fs.statSync(source).isFile()) continue;
    const destination = path.join(vendorRoot, 'licenses', packageName.replaceAll('/', '__'), licenseName);
    fs.mkdirSync(path.dirname(destination), { recursive: true });
    fs.copyFileSync(source, destination);
    records.push({
      package: packageName,
      version: expectedVersion,
      source: path.relative(nodeModules, source).split(path.sep).join('/'),
      path: path.relative(androidAssets, destination).split(path.sep).join('/'),
      bytes: fs.statSync(destination).size,
      sha256: sha256(destination)
    });
  }
}

const manifestPath = path.resolve(root, map.generatedManifest);
fs.mkdirSync(path.dirname(manifestPath), { recursive: true });
fs.writeFileSync(manifestPath, JSON.stringify({
  schemaVersion: map.schemaVersion,
  generatedAt: new Date().toISOString(),
  algorithm: map.sha256,
  files: records.sort((a, b) => a.path.localeCompare(b.path))
}, null, 2) + '\n');
console.log(`Packaged and hashed ${records.length} browser assets.`);
