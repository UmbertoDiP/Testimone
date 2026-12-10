#!/usr/bin/env node
// Build statico unificato per Testimone: landing a `/` + pannello admin a `/app/` in `cloud/site-dist`.
// Zero dipendenze esterne. Non committa e non deploya.

import { cp, mkdir, readdir, readFile, rm, stat } from 'node:fs/promises';
import { existsSync } from 'node:fs';
import { dirname, extname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = dirname(fileURLToPath(import.meta.url));
const REPO_ROOT = resolve(__dirname, '..');
const SITE_SRC = join(REPO_ROOT, 'cloud', 'site');
const ADMIN_SRC = join(REPO_ROOT, 'cloud', 'admin');
// La cartella della landing storica e' stata rinominata: senza questa lista il build produceva
// un sito con CTA, screenshot e og:image a 404 (misurato dal falco il 2026-12-10).
const LEGACY_SITE_CANDIDATES = [
  resolve(REPO_ROOT, '..', 'TestimoneSite'),
  resolve(REPO_ROOT, '..', 'ShiftRecorderSite'),
];
const LEGACY_SITE_SRC = LEGACY_SITE_CANDIDATES.find((dir) => existsSync(dir)) || LEGACY_SITE_CANDIDATES[0];
const DIST_DIR = join(REPO_ROOT, 'cloud', 'site-dist');

const DEPLOY_COMMAND = 'npx wrangler pages deploy cloud/site-dist --project-name testimone --branch master';

const args = new Set(process.argv.slice(2));
const CHECK_ONLY = args.has('--check');
const JSON_OUTPUT = args.has('--json');

const ADMIN_EXCLUDE = new Set([
  'node_modules',
  '.wrangler',
  '.git',
  'serve.mjs',
  'engine.test.mjs',
  'calendar.test.mjs',
]);

const LEGACY_DIRS = ['download', 'releases', 'source'];

const FORBIDDEN_EXTENSIONS = new Set(['.apk', '.aab', '.keystore', '.jks', '.pem', '.key', '.p12']);
const SECRET_PATTERNS = [
  /\b(sk|rk)_(live|test)_[A-Za-z0-9]{16,}/,
  /\bwhsec_[A-Za-z0-9]{16,}/,
  /\bAIza[0-9A-Za-z\-_]{30,}/,
  /-----BEGIN [A-Z ]*PRIVATE KEY-----/,
];

async function pathExists(p) {
  try {
    await stat(p);
    return true;
  } catch {
    return false;
  }
}

async function copyTree(src, dst, filterFn = null) {
  if (!(await pathExists(src))) return 0;
  const entries = await readdir(src, { withFileTypes: true });
  await mkdir(dst, { recursive: true });
  let count = 0;
  for (const entry of entries) {
    if (filterFn && !filterFn(entry)) continue;
    const sPath = join(src, entry.name);
    const dPath = join(dst, entry.name);
    if (entry.isDirectory()) {
      count += await copyTree(sPath, dPath, filterFn);
    } else if (entry.isFile()) {
      await cp(sPath, dPath);
      count += 1;
    }
  }
  return count;
}

async function copyMissingTree(src, dst) {
  if (!(await pathExists(src))) return 0;
  const entries = await readdir(src, { withFileTypes: true });
  await mkdir(dst, { recursive: true });
  let count = 0;
  for (const entry of entries) {
    const sPath = join(src, entry.name);
    const dPath = join(dst, entry.name);
    if (entry.isDirectory()) {
      count += await copyMissingTree(sPath, dPath);
    } else if (entry.isFile() && !(await pathExists(dPath))) {
      await cp(sPath, dPath);
      count += 1;
    }
  }
  return count;
}

async function walkFiles(dir) {
  const out = [];
  if (!(await pathExists(dir))) return out;
  const entries = await readdir(dir, { withFileTypes: true });
  for (const entry of entries) {
    const full = join(dir, entry.name);
    if (entry.isDirectory()) {
      out.push(...(await walkFiles(full)));
    } else if (entry.isFile()) {
      out.push(full);
    }
  }
  return out;
}

async function buildDist() {
  await rm(DIST_DIR, { recursive: true, force: true });
  await mkdir(DIST_DIR, { recursive: true });

  const siteFiles = await copyTree(SITE_SRC, DIST_DIR);

  const appDst = join(DIST_DIR, 'app');
  const adminFiles = await copyTree(ADMIN_SRC, appDst, (entry) => {
    if (ADMIN_EXCLUDE.has(entry.name)) return false;
    if (entry.name.endsWith('.test.mjs')) return false;
    return true;
  });

  // Assicura che version.json sia copiato invariato in /app/version.json
  const versionSrc = join(ADMIN_SRC, 'version.json');
  if (await pathExists(versionSrc)) {
    await cp(versionSrc, join(appDst, 'version.json'));
  }

  // Copia gli asset immagine esistenti dal sorgente landing se non gia' presenti
  let legacyAssets = 0;
  const legacyAssetsDir = join(LEGACY_SITE_SRC, 'assets');
  if (await pathExists(legacyAssetsDir)) {
    legacyAssets += await copyTree(legacyAssetsDir, join(DIST_DIR, 'assets'), (entry) => {
      if (entry.isDirectory() && entry.name === 'js') return false;
      return true;
    });
  }

  // Copia le pagine legacy download, releases, source solo se non gia' presenti in cloud/site
  let legacyPages = 0;
  for (const dirName of LEGACY_DIRS) {
    const targetDir = join(DIST_DIR, dirName);
    if (await pathExists(targetDir)) continue;
    const sourceDir = join(LEGACY_SITE_SRC, dirName);
    if (await pathExists(sourceDir)) {
      legacyPages += await copyMissingTree(sourceDir, targetDir);
    }
  }

  return { siteFiles, adminFiles, legacyAssets, legacyPages };
}

async function runChecks() {
  const errors = [];
  const warnings = [];

  const rootIndex = join(DIST_DIR, 'index.html');
  const appIndex = join(DIST_DIR, 'app', 'index.html');
  const appStyles = join(DIST_DIR, 'app', 'styles.css');
  const appVersion = join(DIST_DIR, 'app', 'version.json');
  const headersFile = join(DIST_DIR, '_headers');

  if (!(await pathExists(rootIndex))) {
    errors.push('Manca cloud/site-dist/index.html');
  } else {
    const html = await readFile(rootIndex, 'utf8');
    if (!html.includes('data-slot="site-header"') || !html.includes('class="site-footer"')) {
      errors.push('index.html non contiene header/footer del template Genoma');
    }
    if (html.includes('shiftrecorder.pages.dev')) {
      errors.push('index.html contiene riferimenti assoluti a shiftrecorder.pages.dev');
    }
  }

  if (!(await pathExists(appIndex))) errors.push('Manca cloud/site-dist/app/index.html');
  if (!(await pathExists(appStyles))) errors.push('Manca cloud/site-dist/app/styles.css');
  if (!(await pathExists(appVersion))) errors.push('Manca cloud/site-dist/app/version.json');
  if (!(await pathExists(headersFile))) errors.push('Manca cloud/site-dist/_headers');

  const files = await walkFiles(DIST_DIR);
  for (const file of files) {
    const ext = extname(file).toLowerCase();
    if (FORBIDDEN_EXTENSIONS.has(ext)) {
      errors.push('File binario/segreto non ammesso nel dist: ' + file);
    }
    if (['.html', '.js', '.mjs', '.css', '.json', '.xml', '.txt'].includes(ext) || file.endsWith('_headers')) {
      const content = await readFile(file, 'utf8');
      if (content.includes('shiftrecorder.pages.dev')) {
        errors.push('Riferimento residuo a shiftrecorder.pages.dev in: ' + file);
      }
      for (const rx of SECRET_PATTERNS) {
        if (rx.test(content)) {
          errors.push('Possibile segreto rilevato in: ' + file);
        }
      }
    }
  }

  if (!(await pathExists(LEGACY_SITE_SRC))) {
    // Non e' un avviso: senza questa sorgente mancano download, releases, source, screenshot e
    // og:image, cioe' la CTA di conversione. Deve fermare il deploy, non essere ignorato.
    errors.push('Sorgente landing non trovata (attesa TestimoneSite o ShiftRecorderSite): ' + LEGACY_SITE_SRC);
  }

  return {
    ok: errors.length === 0,
    distDir: DIST_DIR,
    fileCount: files.length,
    errors,
    warnings,
    deployCommand: DEPLOY_COMMAND,
  };
}

async function main() {
  let buildStats = null;
  if (!CHECK_ONLY || !(await pathExists(DIST_DIR))) {
    buildStats = await buildDist();
  }
  const report = await runChecks();
  if (buildStats) report.build = buildStats;

  if (JSON_OUTPUT) {
    console.log(JSON.stringify(report, null, 2));
  } else {
    if (buildStats) {
      console.log(
        `Build completata in ${DIST_DIR}: ${buildStats.siteFiles} file sito, ${buildStats.adminFiles} file pannello, `
        + `${buildStats.legacyAssets} asset legacy, ${buildStats.legacyPages} file pagine legacy.`
      );
    }
    if (report.warnings.length) {
      for (const w of report.warnings) console.warn('AVVISO:', w);
    }
    if (!report.ok) {
      for (const err of report.errors) console.error('ERRORE:', err);
      process.exit(1);
    }
    console.log(`Verifica OK (${report.fileCount} file in cloud/site-dist).`);
    console.log('Comando di deploy:', DEPLOY_COMMAND);
  }

  if (!report.ok) process.exit(1);
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});

