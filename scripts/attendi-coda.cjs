// Aspetta che la coda di trascrizione finisca, poi esporta le trascrizioni e stampa il report.
//
// Perche' esiste: la coda dura ore e controllarla a mano significa far partire l'attivita' di
// stato ogni volta (e quindi accendere lo schermo del telefono). Qui il controllo e' a bassa
// frequenza, con uscita anticipata se la coda si ferma per batteria scarica.
//
// Uso: node scripts/attendi-coda.cjs [minutiMax] [intervalloSecondi]
const { spawnSync } = require('node:child_process');
const fs = require('node:fs');
const path = require('node:path');

const adb = process.env.ADB || path.join(process.env.LOCALAPPDATA || '', 'Android', 'Sdk', 'platform-tools', 'adb.exe');
const serial = process.env.ADB_SERIAL || '0014515BE000241';
const packageName = 'com.genoma.shiftrecorder';
const activity = `${packageName}/.transcription.RetranscribeActivity`;
const token = 'genoma-rigenera';
const maxMinutes = Number(process.argv[2] || 240);
const intervalSeconds = Number(process.argv[3] || 600);
const tempDir = process.env.TEMP || process.env.TMP || '.';

const run = (args, timeout = 90000) => spawnSync(adb, ['-s', serial, ...args], { encoding: 'utf8', timeout });
const log = (message) => console.log(`[${new Date().toISOString().slice(11, 19)}] ${message}`);
const sleep = (ms) => Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, ms);

function status() {
  run(['shell', 'am', 'start', '-n', activity, '--ez', 'status', 'true', '--es', 'token', token]);
  // Lo stato viene scritto quando l'attivita' parte: senza pausa si leggerebbe quello di prima.
  sleep(6000);
  const dump = run(['logcat', '-d', '-s', 'Retranscribe']);
  const matches = [...String(dump.stdout || '').matchAll(/lavori trascrizione=\{([^}]*)\}/g)];
  if (!matches.length) return null;
  const parsed = Object.fromEntries(
    matches[matches.length - 1][1].split(',').map((pair) => {
      const [key, value] = pair.split('=');
      return [key.trim(), Number(value)];
    }),
  );
  return parsed;
}

function dumpTranscripts() {
  const listing = () =>
    String(run(['shell', 'ls', '-t', '/sdcard/Download/Testimone/']).stdout || '')
      .split(/\r?\n/)
      .map((line) => line.trim())
      .filter((line) => /^transcripts-\d+\.json$/.test(line));
  const before = new Set(listing());
  run(['shell', 'am', 'start', '-n', activity, '--ez', 'dump', 'true', '--es', 'token', token]);
  let newest = null;
  for (let attempt = 0; attempt < 10; attempt++) {
    sleep(4000);
    newest = listing().find((line) => !before.has(line)) || null;
    if (newest) break;
  }
  if (!newest) {
    log('FAIL: il dump non e\' stato scritto');
    return null;
  }
  const local = path.join(tempDir, 'coda-dopo.json');
  const pull = run(['pull', `/sdcard/Download/Testimone/${newest}`, local], 180000);
  if (pull.status !== 0) {
    log(`FAIL: copia di ${newest} non riuscita`);
    return null;
  }
  log(`dump: ${newest} -> ${local}`);
  return local;
}

const startedAt = Date.now();
let lastBlocked = null;
let lastProgressAt = Date.now();

async function watch() {
  for (;;) {
    const state = status();
    const elapsed = Math.round((Date.now() - startedAt) / 60000);
    if (!state) {
      log('stato non leggibile (telefono scollegato?), riprovo');
    } else {
      const done = (state.SUCCEEDED || 0) + (state.CANCELLED || 0);
      log(`in corso=${state.RUNNING || 0} in attesa=${state.BLOCKED || 0} fatte=${done}`);
      if ((state.BLOCKED || 0) === 0 && (state.RUNNING || 0) === 0) {
        log('coda vuota');
        const file = dumpTranscripts();
        if (file) {
          const report = path.join(path.dirname(file), 'coda-report.txt');
          const result = spawnSync(process.execPath, [path.join(__dirname, 'confronta-trascrizioni.cjs'), file], {
            encoding: 'utf8',
          });
          fs.writeFileSync(report, result.stdout || '', 'utf8');
          console.log(result.stdout || '');
          console.log(`report salvato in ${report}`);
        }
        process.exit(0);
      }
      if (lastBlocked !== null && state.BLOCKED === lastBlocked) {
        const stalled = Math.round((Date.now() - lastProgressAt) / 60000);
        if (stalled >= 30) {
          log(`coda ferma da ${stalled} min (batteria bassa o vincolo non soddisfatto), esco`);
          process.exit(2);
        }
      } else {
        lastBlocked = state.BLOCKED;
        lastProgressAt = Date.now();
      }
    }
    if (elapsed >= maxMinutes) {
      log(`tempo massimo (${maxMinutes} min) raggiunto, esco`);
      process.exit(3);
    }
    await new Promise((resolve) => setTimeout(resolve, intervalSeconds * 1000));
  }
}

watch();
