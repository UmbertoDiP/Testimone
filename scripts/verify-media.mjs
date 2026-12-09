#!/usr/bin/env node
// Verifica strutturata dei media registrati: byte, durata e SEGNALE reale (mai "ok" per fede).
// Uso: node scripts/verify-media.mjs <cartella|file.zip> [--json] [--min-db -50]
//
// Perche' esiste: un file da 0 byte o una traccia di silenzio digitale non e' una registrazione.
// Il pannello lo dichiara a runtime (shared/media-authenticity.mjs); questo strumento fa lo stesso
// sui file gia' esportati, cosi' un export si puo' verificare prima di consegnarlo.

import { execFileSync, spawnSync } from 'node:child_process';
import { mkdtempSync, readdirSync, statSync, writeFileSync, mkdirSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join, extname, basename } from 'node:path';
import { inflateRawSync } from 'node:zlib';
import { classifyMedia, MEDIA_VERDICTS, describeVerdict, summarizeVerdicts } from '../cloud/admin/shared/media-authenticity.mjs';

const args = process.argv.slice(2);
const target = args.find((a) => !a.startsWith('--'));
const asJson = args.includes('--json');
const minDbArg = args.indexOf('--min-db');
const MIN_DB = minDbArg >= 0 ? Number(args[minDbArg + 1]) : -50;

const AUDIO_EXT = new Set(['.m4a', '.opus', '.ogg', '.wav', '.mp3', '.aac', '.amr', '.flac']);
const VIDEO_EXT = new Set(['.mp4', '.mkv', '.webm', '.3gp', '.mov']);
const IMAGE_EXT = new Set(['.jpg', '.jpeg', '.png', '.webp', '.heic', '.gif']);

function ffprobe(file) {
  try {
    const out = execFileSync('ffprobe', [
      '-v', 'error', '-print_format', 'json', '-show_format', '-show_streams', file,
    ], { encoding: 'utf8', windowsHide: true });
    const doc = JSON.parse(out);
    const audio = (doc.streams || []).find((s) => s.codec_type === 'audio');
    const video = (doc.streams || []).find((s) => s.codec_type === 'video');
    return {
      ok: true,
      durationMs: doc.format && doc.format.duration ? Math.round(Number(doc.format.duration) * 1000) : null,
      codec: (audio && audio.codec_name) || (video && video.codec_name) || null,
      channels: audio ? Number(audio.channels) || null : null,
      sampleRate: audio ? Number(audio.sample_rate) || null : null,
      hasAudio: Boolean(audio),
      hasVideo: Boolean(video),
    };
  } catch (e) {
    return { ok: false, reason: String((e && e.message) || e).split('\n')[0] };
  }
}

// Il livello medio si misura con `volumedetect`: e' la stessa domanda della sonda nel browser.
function volumeDetect(file) {
  // volumedetect scrive le statistiche su STDERR: si legge quello, non lo stdout.
  const r = spawnSync('ffmpeg', ['-hide_banner', '-nostats', '-i', file, '-af', 'volumedetect', '-f', 'null', '-'],
    { encoding: 'utf8', windowsHide: true });
  const text = String(r.stderr || '') + String(r.stdout || '');
  const m = /mean_volume:\s*(-?[\d.]+)\s*dB/.exec(text);
  const peak = /max_volume:\s*(-?[\d.]+)\s*dB/.exec(text);
  return {
    meanDb: m ? Number(m[1]) : null,
    maxDb: peak ? Number(peak[1]) : null,
  };
}

// Da dB a RMS lineare: la soglia resta una sola (quella del modulo condiviso).
const dbToRms = (db) => (db === null || !Number.isFinite(db) ? null : Math.pow(10, db / 20));

function collectFiles(path) {
  const st = statSync(path);
  if (st.isFile()) return [path];
  const out = [];
  const walk = (dir) => {
    for (const name of readdirSync(dir)) {
      const full = join(dir, name);
      const s = statSync(full);
      if (s.isDirectory()) walk(full);
      else out.push(full);
    }
  };
  walk(path);
  return out;
}

function unzipTo(path) {
  // ZIP STORE senza dipendenze: si leggono le entry dal local file header.
  const dir = mkdtempSync(join(tmpdir(), 'testimone-verify-'));
  mkdirSync(dir, { recursive: true });
  const buf = require('node:fs').readFileSync(path);
  let off = 0;
  const files = [];
  while (off + 30 <= buf.length) {
    if (buf.readUInt32LE(off) !== 0x04034b50) break;
    const method = buf.readUInt16LE(off + 8);
    const compSize = buf.readUInt32LE(off + 18);
    const nameLen = buf.readUInt16LE(off + 26);
    const extraLen = buf.readUInt16LE(off + 28);
    const name = buf.subarray(off + 30, off + 30 + nameLen).toString('utf8');
    const dataStart = off + 30 + nameLen + extraLen;
    const raw = buf.subarray(dataStart, dataStart + compSize);
    const data = method === 8 ? inflateRawSync(raw) : raw;
    const dest = join(dir, basename(name));
    writeFileSync(dest, data);
    files.push(dest);
    off = dataStart + compSize;
  }
  return files;
}

if (!target) {
  console.error('uso: node scripts/verify-media.mjs <cartella|file.zip> [--json] [--min-db -50]');
  process.exit(2);
}

const list = /\.zip$/i.test(target) ? unzipTo(target) : collectFiles(target);
const rows = [];

for (const file of list) {
  const ext = extname(file).toLowerCase();
  const kind = AUDIO_EXT.has(ext) ? 'audio' : (VIDEO_EXT.has(ext) ? 'video' : (IMAGE_EXT.has(ext) ? 'image' : 'document'));
  if (kind === 'document') continue;
  const bytes = statSync(file).size;
  if (kind === 'image') {
    const c = classifyMedia({ bytes, kind });
    rows.push({ file: basename(file), kind, bytes, verdict: c.verdict });
    continue;
  }
  const probe = ffprobe(file);
  const vol = probe.ok && probe.hasAudio ? volumeDetect(file) : { meanDb: null, maxDb: null };
  const rms = dbToRms(vol.meanDb);
  const c = classifyMedia({
    bytes,
    durationMs: probe.durationMs,
    rms,
    nearEmptyRatio: null,
    kind,
    decodable: probe.ok && probe.hasAudio,
    probed: rms !== null,
  });
  let verdict = c.verdict;
  // Il livello medio e' la misura primaria: sotto soglia e' silenzio, anche se il file "suona".
  if (vol.meanDb !== null && vol.meanDb < MIN_DB && verdict === MEDIA_VERDICTS.OK) verdict = MEDIA_VERDICTS.SILENT;
  rows.push({
    file: basename(file),
    kind,
    bytes,
    durationMs: probe.durationMs,
    meanDb: vol.meanDb,
    maxDb: vol.maxDb,
    codec: probe.codec,
    channels: probe.channels,
    verdict,
  });
}

const summary = summarizeVerdicts(rows.map((r) => r.verdict));

if (asJson) {
  console.log(JSON.stringify({ target, minDb: MIN_DB, summary, rows }, null, 2));
} else {
  console.log(`verifica media: ${target}`);
  console.log(`soglia silenzio: ${MIN_DB} dB medi\n`);
  for (const r of rows) {
    const dur = r.durationMs ? (r.durationMs / 1000).toFixed(1) + 's' : 'n/d';
    const lvl = r.meanDb === null || r.meanDb === undefined ? 'n/d' : r.meanDb + ' dB';
    console.log(`${r.verdict.padEnd(12)} ${String(r.file).padEnd(44)} ${dur.padStart(7)}  ${String(lvl).padStart(9)}  ${r.bytes} B`);
  }
  console.log(`\n${summary.label} — ${describeVerdict(summary.failed ? MEDIA_VERDICTS.SILENT : MEDIA_VERDICTS.OK)}`);
  if (summary.failed) {
    const bad = Object.entries(summary.counts).filter(([k]) => k !== 'ok');
    console.log('non verificati: ' + bad.map(([k, v]) => `${k}:${v}`).join(', '));
  }
}

process.exit(summary.failed ? 1 : 0);
