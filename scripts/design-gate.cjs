#!/usr/bin/env node
'use strict';
// Gancio del cancello visivo: inoltra al CLI canonico della skill e restituisce lo stesso exit
// code. Il percorso vive qui (un punto solo) invece che duplicato nei comandi npm: se la skill
// cambia posto si aggiorna un file, non ogni script.
//
// Uso: node scripts/design-gate.cjs [--pre-release] [altre opzioni del gate]

const { spawnSync } = require('node:child_process');
const { existsSync } = require('node:fs');
const { join } = require('node:path');
const { homedir } = require('node:os');

const HOME = homedir();
const candidates = [
  process.env.GENOMA_DESIGN_GATE,
  join(HOME, '.config', 'opencode', 'skill', 'genoma-design-gate', 'scripts', 'cli.cjs'),
  join(HOME, 'Documents', 'MyProjects', '02-ai-dev-tools', 'RMY_GENOME', '.genome', 'skills',
    'genoma-design-gate', 'scripts', 'cli.cjs'),
].filter(Boolean);

const cli = candidates.find((file) => existsSync(file));
if (!cli) {
  process.stderr.write('design-gate: CLI non trovato. Imposta GENOMA_DESIGN_GATE al percorso di cli.cjs.\n');
  process.exit(2);
}

const run = spawnSync(process.execPath, [cli, ...process.argv.slice(2)], {
  stdio: 'inherit',
  cwd: process.cwd(),
});
process.exit(run.status == null ? 2 : run.status);
