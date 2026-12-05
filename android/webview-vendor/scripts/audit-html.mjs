import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const htmlPath = path.resolve(root, '../app/src/main/assets/wargakita.html');
const html = fs.readFileSync(htmlPath, 'utf8');
const hash = (value) => 'sha256-' + crypto.createHash('sha256').update(value).digest('base64');

const inlineScripts = [...html.matchAll(/<script\b(?![^>]*\bsrc\s*=)[^>]*>([\s\S]*?)<\/script>/gi)]
  .map((match, index) => ({ index, chars: match[1].length, cspHash: hash(match[1]) }));

const inlineStyles = [...html.matchAll(/<style\b[^>]*>([\s\S]*?)<\/style>/gi)]
  .map((match, index) => ({ index, chars: match[1].length, cspHash: hash(match[1]) }));

const markup = html.replace(/<script\b[\s\S]*?<\/script>/gi, '')
  .replace(/<!--[\s\S]*?-->/g, '');

const inlineStyleAttributes = [...markup.matchAll(/\sstyle\s*=\s*(?:"([^"]*)"|'([^']*)')/gi)]
  .map((match, index) => ({ index, value: match[1] ?? match[2], cspHash: hash(match[1] ?? match[2]) }));

const inlineEventHandlerAttributes = [...markup.matchAll(/<[a-z][^>]*\son[a-z]+\s*=/gi)]
  .map((match) => match[0].slice(0, 180));

const scriptTags = [...html.matchAll(/<script\b[^>]*\bsrc\s*=\s*(["'])(.*?)\1[^>]*>/gi)]
  .map((match) => match[2]);

const rawUrls = [...new Set(
  [...html.matchAll(/https?:\/\/[^"'\x60\s)<>]+/gi)]
    .map((match) => match[0].replace(/[;,]+$/, ''))
)];

const isPackagedAppAssetUrl = (value) => {
  try {
    const u = new URL(value);
    return u.protocol === 'https:' && u.hostname === 'appassets.androidplatform.net' && u.pathname.startsWith('/assets/');
  } catch {
    return false;
  }
};

const scriptLikeUrls = rawUrls.filter((value) => {
  try {
    return /\.m?js$/i.test(new URL(value).pathname);
  } catch {
    return false;
  }
});

const packagedAppAssetScriptUrls = scriptLikeUrls.filter(isPackagedAppAssetUrl);
const remoteScriptUrls = scriptLikeUrls.filter((value) => !isPackagedAppAssetUrl(value));

const remoteStylesheets = [...new Set(
  [...html.matchAll(/<link\b[^>]*\b(?:href|src)\s*=\s*(["'])(https?:.*?)\1[^>]*>/gi)]
    .map((match) => match[2])
)];

const workerAssignments = [...html.matchAll(/(?:workerSrc|workerPath|corePath|langPath)\s*[:=]\s*(["'])(.*?)\1/gi)]
  .map((match) => ({ key: match[0].split(/\s*[:=]/)[0], value: match[2] }));

const unsafeEvalHeuristic = /\beval\s*\(|new\s+Function\s*\(/.test(html);

const result = {
  htmlPath: path.relative(root, htmlPath).split(path.sep).join('/'),
  htmlBytes: Buffer.byteLength(html),
  inlineScripts,
  inlineStyles,
  inlineStyleAttributes,
  inlineEventHandlerAttributes,
  scriptTags,
  packagedAppAssetScriptUrls,
  remoteScriptUrls,
  remoteStylesheets,
  workerAssignments,
  unsafeEvalHeuristic
};

console.log(JSON.stringify(result, null, 2));

if (process.argv.includes('--strict') &&
    (scriptTags.some((url) => /^https?:\/\//i.test(url) && !isPackagedAppAssetUrl(url)) ||
     remoteScriptUrls.length > 0 ||
     inlineEventHandlerAttributes.length > 0)) {
  console.error('Strict HTML audit failed: remote executable script references or inline event handlers remain.');
  process.exitCode = 1;
}
