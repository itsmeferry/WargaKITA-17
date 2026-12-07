import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const androidAssets = path.resolve(root, '../app/src/main/assets');
const vendorRoot = path.join(androidAssets, 'vendor');
const nodeModules = path.join(root, 'node_modules');
const map = JSON.parse(fs.readFileSync(path.join(root, 'vendor-map.json'), 'utf8'));
const lockfilePath = path.join(root, 'package-lock.json');
if (!fs.existsSync(lockfilePath)) {
  throw new Error('Authentic package-lock.json is required. Run npm install --package-lock-only first.');
}
const lockfile = JSON.parse(fs.readFileSync(lockfilePath, 'utf8'));
if (!Number.isInteger(lockfile.lockfileVersion) || lockfile.lockfileVersion < 3 ||
    !lockfile.packages || typeof lockfile.packages !== 'object') {
  throw new Error('npm lockfile v3 or newer is required.');
}
const records = [];

function sha256(file) {
  return crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex');
}

function packageProvenance(packageName, expectedVersion) {
  const entry = lockfile.packages[`node_modules/${packageName}`];
  if (!entry || entry.version !== expectedVersion ||
      typeof entry.resolved !== 'string' || !entry.resolved.startsWith('https://') ||
      typeof entry.integrity !== 'string' || !entry.integrity.startsWith('sha512-')) {
    throw new Error(`Missing or invalid lockfile provenance for ${packageName}@${expectedVersion}`);
  }
  return { resolved: entry.resolved, integrity: entry.integrity };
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
  const provenance = packageProvenance(packageName, version);
  fs.mkdirSync(path.dirname(destination), { recursive: true });
  fs.copyFileSync(source, destination);
  records.push({
    package: packageName,
    version,
    ...provenance,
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
  const packageVersion = readPackageVersion(packageRoot);
  const provenance = packageProvenance(packageName, packageVersion);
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
          version: packageVersion,
          ...provenance,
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
    packageVersion: language.packageVersion,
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

const tailwindRelativePath = map.runtime?.tailwindCss;
if (typeof tailwindRelativePath !== 'string' || !tailwindRelativePath) {
  throw new Error('Tailwind output path is missing from vendor-map.json.');
}
const tailwindFile = path.resolve(androidAssets, tailwindRelativePath);
if (!tailwindFile.startsWith(vendorRoot + path.sep) ||
    !fs.existsSync(tailwindFile) || !fs.statSync(tailwindFile).isFile() ||
    fs.statSync(tailwindFile).size <= 0) {
  throw new Error('Compiled Tailwind CSS is missing or empty. Run npm run build:tailwind first.');
}
const tailwindVersion = map.packages.tailwindcss?.version;
const tailwindProvenance = packageProvenance('tailwindcss', tailwindVersion);
records.push({
  package: 'tailwindcss',
  version: tailwindVersion,
  ...tailwindProvenance,
  source: 'generated from src/tailwind.css using tailwind.config.cjs',
  path: path.relative(androidAssets, tailwindFile).split(path.sep).join('/'),
  bytes: fs.statSync(tailwindFile).size,
  sha256: sha256(tailwindFile)
});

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
  const provenance = packageProvenance(packageName, expectedVersion);
  const licenseNames = ['LICENSE', 'LICENSE.md', 'NOTICE', 'NOTICE.md', 'COPYING'];
  const licenseSources = licenseNames
    .map((name) => ({ source: path.join(packageRoot, name), label: path.relative(nodeModules, path.join(packageRoot, name)).split(path.sep).join('/') }))
    .filter(({ source }) => fs.existsSync(source) && fs.statSync(source).isFile());

  // Some npm tarballs omit the upstream license file even when the repository
  // publishes it. Allow an explicitly reviewed, version-pinned repository copy.
  const fallback = map.packages[packageName]?.licenseFallback;
  if (fallback) {
    const fallbackSource = path.resolve(root, fallback.path);
    if (!fallbackSource.startsWith(root + path.sep) ||
        !fs.existsSync(fallbackSource) || !fs.statSync(fallbackSource).isFile()) {
      throw new Error(`Configured license fallback is missing or outside workspace: ${packageName}`);
    }
    licenseSources.push({ source: fallbackSource, label: fallback.source });
  }

  if (!licenseSources.length) {
    throw new Error(`No LICENSE/NOTICE file found for ${packageName}@${expectedVersion}`);
  }

  for (const { source, label } of licenseSources) {
    const licenseName = path.basename(source);
    const destination = path.join(vendorRoot, 'licenses', packageName.replaceAll('/', '__'), licenseName);
    fs.mkdirSync(path.dirname(destination), { recursive: true });
    fs.copyFileSync(source, destination);
    records.push({
      package: packageName,
      version: expectedVersion,
      ...provenance,
      source: label,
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
  algorithm: map.sha256,
  lockfileVersion: lockfile.lockfileVersion,
  lockfileSha256: sha256(lockfilePath),
  files: records.sort((a, b) => a.path.localeCompare(b.path))
}, null, 2) + '\n');
console.log(`Packaged and hashed ${records.length} browser assets.`);
