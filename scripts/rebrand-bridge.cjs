#!/usr/bin/env node
'use strict';

const fs = require('fs');
const path = require('path');

const MAP_PATH = path.join(__dirname, 'rebrand-bridge.map.json');

function loadMap() {
  const raw = fs.readFileSync(MAP_PATH, 'utf8');
  return JSON.parse(raw);
}

function parseArgs(argv) {
  const args = { dryRun: false, targetDir: null };
  for (let i = 2; i < argv.length; i += 1) {
    const token = argv[i];
    if (token === '--dry-run') {
      args.dryRun = true;
    } else if (!token.startsWith('--') && !args.targetDir) {
      args.targetDir = path.resolve(token);
    } else {
      throw new Error(`Argomento non riconosciuto: ${token}`);
    }
  }
  if (!args.targetDir) {
    throw new Error('Uso: node rebrand-bridge.cjs [--dry-run] <directory-sorgente>');
  }
  return args;
}

function isUserResourceXml(relPosixPath) {
  if (!relPosixPath.endsWith('.xml')) return false;
  return /(^|\/)res\/values(?:-[a-zA-Z0-9+_-]+)?\/[^/]+\.xml$/.test(relPosixPath);
}

function getFileScope(relPosixPath) {
  if (isUserResourceXml(relPosixPath)) return 'res-xml';
  const ext = path.extname(relPosixPath).replace(/^\./, '').toLowerCase();
  return ext;
}

function isBinaryBuffer(buf) {
  const sampleLen = Math.min(buf.length, 4096);
  for (let i = 0; i < sampleLen; i += 1) {
    if (buf[i] === 0) return true;
  }
  return false;
}

function countOccurrences(text, needle) {
  if (!needle) return 0;
  let count = 0;
  let pos = 0;
  while (true) {
    const idx = text.indexOf(needle, pos);
    if (idx === -1) break;
    count += 1;
    pos = idx + needle.length;
  }
  return count;
}

function walkFiles(rootDir, currentDir, neverTouchDirs, results) {
  const entries = fs.readdirSync(currentDir, { withFileTypes: true });
  entries.sort((a, b) => a.name.localeCompare(b.name));

  for (const entry of entries) {
    const fullPath = path.join(currentDir, entry.name);
    if (entry.isDirectory()) {
      if (neverTouchDirs.has(entry.name)) continue;
      walkFiles(rootDir, fullPath, neverTouchDirs, results);
    } else if (entry.isFile()) {
      results.push(fullPath);
    }
  }
}

function collectPackageDirMoves(rootDir, map, neverTouchDirs) {
  const moves = [];
  const patterns = (map.directoryMoves || []).map((m) => ({
    fromSegments: m.from.split('/'),
    toSegments: m.to.split('/'),
  }));

  function scan(dir) {
    const entries = fs.readdirSync(dir, { withFileTypes: true });
    entries.sort((a, b) => a.name.localeCompare(b.name));

    for (const pattern of patterns) {
      const candidate = path.join(dir, ...pattern.fromSegments);
      if (fs.existsSync(candidate) && fs.statSync(candidate).isDirectory()) {
        const destination = path.join(dir, ...pattern.toSegments);
        moves.push({ from: candidate, to: destination });
      }
    }

    for (const entry of entries) {
      if (!entry.isDirectory()) continue;
      if (neverTouchDirs.has(entry.name)) continue;
      scan(path.join(dir, entry.name));
    }
  }

  scan(rootDir);
  return moves;
}

function moveDirectoryMerge(src, dest, dryRun) {
  if (src === dest) return;
  if (!dryRun) {
    fs.mkdirSync(dest, { recursive: true });
  }
  const entries = fs.readdirSync(src, { withFileTypes: true });
  for (const entry of entries) {
    const srcPath = path.join(src, entry.name);
    const destPath = path.join(dest, entry.name);
    if (entry.isDirectory()) {
      moveDirectoryMerge(srcPath, destPath, dryRun);
    } else if (!dryRun) {
      fs.renameSync(srcPath, destPath);
    }
  }
  if (!dryRun) {
    fs.rmSync(src, { recursive: true, force: true });
  }
}

function applyReplacementsToContent(content, scope, map) {
  let updated = content;
  let totalHits = 0;

  for (const rule of map.codeAndBuildReplacements || []) {
    if (!rule.scope.includes(scope) && !(scope === 'res-xml' && rule.scope.includes('xml'))) {
      continue;
    }
    const hits = countOccurrences(updated, rule.from);
    if (hits > 0) {
      updated = updated.split(rule.from).join(rule.to);
      totalHits += hits;
    }
  }

  if (scope === 'res-xml') {
    for (const rule of map.userResourceReplacements || []) {
      const hits = countOccurrences(updated, rule.from);
      if (hits > 0) {
        updated = updated.split(rule.from).join(rule.to);
        totalHits += hits;
      }
    }
    for (const rule of map.stripThirdPartyResourcePatterns || []) {
      const regex = new RegExp(rule.pattern, 'gi');
      const matches = updated.match(regex);
      if (matches && matches.length > 0) {
        updated = updated.replace(regex, rule.replacement);
        totalHits += matches.length;
      }
    }
  }

  return { updated, totalHits };
}

function ensureNoticeFile(targetDir, map, dryRun, report) {
  const noticePath = path.join(targetDir, 'NOTICE');
  if (fs.existsSync(noticePath)) {
    report.skippedFiles.push({
      file: 'NOTICE',
      reason: 'protected-existing-notice',
    });
    return;
  }
  if (!dryRun) {
    fs.writeFileSync(noticePath, map.noticeText, 'utf8');
  }
  report.changedFiles.push({
    file: 'NOTICE',
    occurrences: 1,
    action: 'created-notice',
  });
  report.totalOccurrences += 1;
}

function run() {
  const args = parseArgs(process.argv);
  if (!fs.existsSync(args.targetDir) || !fs.statSync(args.targetDir).isDirectory()) {
    throw new Error(`Directory non trovata: ${args.targetDir}`);
  }

  const map = loadMap();
  const neverTouchFiles = new Set((map.neverTouchFiles || []).map((f) => f.toLowerCase()));
  const neverTouchDirs = new Set(map.neverTouchDirs || []);

  const report = {
    mode: args.dryRun ? 'dry-run' : 'apply',
    changedFiles: [],
    skippedFiles: [],
    movedDirectories: [],
    totalOccurrences: 0,
  };

  const files = [];
  walkFiles(args.targetDir, args.targetDir, neverTouchDirs, files);

  for (const fullPath of files) {
    const relPath = path.relative(args.targetDir, fullPath).split(path.sep).join('/');
    const baseNameLower = path.basename(fullPath).toLowerCase();

    if (neverTouchFiles.has(baseNameLower)) {
      report.skippedFiles.push({ file: relPath, reason: 'protected-license-or-notice' });
      continue;
    }

    const rawBuffer = fs.readFileSync(fullPath);
    if (isBinaryBuffer(rawBuffer)) {
      report.skippedFiles.push({ file: relPath, reason: 'binary' });
      continue;
    }

    const scope = getFileScope(relPath);
    const original = rawBuffer.toString('utf8');
    const { updated, totalHits } = applyReplacementsToContent(original, scope, map);

    if (totalHits > 0 && updated !== original) {
      if (!args.dryRun) {
        fs.writeFileSync(fullPath, updated, 'utf8');
      }
      report.changedFiles.push({
        file: relPath,
        occurrences: totalHits,
        action: 'updated',
      });
      report.totalOccurrences += totalHits;
    } else {
      report.skippedFiles.push({ file: relPath, reason: 'no-match' });
    }
  }

  const moves = collectPackageDirMoves(args.targetDir, map, neverTouchDirs);
  for (const move of moves) {
    const relFrom = path.relative(args.targetDir, move.from).split(path.sep).join('/');
    const relTo = path.relative(args.targetDir, move.to).split(path.sep).join('/');
    moveDirectoryMerge(move.from, move.to, args.dryRun);
    report.movedDirectories.push({ from: relFrom, to: relTo });
  }

  ensureNoticeFile(args.targetDir, map, args.dryRun, report);

  console.log(JSON.stringify({
    mode: report.mode,
    summary: {
      changedFilesCount: report.changedFiles.length,
      totalOccurrences: report.totalOccurrences,
      movedDirectoriesCount: report.movedDirectories.length,
      skippedFilesCount: report.skippedFiles.length,
    },
    changedFiles: report.changedFiles,
    movedDirectories: report.movedDirectories,
    skippedFiles: report.skippedFiles,
  }, null, 2));
}

try {
  run();
} catch (err) {
  console.error(`[rebrand-bridge] Errore: ${err.message}`);
  process.exit(1);
}
