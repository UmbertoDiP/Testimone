#!/usr/bin/env node
'use strict';
// Cattura le schermate vere dell'app per la landing (screenshot-home, screenshot-mode).
//
// Perche' esiste: le immagini pubblicate erano state prese prima del rename e mostravano
// "Shift Recorder" e una schermata di errore permessi. Qui si fotografa l'app installata.
//
// Uso (telefono collegato e SBLOCCATO, app release installata):
//   node scripts/capture-app-shots.cjs [cartella-destinazione]
// Default: ../TestimoneSite/assets
//
// Non tocca nulla dell'app: avvia l'activity, legge la UI con uiautomator e salva i PNG.

const { execFileSync } = require('node:child_process');
const { mkdirSync } = require('node:fs');
const { join, resolve, dirname } = require('node:path');
const { homedir } = require('node:os');

const SERIAL = process.env.ANDROID_SERIAL || 'adb-0014515BE000241-3Himje._adb-tls-connect._tcp';
const ADB = process.env.ADB || join(homedir(), 'AppData', 'Local', 'Android', 'Sdk', 'platform-tools', 'adb.exe');
const PKG = 'com.genoma.shiftrecorder';
const ACTIVITY = PKG + '/com.genoma.shiftrecorder.MainActivity';
const OUT = resolve(process.argv[2] || join(__dirname, '..', '..', 'TestimoneSite', 'assets'));

function adb(args, opts = {}) {
  return execFileSync(ADB, ['-s', SERIAL, ...args], { encoding: 'utf8', stdio: ['ignore', 'pipe', 'pipe'], ...opts });
}
function sleep(ms) { execFileSync(process.execPath, ['-e', `setTimeout(()=>{},${ms})`]); }

function dumpUi() {
  adb(['shell', 'uiautomator', 'dump', '/sdcard/ui.xml']);
  return adb(['exec-out', 'cat', '/sdcard/ui.xml']);
}

/** Centro del nodo con quel testo esatto, cercando l'antenato cliccabile piu' vicino. */
function centerOf(xml, label) {
  const nodes = [...xml.matchAll(/<node\b[^>]*>/g)].map((m) => m[0]);
  const wanted = nodes.find((n) => {
    const t = /text="([^"]*)"/.exec(n);
    return t && t[1].trim() === label;
  });
  if (!wanted) return null;
  const b = /bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/.exec(wanted);
  if (!b) return null;
  const [x1, y1, x2, y2] = b.slice(1).map(Number);
  return { x: Math.round((x1 + x2) / 2), y: Math.round((y1 + y2) / 2) };
}

function shot(file) {
  const buf = execFileSync(ADB, ['-s', SERIAL, 'exec-out', 'screencap', '-p'], { maxBuffer: 64 * 1024 * 1024 });
  require('node:fs').writeFileSync(file, buf);
  return buf.length;
}

function main() {
  mkdirSync(OUT, { recursive: true });
  const unlocked = adb(['shell', 'dumpsys', 'window']).includes('mDreamingLockscreen=false');
  if (!unlocked) {
    process.stderr.write('Telefono bloccato: sbloccalo e rilancia (le schermate sarebbero del lock screen).\n');
    process.exit(2);
  }
  adb(['shell', 'am', 'force-stop', PKG]);
  adb(['shell', 'am', 'start', '-n', ACTIVITY]);
  sleep(6000);

  const home = join(OUT, 'screenshot-home.png');
  process.stdout.write('home: ' + shot(home) + ' byte\n');

  const xml = dumpUi();
  const tab = centerOf(xml, 'Turno');
  if (!tab) {
    process.stderr.write('Tab "Turno" non trovata: schermata diversa da quella attesa, nessuna seconda foto.\n');
    process.exit(3);
  }
  adb(['shell', 'input', 'tap', String(tab.x), String(tab.y)]);
  sleep(2500);
  const mode = join(OUT, 'screenshot-mode.png');
  process.stdout.write('mode: ' + shot(mode) + ' byte\n');
  process.stdout.write('Scritte in ' + OUT + '\n');
}

main();
